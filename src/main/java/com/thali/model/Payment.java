package com.thali.model;

import com.thali.exception.BusinessRuleException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "payments")
public class Payment extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private Order order;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private PaymentMethod method;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private PaymentStatus status = PaymentStatus.PENDING;

    /** Razorpay's payment id (pay_xxx), known once the customer has paid. */
    @Column(name = "transaction_reference", unique = true, length = 100)
    private String transactionReference;

    /** Razorpay's id for the payment order created at checkout (order_xxx). Null for cash on delivery. */
    @Column(name = "gateway_order_id", unique = true, length = 64)
    private String gatewayOrderId;

    /** Razorpay's refund id (rfnd_xxx). */
    @Column(name = "refund_reference", length = 64)
    private String refundReference;

    @Column(name = "failure_reason")
    private String failureReason;

    protected Payment() {
    }

    public Payment(Order order, BigDecimal amount, PaymentMethod method) {
        this.order = order;
        this.amount = amount;
        this.method = method;
    }

    // ---- the only ways to change the status; each checks PaymentStatus.allowedNext() ----

    /** @param gatewayPaymentId Razorpay's payment id; null for cash on delivery */
    public void markPaid(String gatewayPaymentId) {
        moveTo(PaymentStatus.PAID);
        this.transactionReference = gatewayPaymentId;
        this.failureReason = null;
    }

    public void markFailed(String reason) {
        moveTo(PaymentStatus.FAILED);
        this.failureReason = reason == null || reason.isBlank() ? null : reason.length() > 255 ? reason.substring(0, 255) : reason;
    }

    public void markCancelled() {
        moveTo(PaymentStatus.CANCELLED);
    }

    public void markRefunded(String refundId) {
        moveTo(PaymentStatus.REFUNDED);
        this.refundReference = refundId;
    }

    private void moveTo(PaymentStatus next) {
        if (!status.canMoveTo(next)) {
            throw new BusinessRuleException("A payment that is " + status + " cannot become " + next);
        }
        this.status = next;
    }

    public Order getOrder() { return order; }
    public BigDecimal getAmount() { return amount; }
    public PaymentMethod getMethod() { return method; }
    public PaymentStatus getStatus() { return status; }
    public String getTransactionReference() { return transactionReference; }
    public String getGatewayOrderId() { return gatewayOrderId; }
    public void setGatewayOrderId(String gatewayOrderId) { this.gatewayOrderId = gatewayOrderId; }
    public String getRefundReference() { return refundReference; }
    public String getFailureReason() { return failureReason; }
}
