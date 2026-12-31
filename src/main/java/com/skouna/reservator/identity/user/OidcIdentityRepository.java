package com.skouna.reservator.identity.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface OidcIdentityRepository extends JpaRepository<OidcIdentityEntity, UUID> {

    Optional<OidcIdentityEntity> findByIssuerAndSubject(String issuer, String subject);
}
