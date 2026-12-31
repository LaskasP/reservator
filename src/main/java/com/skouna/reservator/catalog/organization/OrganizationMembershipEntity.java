package com.skouna.reservator.catalog.organization;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.util.UUID;

@Entity
@Table(
        name = "organization_membership",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_organization_membership_organization_user",
                        columnNames = {"organization_id", "user_id"}),
                @UniqueConstraint(
                        name = "uk_organization_membership_user",
                        columnNames = "user_id")
        })
class OrganizationMembershipEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private OrganizationRole role;

    protected OrganizationMembershipEntity() {
    }

    OrganizationMembershipEntity(UUID organizationId, UUID userId, OrganizationRole role) {
        this.organizationId = organizationId;
        this.userId = userId;
        this.role = role;
    }

    UUID getOrganizationId() {
        return organizationId;
    }

    OrganizationRole getRole() {
        return role;
    }
}
