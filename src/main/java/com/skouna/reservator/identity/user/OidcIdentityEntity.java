package com.skouna.reservator.identity.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.util.UUID;

@Entity
@Table(
        name = "oidc_identity",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_oidc_identity_issuer_subject",
                columnNames = {"issuer", "subject"}))
class OidcIdentityEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 512)
    private String issuer;

    @Column(nullable = false, length = 255)
    private String subject;

    @Column(name = "user_account_id", nullable = false)
    private UUID userAccountId;

    protected OidcIdentityEntity() {
    }

    OidcIdentityEntity(String issuer, String subject, UUID userAccountId) {
        this.issuer = issuer;
        this.subject = subject;
        this.userAccountId = userAccountId;
    }

    UUID getUserAccountId() {
        return userAccountId;
    }
}
