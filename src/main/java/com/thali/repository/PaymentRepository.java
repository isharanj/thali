package com.thali.repository;

import com.thali.model.Payment;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    /** One payment per order (uq_payments_order). */
    Optional<Payment> findByOrderId(Long orderId);

    /** How a webhook finds our payment: by Razorpay's order id (uq_payments_gateway_order). */
    Optional<Payment> findByGatewayOrderId(String gatewayOrderId);

    /** How a refund webhook finds our payment: by Razorpay's payment id (uq_payments_transaction_reference). */
    Optional<Payment> findByTransactionReference(String transactionReference);
}
