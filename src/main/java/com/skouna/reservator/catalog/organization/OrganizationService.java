package com.skouna.reservator.catalog.organization;

import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.ResourceNotFoundException;
import com.skouna.reservator.identity.user.IdentityService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
public class OrganizationService {

    private final OrganizationRepository organizationRepository;
    private final OrganizationMembershipRepository membershipRepository;
    private final IdentityService identityService;

    OrganizationService(
            OrganizationRepository organizationRepository,
            OrganizationMembershipRepository membershipRepository,
            IdentityService identityService) {
        this.organizationRepository = organizationRepository;
        this.membershipRepository = membershipRepository;
        this.identityService = identityService;
    }

    @Transactional
    public OrganizationResult provision(ProvisionOrganizationCommand command) {
        lockRegisteredUser(command.initialAdminUserId());
        var organization = organizationRepository.save(new OrganizationEntity(command.name()));
        membershipRepository.save(new OrganizationMembershipEntity(
                organization.getId(),
                command.initialAdminUserId(),
                OrganizationRole.ADMIN));
        return new OrganizationResult(organization.getId(), organization.getName());
    }

    @Transactional(readOnly = true)
    public boolean hasAdminMembership(UUID organizationId, UUID userId) {
        return membershipRepository.existsByOrganizationIdAndUserIdAndRole(
                organizationId,
                userId,
                OrganizationRole.ADMIN);
    }

    @Transactional
    public void lockForAdminOperation(AdminOperationCommand command) {
        var organizationExists = organizationRepository
                .findByIdForUpdate(command.organizationId())
                .isPresent();
        if (!organizationExists) {
            throw organizationNotFound(command.organizationId());
        }
        requireAdmin(command.organizationId(), command.actorUserId());
    }

    @Transactional(readOnly = true)
    public OrganizationRole requireStaff(UUID organizationId, UUID actorId) {
        return membershipRepository.findByOrganizationIdAndUserId(organizationId, actorId)
                .map(OrganizationMembershipEntity::getRole)
                .orElseThrow(() -> organizationNotFound(organizationId));
    }

    @Transactional(readOnly = true)
    public void requireAdmin(UUID organizationId, UUID actorId) {
        if (!hasAdminMembership(organizationId, actorId)) {
            throw organizationNotFound(organizationId);
        }
    }

    @Transactional(readOnly = true)
    public void requireRegisteredUser(UUID userId) {
        if (!identityService.exists(userId)) {
            throw userNotFound(userId);
        }
    }

    @Transactional
    public boolean addStaff(StaffMembershipCommand command) {
        if (lockStaffMembership(command).isPresent()) {
            return false;
        }
        membershipRepository.save(new OrganizationMembershipEntity(
                command.organizationId(), command.userId(), OrganizationRole.STAFF));
        return true;
    }

    @Transactional
    public boolean removeStaff(StaffMembershipCommand command) {
        var membership = lockStaffMembership(command);
        membership.ifPresent(membershipRepository::delete);
        return membership.isPresent();
    }

    private Optional<OrganizationMembershipEntity> lockStaffMembership(StaffMembershipCommand command) {
        lockForAdminOperation(new AdminOperationCommand(command.organizationId(), command.actorUserId()));
        lockRegisteredUser(command.userId());
        var membership = membershipRepository.findByUserId(command.userId());
        membership.ifPresent(existing -> {
            if (!existing.getOrganizationId().equals(command.organizationId())
                    || existing.getRole() != OrganizationRole.STAFF) {
                throw userNotFound(command.userId());
            }
        });
        return membership;
    }

    private void lockRegisteredUser(UUID userId) {
        if (!identityService.lockIfExists(userId)) {
            throw userNotFound(userId);
        }
    }

    public record StaffMembershipCommand(UUID organizationId, UUID actorUserId, UUID userId) {
    }

    private ResourceNotFoundException userNotFound(UUID userId) {
        return new ResourceNotFoundException(ErrorCode.RESOURCE_NOT_FOUND, "User not found: " + userId);
    }

    private ResourceNotFoundException organizationNotFound(UUID organizationId) {
        return new ResourceNotFoundException(ErrorCode.RESOURCE_NOT_FOUND, "Organization not found: " + organizationId);
    }

    public record ProvisionOrganizationCommand(String name, UUID initialAdminUserId) {
    }

    public record OrganizationResult(UUID organizationId, String name) {
    }

    public record AdminOperationCommand(
            UUID organizationId,
            UUID actorUserId) {
    }
}
