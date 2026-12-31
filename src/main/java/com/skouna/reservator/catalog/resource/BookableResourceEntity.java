package com.skouna.reservator.catalog.resource;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "bookable_resource")
class BookableResourceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "venue_id", nullable = false)
    private UUID venueId;

    @Column(nullable = false)
    private String name;

    @Column(length = 1000)
    private String description;

    @Column(nullable = false)
    private boolean active;

    protected BookableResourceEntity() {
    }

    BookableResourceEntity(BookableResourceService.CreateResourceCommand command) {
        organizationId = command.organizationId();
        venueId = command.venueId();
        name = command.name();
        description = command.description();
        active = false;
    }

    UUID getId() {
        return id;
    }

    UUID getOrganizationId() {
        return organizationId;
    }

    UUID getVenueId() {
        return venueId;
    }

    String getName() {
        return name;
    }

    String getDescription() {
        return description;
    }

    boolean isActive() {
        return active;
    }

    void activate() {
        active = true;
    }

    void deactivate() {
        active = false;
    }
}
