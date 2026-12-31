package com.skouna.reservator.reservation.availability;

import com.skouna.reservator.catalog.resource.BookableResourceService;
import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.reservation.policy.BookingPolicyService;
import com.skouna.reservator.reservation.resource.ResourceSportConfigurationService;
import com.skouna.reservator.reservation.schedule.ResourceScheduleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class AvailabilityEligibilityService {

    private final BookableResourceService resourceService;
    private final VenueService venueService;
    private final BookingPolicyService bookingPolicyService;
    private final ResourceScheduleService resourceScheduleService;
    private final ResourceSportConfigurationService sportConfigurationService;

    AvailabilityEligibilityService(
            BookableResourceService resourceService,
            VenueService venueService,
            BookingPolicyService bookingPolicyService,
            ResourceScheduleService resourceScheduleService,
            ResourceSportConfigurationService sportConfigurationService) {
        this.resourceService = resourceService;
        this.venueService = venueService;
        this.bookingPolicyService = bookingPolicyService;
        this.resourceScheduleService = resourceScheduleService;
        this.sportConfigurationService = sportConfigurationService;
    }

    @Transactional(readOnly = true)
    public List<EligibleResource> findEligibleResources(
            UUID venueId,
            String sportCode) {
        var owner = venueService.findActiveVenueOrganization(venueId)
                .filter(bookingPolicyService::exists);
        if (owner.isEmpty()) {
            return List.of();
        }
        return resourceService.findActiveByVenue(owner.orElseThrow(), venueId)
                .stream()
                .filter(resource -> resourceScheduleService.hasAssignment(
                        resource.organizationId(),
                        resource.id()))
                .filter(resource -> sportConfigurationService.supportsActiveSport(
                        resource.organizationId(),
                        resource.id(),
                        sportCode))
                .map(resource -> new EligibleResource(
                        resource.organizationId(),
                        resource.venueId(),
                        resource.id(),
                        sportCode))
                .toList();
    }

    public record EligibleResource(
            UUID organizationId,
            UUID venueId,
            UUID resourceId,
            String sportCode) {
    }
}
