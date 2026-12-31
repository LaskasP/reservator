package com.skouna.reservator.catalog.sport;

import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
public class SportService {

    private final SportRepository repository;

    SportService(SportRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public SportResult requireExisting(UUID id) {
        return repository.findById(id).map(this::toResult)
                .orElseThrow(() -> new ResourceNotFoundException(ErrorCode.RESOURCE_NOT_FOUND, "Sport not found."));
    }

    @Transactional(readOnly = true)
    public SportResult getActive(UUID id) {
        return repository.findById(id).filter(SportEntity::isActive).map(this::toResult)
                .orElseThrow(() -> new ResourceNotFoundException(ErrorCode.RESOURCE_NOT_FOUND, "Sport not found."));
    }

    @Transactional(readOnly = true)
    public SportResult getActiveByCode(String code) {
        return repository.findByCodeAndActiveTrue(code)
                .map(this::toResult)
                .orElseThrow(() -> new ResourceNotFoundException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Sport not found: " + code));
    }

    @Transactional(readOnly = true)
    public Optional<SportResult> findByCode(String code) {
        return repository.findByCode(code).map(this::toResult);
    }

    private SportResult toResult(SportEntity sport) {
        return new SportResult(sport.getId(), sport.getCode(), sport.getDisplayName(), sport.isActive());
    }

    public record SportResult(
            UUID id,
            String code,
            String displayName,
            boolean active) {
    }
}
