package com.skouna.reservator.catalog.venue;

import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

@Service
public class VenueService {

    private final VenueRepository venueRepository;

    VenueService(VenueRepository venueRepository) {
        this.venueRepository = venueRepository;
    }

    @Transactional
    public VenueResult create(CreateVenueCommand command) {
        return toResult(venueRepository.save(new VenueEntity(command)));
    }

    @Transactional(readOnly = true)
    public VenueResult get(UUID organizationId, UUID venueId) {
        return venueRepository.findByIdAndOrganizationId(venueId, organizationId)
                .map(this::toResult)
                .orElseThrow(() -> venueNotFound(venueId));
    }

    @Transactional(readOnly = true)
    public Optional<UUID> findActiveVenueOrganization(UUID venueId) {
        return findActiveForAvailability(venueId)
                .map(AvailabilityVenue::organizationId);
    }

    @Transactional(readOnly = true)
    public Optional<AvailabilityVenue> findActiveForAvailability(UUID venueId) {
        return venueRepository.findActiveVenue(venueId)
                .map(venue -> new AvailabilityVenue(venue.getOrganizationId(), venue.getTimeZone()));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public VenueResult lock(UUID organizationId, UUID venueId) {
        return toResult(findForUpdate(organizationId, venueId));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public VenueResult setActive(UUID organizationId, UUID venueId, boolean active) {
        var venue = findForUpdate(organizationId, venueId);
        venue.setActive(active);
        return toResult(venue);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public VenueResult setTimeZone(UUID organizationId, UUID venueId, String timeZone) {
        var venue = findForUpdate(organizationId, venueId);
        venue.setTimeZone(timeZone);
        return toResult(venue);
    }

    private VenueEntity findForUpdate(UUID organizationId, UUID venueId) {
        return venueRepository.findForUpdateByIdAndOrganizationId(venueId, organizationId)
                .orElseThrow(() -> venueNotFound(venueId));
    }

    private ResourceNotFoundException venueNotFound(UUID venueId) {
        return new ResourceNotFoundException(ErrorCode.RESOURCE_NOT_FOUND, "Venue not found: " + venueId);
    }

    public record AvailabilityVenue(UUID organizationId, String timeZone) {
    }

    private VenueResult toResult(VenueEntity venue) {
        return new VenueResult(
                venue.getId(),
                venue.getOrganizationId(),
                venue.getName(),
                new AddressResult(
                        venue.getAddressLine1(),
                        venue.getAddressLine2(),
                        venue.getCity(),
                        venue.getRegion(),
                        venue.getPostalCode(),
                        venue.getCountryCode()),
                venue.getLatitude(),
                venue.getLongitude(),
                venue.getTimeZone(),
                venue.isActive());
    }

    public record CreateVenueCommand(
            UUID organizationId,
            String name,
            AddressCommand address,
            BigDecimal latitude,
            BigDecimal longitude,
            String timeZone,
            boolean active) {
    }

    public record AddressCommand(
            String line1,
            String line2,
            String city,
            String region,
            String postalCode,
            String countryCode) {
    }

    public record VenueResult(
            UUID id,
            UUID organizationId,
            String name,
            AddressResult address,
            BigDecimal latitude,
            BigDecimal longitude,
            String timeZone,
            boolean active) {
    }

    public record AddressResult(
            String line1,
            String line2,
            String city,
            String region,
            String postalCode,
            String countryCode) {
    }
}
