package com.skouna.reservator.catalog.resource;

import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.List;

@Service
public class BookableResourceService {

    private final BookableResourceRepository repository;

    private final VenueService venueService;

    BookableResourceService(BookableResourceRepository repository, VenueService venueService) {
        this.venueService = venueService;
        this.repository = repository;
    }

    @Transactional
    public ResourceResult create(CreateResourceCommand command) {
        venueService.lock(command.organizationId(), command.venueId());
        return toResult(repository.save(new BookableResourceEntity(command)));
    }

    @Transactional(readOnly = true)
    public ResourceResult get(UUID organizationId, UUID resourceId) {
        return repository.findByIdAndOrganizationId(resourceId, organizationId)
                .map(this::toResult)
                .orElseThrow(() -> new ResourceNotFoundException(
                        ErrorCode.RESOURCE_NOT_FOUND, "Bookable resource not found: " + resourceId));
    }

    @Transactional(readOnly = true)
    public ResourceResult get(UUID organizationId, UUID venueId, UUID resourceId) {
        return toResult(find(organizationId, venueId, resourceId));
    }

    @Transactional
    public ResourceResult activate(
            UUID organizationId,
            UUID venueId,
            UUID resourceId) {
        var resource = find(organizationId, venueId, resourceId);
        resource.activate();
        return toResult(repository.save(resource));
    }

    @Transactional(readOnly = true)
    public List<ResourceResult> findActiveByVenue(UUID organizationId, UUID venueId) {
        return repository.findByOrganizationIdAndVenueIdAndActiveTrue(organizationId, venueId)
                .stream()
                .map(this::toResult)
                .toList();
    }

    @Transactional(readOnly = true)
    public ResourceScope resolveScope(UUID resourceId) {
        return repository.findScopeById(resourceId)
                .map(scope -> new ResourceScope(scope.getOrganizationId(), scope.getVenueId()))
                .orElseThrow(() -> resourceNotFound(resourceId));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public ResourceResult lock(UUID organizationId, UUID venueId, UUID resourceId) {
        return toResult(findForUpdate(organizationId, venueId, resourceId));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public List<ResourceResult> lockAll(UUID organizationId, UUID venueId) {
        return repository.findByOrganizationIdAndVenueIdOrderById(organizationId, venueId)
                .stream()
                .map(this::toResult)
                .toList();
    }

    private BookableResourceEntity find(
            UUID organizationId,
            UUID venueId,
            UUID resourceId) {
        return repository.findByIdAndOrganizationIdAndVenueId(
                        resourceId,
                        organizationId,
                        venueId)
                .orElseThrow(() -> resourceNotFound(resourceId));
    }

    private ResourceResult toResult(BookableResourceEntity resource) {
        return new ResourceResult(
                resource.getId(),
                resource.getOrganizationId(),
                resource.getVenueId(),
                resource.getName(),
                resource.getDescription(),
                resource.isActive());
    }

    private ResourceNotFoundException resourceNotFound(UUID resourceId) {
        return new ResourceNotFoundException(ErrorCode.RESOURCE_NOT_FOUND, "Bookable resource not found: " + resourceId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public ResourceResult deactivate(UUID organizationId, UUID venueId, UUID resourceId) {
        var resource = findForUpdate(organizationId, venueId, resourceId);
        resource.deactivate();
        return toResult(resource);
    }

    private BookableResourceEntity findForUpdate(UUID organizationId, UUID venueId, UUID resourceId) {
        return repository.findForUpdateByIdAndOrganizationIdAndVenueId(resourceId, organizationId, venueId)
                .orElseThrow(() -> resourceNotFound(resourceId));
    }

    public record ResourceScope(UUID organizationId, UUID venueId) {
    }

    public record CreateResourceCommand(
            UUID organizationId,
            UUID venueId,
            String name,
            String description) {
    }

    public record ResourceResult(
            UUID id,
            UUID organizationId,
            UUID venueId,
            String name,
            String description,
            boolean active) {
    }
}
