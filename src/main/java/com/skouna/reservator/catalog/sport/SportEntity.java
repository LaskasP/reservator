package com.skouna.reservator.catalog.sport;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sport")
class SportEntity {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 64)
    private String code;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Column(nullable = false)
    private boolean active;

    protected SportEntity() {
    }

    UUID getId() {
        return id;
    }

    String getCode() {
        return code;
    }

    String getDisplayName() {
        return displayName;
    }

    boolean isActive() {
        return active;
    }
}
