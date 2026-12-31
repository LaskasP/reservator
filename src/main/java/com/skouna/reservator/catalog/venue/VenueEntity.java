package com.skouna.reservator.catalog.venue;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "venue")
class VenueEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(nullable = false)
    private String name;

    @Column(name = "address_line_1", nullable = false)
    private String addressLine1;

    @Column(name = "address_line_2")
    private String addressLine2;

    @Column(nullable = false)
    private String city;

    private String region;

    @Column(name = "postal_code", nullable = false, length = 32)
    private String postalCode;

    @Column(name = "country_code", nullable = false, length = 2)
    private String countryCode;

    @Column(nullable = false, precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(nullable = false, precision = 9, scale = 6)
    private BigDecimal longitude;

    @Column(name = "time_zone", nullable = false, length = 64)
    private String timeZone;

    @Column(nullable = false)
    private boolean active;

    protected VenueEntity() {
    }

    VenueEntity(VenueService.CreateVenueCommand command) {
        organizationId = command.organizationId();
        name = command.name();
        addressLine1 = command.address().line1();
        addressLine2 = command.address().line2();
        city = command.address().city();
        region = command.address().region();
        postalCode = command.address().postalCode();
        countryCode = command.address().countryCode();
        latitude = command.latitude();
        longitude = command.longitude();
        timeZone = command.timeZone();
        active = command.active();
    }

    UUID getId() {
        return id;
    }

    UUID getOrganizationId() {
        return organizationId;
    }

    String getName() {
        return name;
    }

    String getAddressLine1() {
        return addressLine1;
    }

    String getAddressLine2() {
        return addressLine2;
    }

    String getCity() {
        return city;
    }

    String getRegion() {
        return region;
    }

    String getPostalCode() {
        return postalCode;
    }

    String getCountryCode() {
        return countryCode;
    }

    BigDecimal getLatitude() {
        return latitude;
    }

    BigDecimal getLongitude() {
        return longitude;
    }

    String getTimeZone() {
        return timeZone;
    }

    boolean isActive() {
        return active;
    }

    void setTimeZone(String timeZone) {
        this.timeZone = timeZone;
    }

    void setActive(boolean active) {
        this.active = active;
    }
}
