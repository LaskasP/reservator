package com.skouna.reservator.reservation.availability;

import com.skouna.reservator.catalog.resource.BookableResourceService;
import com.skouna.reservator.catalog.sport.SportService;
import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.ResourceNotFoundException;
import com.skouna.reservator.exception.UnprocessableEntityException;
import com.skouna.reservator.reservation.policy.BookingPolicyService;
import com.skouna.reservator.reservation.resource.ResourceSportConfigurationService;
import com.skouna.reservator.reservation.booking.BookingCalendar;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AvailabilityService {
    private final VenueService venues;
    private final SportService sports;
    private final BookableResourceService resources;
    private final BookingCalendar calendar;
    private final ResourceSportConfigurationService configurations;
    private final BookingPolicyService policies;
    private final Clock clock;

    @Transactional(readOnly = true)
    public VenueAvailability browse(UUID venueId, String sportCode, LocalDate from, LocalDate to) {
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        if (days < 1 || days > 14) {
            throw new UnprocessableEntityException(ErrorCode.VALIDATION_FAILED,
                    "Choose between one and fourteen consecutive dates.",
                    List.of(new UnprocessableEntityException.FieldProblem(
                            "/to", "INVALID_RANGE", "Use an inclusive range of 1 to 14 days.")));
        }
        var sport = sports.findByCode(sportCode).orElseThrow(() ->
                new ResourceNotFoundException(ErrorCode.RESOURCE_NOT_FOUND, "Sport not found."));
        var venue = venues.findActiveForAvailability(venueId);
        var empty = new VenueAvailability(venueId, sport.id(), List.of());
        if (!sport.active() || venue.isEmpty()) {
            return empty;
        }
        var organizationId = venue.orElseThrow().organizationId();
        var policy = policies.find(organizationId);
        if (policy.isEmpty()) {
            return empty;
        }

        var zone = ZoneId.of(venue.orElseThrow().timeZone());
        var now = clock.instant();
        var earliest = now.plus(policy.orElseThrow().minimumNoticeMinutes(), ChronoUnit.MINUTES);
        var lastDate = now.atZone(zone).toLocalDate().plusDays(policy.orElseThrow().maximumAdvanceDays());
        if (from.isAfter(lastDate) || to.isBefore(earliest.atZone(zone).toLocalDate())) {
            return empty;
        }
        var options = new ArrayList<VenueAvailability.Resource>();
        for (var resource : resources.findActiveByVenue(organizationId, venueId)) {
            var configuration = configurations.findActive(organizationId, resource.id(), sport);
            if (configuration.isEmpty()) {
                continue;
            }
            var rules = configuration.orElseThrow();
            var occupied = calendar.occupied(organizationId, venueId, resource.id(), now.atOffset(java.time.ZoneOffset.UTC),
                    from.atStartOfDay(zone).toOffsetDateTime(), to.plusDays(2).atStartOfDay(zone).toOffsetDateTime());
            var starts = new ArrayList<VenueAvailability.Start>();
            for (int day = 0; day < days; day++) {
                var date = from.plusDays(day);
                if (date.isAfter(lastDate) || date.isBefore(earliest.atZone(zone).toLocalDate())) {
                    continue;
                }
                for (var option : calendar.candidates(rules, sport.id(), date, zone)) {
                    var start = option.startsAt();
                    if (start.toInstant().isBefore(earliest)) {
                        continue;
                    }
                    var durations = option.allowedDurationsMinutes().stream()
                            .filter(minutes -> occupied.stream().noneMatch(interval ->
                                    interval.overlaps(start, start.plusMinutes((long) minutes + rules.postBookingBufferMinutes()))))
                            .toList();
                    if (!durations.isEmpty()) {
                        starts.add(new VenueAvailability.Start(start, durations));
                    }
                }
            }
            if (!starts.isEmpty()) {
                options.add(new VenueAvailability.Resource(resource.id(), starts));
            }
        }
        return new VenueAvailability(venueId, sport.id(), options);
    }
}
