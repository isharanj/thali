package com.thali.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Where a delivery partner last said they were, and whether they are on duty (eligible for new assignments). */
@Entity
@Table(name = "delivery_partner_profiles")
public class DeliveryPartnerProfile extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(precision = 9, scale = 6)
    private BigDecimal longitude;

    @Column(name = "is_available", nullable = false)
    private boolean available;

    @Column(name = "location_updated_at")
    private LocalDateTime locationUpdatedAt;

    protected DeliveryPartnerProfile() {
    }

    public DeliveryPartnerProfile(User user) {
        this.user = user;
    }

    public User getUser() { return user; }
    public BigDecimal getLatitude() { return latitude; }
    public BigDecimal getLongitude() { return longitude; }
    public boolean isAvailable() { return available; }
    public LocalDateTime getLocationUpdatedAt() { return locationUpdatedAt; }

    public void update(BigDecimal latitude, BigDecimal longitude, boolean available, LocalDateTime now) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.available = available;
        this.locationUpdatedAt = now;
    }
}
