package com.skouna.reservator.reservation.staff;

import com.skouna.reservator.catalog.organization.OrganizationRole;
import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.exception.ResourceNotFoundException;
import com.skouna.reservator.identity.user.IdentityService;
import com.skouna.reservator.reservation.audit.AuditService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StaffMembershipApiTest {

    private static final String ISSUER = "https://identity.example.com";
    private static final String ADMIN_SUBJECT = "staff-api-admin";
    private static final String STAFF_SUBJECT = "staff-api-staff";
    private static final String STAFF_PATH = "/api/v1/organizations/{organizationId}/staff/{userId}";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    IdentityService identityService;

    @Autowired
    OrganizationService organizationService;

    @Autowired
    AuditService auditService;

    @Test
    @DisplayName("GIVEN an organization ADMIN and a registered user WHEN adding STAFF membership THEN the user gains staff access and the mutation is audited")
    void assignsStaffMembership() throws Exception {
        var adminId = register(ADMIN_SUBJECT);
        var organizationId = provision(adminId);
        var staffId = register(STAFF_SUBJECT);

        mockMvc.perform(put(STAFF_PATH, organizationId, staffId)
                        .with(jwt().jwt(token -> token.issuer(ISSUER).subject(ADMIN_SUBJECT)))
                        .header("X-Correlation-ID", "add-staff"))
                .andExpect(status().isNoContent());

        assertThat(organizationService.requireStaff(organizationId, staffId)).isEqualTo(OrganizationRole.STAFF);
        var audit = auditService.findLatest(organizationId, "ORGANIZATION_MEMBERSHIP", staffId).orElseThrow();
        assertThat(audit.action()).isEqualTo("STAFF_MEMBERSHIP_ADDED");
        assertThat(audit.actorUserId()).isEqualTo(adminId);
        assertThat(audit.correlationId()).isEqualTo("add-staff");
    }

    @Test
    @DisplayName("GIVEN an organization ADMIN and existing STAFF membership WHEN removing it THEN the user loses staff access and the mutation is audited")
    void removesStaffMembership() throws Exception {
        var adminId = register(ADMIN_SUBJECT);
        var organizationId = provision(adminId);
        var staffId = register(STAFF_SUBJECT);
        organizationService.addStaff(new OrganizationService.StaffMembershipCommand(
                organizationId, adminId, staffId));

        mockMvc.perform(delete(STAFF_PATH, organizationId, staffId)
                        .with(jwt().jwt(token -> token.issuer(ISSUER).subject(ADMIN_SUBJECT)))
                        .header("X-Correlation-ID", "remove-staff"))
                .andExpect(status().isNoContent());

        var audit = auditService.findLatest(organizationId, "ORGANIZATION_MEMBERSHIP", staffId).orElseThrow();
        assertThat(audit.action()).isEqualTo("STAFF_MEMBERSHIP_REMOVED");
        assertThat(audit.actorUserId()).isEqualTo(adminId);
        assertThat(audit.correlationId()).isEqualTo("remove-staff");
        assertThatThrownBy(() -> organizationService.requireStaff(organizationId, staffId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("GIVEN a user who already belongs to another organization WHEN an ADMIN assigns them as STAFF THEN the user is hidden")
    void hidesStaffFromAnotherOrganization() throws Exception {
        var organizationId = provision(register(ADMIN_SUBJECT));
        var otherAdminId = register("staff-api-other-admin");
        var otherOrganizationId = provision(otherAdminId);
        var staffId = register(STAFF_SUBJECT);
        organizationService.addStaff(new OrganizationService.StaffMembershipCommand(
                otherOrganizationId, otherAdminId, staffId));

        mockMvc.perform(put(STAFF_PATH, organizationId, staffId)
                        .with(jwt().jwt(token -> token.issuer(ISSUER).subject(ADMIN_SUBJECT))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        assertThat(auditService.findLatest(organizationId, "ORGANIZATION_MEMBERSHIP", staffId)).isEmpty();
    }

    private UUID register(String subject) {
        return identityService.resolve(new IdentityService.ResolveOidcIdentityCommand(ISSUER, subject)).userId();
    }

    private UUID provision(UUID adminId) {
        return organizationService.provision(
                new OrganizationService.ProvisionOrganizationCommand("Athens Sports Club", adminId)).organizationId();
    }
}
