package com.thali.service;

import com.thali.dto.PaymentInfo;
import com.thali.dto.VerifyPaymentRequest;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.PaymentVerificationException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.Payment;
import com.thali.model.PaymentMethod;
import com.thali.model.PaymentStatus;
import com.thali.model.User;
import com.thali.payment.GatewayOrder;
import com.thali.payment.GatewayRefund;
import com.thali.payment.Paise;
import com.thali.payment.PaymentGateway;
import com.thali.payment.RazorpayProperties;
import com.thali.payment.RazorpaySignatureVerifier;
import com.thali.repository.OrderRepository;
import com.thali.repository.PaymentRepository;
import java.math.BigDecimal;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Everything about money. The rules in one place:
 * <ul>
 *   <li>Checkout creates a payment; an online one also creates a payment order at Razorpay.</li>
 *   <li>An online payment becomes PAID only through a verified signature or a verified webhook, never because the
 *       browser says so.</li>
 *   <li>Recording the same payment twice is harmless (idempotent).</li>
 *   <li>Cancelling a paid order refunds it, in the same transaction as the cancellation.</li>
 *   <li>Cash on delivery is paid when the delivery partner hands the order over.</li>
 * </ul>
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    /** What happened when a captured payment was recorded. */
    public enum CaptureResult {
        APPLIED,
        /** The same payment id had already been recorded: nothing to do. */
        ALREADY_RECORDED,
        /** A different payment id had already paid this order, so this one needs a manual refund. */
        OTHER_PAYMENT_ALREADY_RECORDED,
        UNKNOWN_PAYMENT,
        AMOUNT_MISMATCH
    }

    private final PaymentRepository paymentRepository;
    private final PaymentGateway gateway;
    private final RazorpaySignatureVerifier signatureVerifier;
    private final OrderRepository orderRepository;
    private final UserService userService;
    private final RazorpayProperties properties;

    public PaymentService(PaymentRepository paymentRepository, PaymentGateway gateway, RazorpaySignatureVerifier signatureVerifier,
                          OrderRepository orderRepository, UserService userService, RazorpayProperties properties) {
        this.paymentRepository = paymentRepository;
        this.gateway = gateway;
        this.signatureVerifier = signatureVerifier;
        this.orderRepository = orderRepository;
        this.userService = userService;
        this.properties = properties;
    }

    // ---------------------------------------------------------------- checkout

    /**
     * Step 1 of paying at checkout, done BEFORE anything is saved: for an online method, ask Razorpay to open a payment
     * order for this amount. If Razorpay is down this throws, so the customer gets an error and keeps their cart, and no
     * order exists without a payment order. (Cash on delivery needs no gateway and returns null.)
     *
     * @param receipt our reference shown in the Razorpay dashboard (the order does not exist yet, so it is built from the cart)
     * @return Razorpay's order id (order_xxx), or null for cash on delivery
     */
    public String openGatewayOrder(PaymentMethod method, BigDecimal total, String receipt) {
        if (!method.isOnline()) {
            return null;
        }
        GatewayOrder gatewayOrder = gateway.createOrder(Paise.of(total), receipt);
        return gatewayOrder.id();
    }

    /** Step 2, once the order is saved: record the payment, linked to the Razorpay order from step 1. */
    @Transactional
    public Payment createForOrder(Order order, PaymentMethod method, String gatewayOrderId) {
        Payment payment = new Payment(order, order.getTotalAmount(), method);
        payment.setGatewayOrderId(gatewayOrderId);
        return paymentRepository.save(payment);
    }

    // ---------------------------------------------------------------- the customer says "I paid"

    /**
     * The browser reports razorpay_order_id, razorpay_payment_id and razorpay_signature after Checkout succeeds.
     * None of it is trusted until the signature (which only Razorpay and we can compute) checks out.
     */
    @Transactional
    public PaymentInfo verifyCustomerPayment(String customerEmail, Long orderId, VerifyPaymentRequest request) {
        User customer = userService.requireUser(customerEmail);
        orderRepository.findByIdAndCustomerId(orderId, customer.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        Payment payment = paymentRepository.findByOrderId(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));

        if (!payment.getMethod().isOnline()) {
            throw new BusinessRuleException("This order is paid on delivery, there is no online payment to verify");
        }
        if (!request.razorpayOrderId().equals(payment.getGatewayOrderId())) {
            throw new PaymentVerificationException("This payment does not belong to this order", PaymentVerificationException.PAYMENT_ORDER_MISMATCH);
        }
        if (!signatureVerifier.isValidPaymentSignature(request.razorpayOrderId(), request.razorpayPaymentId(), request.razorpaySignature())) {
            throw new PaymentVerificationException("The payment signature is invalid", PaymentVerificationException.INVALID_PAYMENT_SIGNATURE);
        }

        if (recordCaptured(payment, request.razorpayPaymentId()) == CaptureResult.OTHER_PAYMENT_ALREADY_RECORDED) {
            throw new BusinessRuleException("A different payment was already recorded for this order");
        }
        return toInfo(payment);
    }

    // ---------------------------------------------------------------- webhook entry points (signature already verified)

    @Transactional
    public CaptureResult recordCapturedByGatewayOrder(String gatewayOrderId, String gatewayPaymentId, long amountPaise) {
        Optional<Payment> found = paymentRepository.findByGatewayOrderId(gatewayOrderId);
        if (found.isEmpty()) {
            log.warn("Webhook for unknown Razorpay order {}", gatewayOrderId);
            return CaptureResult.UNKNOWN_PAYMENT;
        }
        Payment payment = found.get();
        if (Paise.of(payment.getAmount()) != amountPaise) {
            // Never mark an order paid for less than it costs.
            log.error("Razorpay payment {} is for {} paise but order payment {} expects {}", gatewayPaymentId, amountPaise,
                payment.getId(), Paise.of(payment.getAmount()));
            return CaptureResult.AMOUNT_MISMATCH;
        }
        CaptureResult result = recordCaptured(payment, gatewayPaymentId);
        if (result == CaptureResult.OTHER_PAYMENT_ALREADY_RECORDED) {
            log.error("Order {} was paid twice (already {}, now {}): the extra payment needs a manual refund",
                payment.getOrder().getId(), payment.getTransactionReference(), gatewayPaymentId);
        }
        return result;
    }

    /** A payment attempt failed. The customer can retry on the same Razorpay order, so only a still-pending payment is marked. */
    @Transactional
    public boolean recordFailed(String gatewayOrderId, String reason) {
        Optional<Payment> found = paymentRepository.findByGatewayOrderId(gatewayOrderId);
        if (found.isEmpty() || found.get().getStatus() != PaymentStatus.PENDING) {
            return false;
        }
        found.get().markFailed(reason);
        return true;
    }

    /** A refund finished at Razorpay (possibly one started from their dashboard). Already-refunded payments are left alone. */
    @Transactional
    public boolean recordRefundProcessed(String gatewayPaymentId, String refundId) {
        Optional<Payment> found = paymentRepository.findByTransactionReference(gatewayPaymentId);
        if (found.isEmpty() || found.get().getStatus() != PaymentStatus.PAID) {
            return false;
        }
        found.get().markRefunded(refundId);
        return true;
    }

    // ---------------------------------------------------------------- order lifecycle hooks

    /**
     * Called whenever an order becomes CANCELLED (customer cancel or restaurant reject). A paid online order is refunded
     * right here, in the cancellation's own transaction: if Razorpay refuses, the cancellation is rolled back too, so an
     * order is never left "cancelled but not refunded". An unpaid payment is simply cancelled.
     */
    @Transactional
    public void settleCancelledOrder(Order order) {
        paymentRepository.findByOrderId(order.getId()).ifPresent(payment -> {
            switch (payment.getStatus()) {
                case PAID -> refund(payment);
                case PENDING, FAILED -> payment.markCancelled();
                default -> { /* already refunded or cancelled */ }
            }
        });
    }

    /** Cash on delivery: the partner collected the money when handing the order over. */
    @Transactional
    public void onDelivered(Order order) {
        paymentRepository.findByOrderId(order.getId())
            .filter(payment -> payment.getMethod() == PaymentMethod.CASH_ON_DELIVERY && payment.getStatus() == PaymentStatus.PENDING)
            .ifPresent(payment -> payment.markPaid(null));
    }

    /** An online order is only worth cooking once it is paid. Orders without a payment record are not restricted. */
    @Transactional(readOnly = true)
    public void requirePaidIfOnline(Order order) {
        paymentRepository.findByOrderId(order.getId())
            .filter(payment -> payment.getMethod().isOnline() && payment.getStatus() != PaymentStatus.PAID)
            .ifPresent(payment -> {
                throw new BusinessRuleException("Waiting for the customer's payment (" + payment.getStatus() + "), the order cannot be accepted yet");
            });
    }

    // ---------------------------------------------------------------- reading

    public PaymentInfo toInfo(Payment payment) {
        boolean customerStillHasToPay = payment.getMethod().isOnline()
            && (payment.getStatus() == PaymentStatus.PENDING || payment.getStatus() == PaymentStatus.FAILED);
        return new PaymentInfo(payment.getMethod(), payment.getStatus(), payment.getAmount(), "INR",
            customerStillHasToPay ? payment.getGatewayOrderId() : null,
            customerStillHasToPay ? properties.keyId() : null,
            payment.getFailureReason());
    }

    // ---------------------------------------------------------------- internals

    /** Safe to call any number of times for the same payment id. */
    private CaptureResult recordCaptured(Payment payment, String gatewayPaymentId) {
        switch (payment.getStatus()) {
            case PAID -> {
                return gatewayPaymentId.equals(payment.getTransactionReference())
                    ? CaptureResult.ALREADY_RECORDED
                    : CaptureResult.OTHER_PAYMENT_ALREADY_RECORDED;
            }
            case REFUNDED -> {
                return CaptureResult.ALREADY_RECORDED; // the money already went back
            }
            default -> {
                payment.markPaid(gatewayPaymentId);
                if (payment.getOrder().getStatus() == OrderStatus.CANCELLED) {
                    refund(payment); // paid at the very moment the order was cancelled: give it straight back
                }
                return CaptureResult.APPLIED;
            }
        }
    }

    private void refund(Payment payment) {
        GatewayRefund refund = gateway.refund(payment.getTransactionReference(), Paise.of(payment.getAmount()),
            "refund_order_" + payment.getOrder().getId());
        payment.markRefunded(refund.id());
    }
}
