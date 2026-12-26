package com.thali.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "delivery_assignments")
public class DeliveryAssignment extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "partner_id", nullable = false)
    private User partner;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private DeliveryStatus status = DeliveryStatus.ASSIGNED;

    @Column(name = "accepted_at")
    private LocalDateTime acceptedAt;

    @Column(name = "picked_up_at")
    private LocalDateTime pickedUpAt;

    @Column(name = "delivered_at")
    private LocalDateTime deliveredAt;

    /** The rider's latest position; only filled between pick-up and hand-over. Written by DeliveryAssignmentRepository.moveRider. */
    @Column(name = "rider_latitude", precision = 9, scale = 6)
    private BigDecimal riderLatitude;

    @Column(name = "rider_longitude", precision = 9, scale = 6)
    private BigDecimal riderLongitude;

    @Column(name = "rider_located_at")
    private LocalDateTime riderLocatedAt;

    protected DeliveryAssignment() {
    }

    public DeliveryAssignment(Order order, User partner) {
        this.order = order;
        this.partner = partner;
    }

    public Order getOrder() { return order; }
    public User getPartner() { return partner; }
    /** Only used to offer the delivery to someone else before the first partner has accepted it. */
    public void setPartner(User partner) { this.partner = partner; }
    public LocalDateTime getAcceptedAt() { return acceptedAt; }
    public void setAcceptedAt(LocalDateTime acceptedAt) { this.acceptedAt = acceptedAt; }
    public DeliveryStatus getStatus() { return status; }
    public void setStatus(DeliveryStatus status) { this.status = status; }
    public LocalDateTime getPickedUpAt() { return pickedUpAt; }
    public void setPickedUpAt(LocalDateTime pickedUpAt) { this.pickedUpAt = pickedUpAt; }
    public LocalDateTime getDeliveredAt() { return deliveredAt; }
    public void setDeliveredAt(LocalDateTime deliveredAt) { this.deliveredAt = deliveredAt; }
    public BigDecimal getRiderLatitude() { return riderLatitude; }
    public BigDecimal getRiderLongitude() { return riderLongitude; }
    public LocalDateTime getRiderLocatedAt() { return riderLocatedAt; }

    /** The ride is over, so where the rider is now is nobody's business any more. */
    public void forgetRiderPosition() {
        this.riderLatitude = null;
        this.riderLongitude = null;
        this.riderLocatedAt = null;
    }
}
