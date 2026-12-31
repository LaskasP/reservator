package com.skouna.reservator.catalog.sport;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface SportRepository extends JpaRepository<SportEntity, UUID> {

    Optional<SportEntity> findByCode(String code);

    Optional<SportEntity> findByCodeAndActiveTrue(String code);
}
