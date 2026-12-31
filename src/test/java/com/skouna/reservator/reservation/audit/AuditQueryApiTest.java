package com.skouna.reservator.reservation.audit;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.identity.user.IdentityService;
import com.skouna.reservator.reservation.policy.BookingPolicyService;
import com.skouna.reservator.reservation.AuditClockFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(AuditClockFixture.class)
class AuditQueryApiTest {

    private static final String ISSUER = "https://identity.example.com";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    IdentityService identityService;

    @Autowired
    OrganizationService organizationService;

    @Autowired
    AuditService auditService;

    @Autowired
    BookingPolicyService bookingPolicies;

    @Test
    @DisplayName("GIVEN two organizations with audit entries WHEN an admin lists audit THEN the page contains only their organization's full audit evidence")
    void listsOnlyOwnedAuditEntriesForAdmin() throws Exception {
        var admin = provisionOrganization();
        var otherAdmin = provisionOrganization();
        var target = UUID.randomUUID();
        record(admin, "BOOKING_POLICY_CONFIGURED", "BOOKING_POLICY", target);
        record(otherAdmin, "BOOKING_POLICY_CONFIGURED", "BOOKING_POLICY", UUID.randomUUID());

        mockMvc.perform(listAudit(admin.organizationId(), admin.subject()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].actorId").value(admin.actorId().toString()))
                .andExpect(jsonPath("$.items[0].organizationId").value(admin.organizationId().toString()))
                .andExpect(jsonPath("$.items[0].action").value("BOOKING_POLICY_CONFIGURED"))
                .andExpect(jsonPath("$.items[0].targetType").value("BOOKING_POLICY"))
                .andExpect(jsonPath("$.items[0].targetId").value(target.toString()))
                .andExpect(jsonPath("$.items[0].occurredAt").isString())
                .andExpect(jsonPath("$.items[0].correlationId").value("audit-query-test"))
                .andExpect(jsonPath("$.items[0].safeData").value("before=null;after={active=true}"));
    }

    @Test
    @DisplayName("GIVEN reservation resource-block and administrative audit entries WHEN staff lists audit THEN only operational evidence is visible")
    void limitsStaffToOperationalEvidence() throws Exception {
        var admin = provisionOrganization();
        var subject = "audit-staff-" + UUID.randomUUID();
        var actorId = identityService.resolve(new IdentityService.ResolveOidcIdentityCommand(ISSUER, subject)).userId();
        organizationService.addStaff(new OrganizationService.StaffMembershipCommand(
                admin.organizationId(), admin.actorId(), actorId));
        record(admin, "RESERVATION_APPROVED", "RESERVATION", UUID.randomUUID());
        record(admin, "RESOURCE_BLOCK_CREATED", "RESOURCE_BLOCK", UUID.randomUUID());
        record(admin, "VENUE_BLOCK_CREATED", "VENUE_BLOCK", UUID.randomUUID());
        record(admin, "BOOKING_POLICY_CONFIGURED", "BOOKING_POLICY", UUID.randomUUID());

        mockMvc.perform(listAudit(admin.organizationId(), subject))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[*].targetType",
                        containsInAnyOrder("RESERVATION", "RESOURCE_BLOCK")));
    }

    @Test
    @DisplayName("GIVEN matching and unrelated audit entries WHEN an admin filters and pages by time THEN only matching evidence contributes to the page")
    void filtersAndPaginatesAuditEvidence() throws Exception {
        var admin = provisionOrganization();
        var otherActor = provisionOrganization();
        var target = UUID.randomUUID();
        var from = OffsetDateTime.parse("2026-07-14T00:00:00+02:00");
        record(admin, "BOOKING_POLICY_CONFIGURED", "BOOKING_POLICY", target, "first");
        record(admin, "BOOKING_POLICY_CONFIGURED", "BOOKING_POLICY", target, "second");
        record(admin, "RESOURCE_SCHEDULE_ASSIGNED", "BOOKING_POLICY", target);
        record(admin, "BOOKING_POLICY_CONFIGURED", "BOOKABLE_RESOURCE", target);
        record(admin, "BOOKING_POLICY_CONFIGURED", "BOOKING_POLICY", UUID.randomUUID());
        record(new OrganizationAdmin(admin.organizationId(), otherActor.actorId(), otherActor.subject()),
                "BOOKING_POLICY_CONFIGURED", "BOOKING_POLICY", target);
        var to = OffsetDateTime.parse("2026-07-16T00:00:00+02:00");

        mockMvc.perform(listAudit(admin.organizationId(), admin.subject())
                        .param("from", from.toString())
                        .param("to", to.toString())
                        .param("actorId", admin.actorId().toString())
                        .param("action", "BOOKING_POLICY_CONFIGURED")
                        .param("targetType", "BOOKING_POLICY")
                        .param("targetId", target.toString())
                        .param("page", "1")
                        .param("size", "1")
                        .param("sort", "occurredAt,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].correlationId").value("second"));

        mockMvc.perform(listAudit(admin.organizationId(), admin.subject())
                        .param("from", to.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("GIVEN an existing booking policy WHEN an admin changes its rules THEN audit shows safe values before and after the edit")
    void recordsBookingPolicyChanges() throws Exception {
        var admin = provisionOrganization();
        bookingPolicies.configure(new BookingPolicyService.ConfigureBookingPolicyCommand(
                admin.organizationId(), admin.actorId(), "original-policy", 5, 30, 21, "AUTO_CONFIRM", 60, 30));
        bookingPolicies.configure(new BookingPolicyService.ConfigureBookingPolicyCommand(
                admin.organizationId(), admin.actorId(), "revised-policy", 10, 45, 28, "MANUAL_APPROVAL", 90, 45));

        mockMvc.perform(listAudit(admin.organizationId(), admin.subject())
                        .param("action", "BOOKING_POLICY_CONFIGURED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].correlationId").value("revised-policy"))
                .andExpect(jsonPath("$.items[0].safeData").value(
                        allOf(
                                containsString("before={holdTtlMinutes=5,minimumNoticeMinutes=30,maximumAdvanceDays=21,confirmationMode=AUTO_CONFIRM,cancellationCutoffMinutes=60,approvalTimeoutMinutes=30}"),
                                containsString("after={holdTtlMinutes=10,minimumNoticeMinutes=45,maximumAdvanceDays=28,confirmationMode=MANUAL_APPROVAL,cancellationCutoffMinutes=90,approvalTimeoutMinutes=45}"))));
    }

    @Test
    @DisplayName("GIVEN audit identifiers in another organization WHEN an admin filters for them THEN each is hidden like an absent identifier")
    void hidesForeignAuditIdentifiers() throws Exception {
        var admin = provisionOrganization();
        var other = provisionOrganization();
        var target = UUID.randomUUID();
        record(other, "BOOKING_POLICY_CONFIGURED", "BOOKING_POLICY", target);

        mockMvc.perform(listAudit(admin.organizationId(), admin.subject()).param("targetId", target.toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        mockMvc.perform(listAudit(admin.organizationId(), admin.subject()).param("actorId", other.actorId().toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        mockMvc.perform(listAudit(other.organizationId(), admin.subject()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("GIVEN unsupported paging parameters WHEN an admin lists audit THEN validation rejects the page size and sort")
    void rejectsUnsupportedPaging() throws Exception {
        var admin = provisionOrganization();
        mockMvc.perform(listAudit(admin.organizationId(), admin.subject())
                        .param("size", "101")
                        .param("sort", "targetType,asc"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[*].pointer", containsInAnyOrder("/size", "/sort")));
    }

    private OrganizationAdmin provisionOrganization() {
        var subject = "audit-admin-" + UUID.randomUUID();
        var actorId = identityService.resolve(new IdentityService.ResolveOidcIdentityCommand(ISSUER, subject)).userId();
        var organizationId = organizationService.provision(
                new OrganizationService.ProvisionOrganizationCommand("Audit Sports Club", actorId)).organizationId();
        return new OrganizationAdmin(organizationId, actorId, subject);
    }

    private void record(OrganizationAdmin admin, String action, String targetType, UUID targetId) {
        record(admin, action, targetType, targetId, "audit-query-test");
    }

    private void record(OrganizationAdmin admin, String action, String targetType, UUID targetId, String correlationId) {
        auditService.record(new AuditService.RecordAuditCommand(
                admin.actorId(), admin.organizationId(), action, targetType,
                targetId, correlationId, "before=null;after={active=true}"));
    }

    private MockHttpServletRequestBuilder listAudit(UUID organizationId, String subject) {
        return get("/api/v1/organizations/{organizationId}/audit", organizationId)
                .with(jwt().jwt(token -> token.issuer(ISSUER).subject(subject)));
    }

    private record OrganizationAdmin(UUID organizationId, UUID actorId, String subject) {
    }
}

