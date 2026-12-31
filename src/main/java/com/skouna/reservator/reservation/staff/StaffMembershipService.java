package com.skouna.reservator.reservation.staff;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.reservation.audit.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class StaffMembershipService {

    private final OrganizationService organizations;
    private final AuditService audit;

    StaffMembershipService(OrganizationService organizations, AuditService audit) {
        this.organizations = organizations;
        this.audit = audit;
    }

    @Transactional
    public void add(OrganizationService.StaffMembershipCommand command, String correlationId) {
        if (organizations.addStaff(command)) {
            record(command, correlationId, "STAFF_MEMBERSHIP_ADDED",
                    """
                    {"before":{"role":null},"after":{"role":"STAFF"}}
                    """.strip());
        }
    }

    @Transactional
    public void remove(OrganizationService.StaffMembershipCommand command, String correlationId) {
        if (organizations.removeStaff(command)) {
            record(command, correlationId, "STAFF_MEMBERSHIP_REMOVED",
                    """
                    {"before":{"role":"STAFF"},"after":{"role":null}}
                    """.strip());
        }
    }

    private void record(OrganizationService.StaffMembershipCommand command, String correlationId,
                        String action, String safeData) {
        audit.record(new AuditService.RecordAuditCommand(
                command.actorUserId(), command.organizationId(), action,
                "ORGANIZATION_MEMBERSHIP", command.userId(), correlationId, safeData));
    }
}
