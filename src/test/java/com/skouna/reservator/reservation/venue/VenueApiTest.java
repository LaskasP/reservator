package com.skouna.reservator.reservation.venue;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.identity.user.IdentityService;
import com.jayway.jsonpath.JsonPath;
import com.skouna.reservator.reservation.audit.AuditService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class VenueApiTest {

    private static final String ISSUER = "https://identity.example.com";
    private static final String ADMIN_SUBJECT = "00u-admin-venue";
    private static final String OTHER_ADMIN_SUBJECT = "00u-other-admin";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    IdentityService identityService;

    @Autowired
    OrganizationService organizationService;

    @Autowired
    AuditService auditService;

    @Test
    @DisplayName("GIVEN an organization ADMIN WHEN creating the first venue THEN the versioned API returns the structured venue")
    void createsFirstVenue() throws Exception {
        var organizationId = provisionOrganization(ADMIN_SUBJECT);

        mockMvc.perform(post("/api/v1/organizations/{organizationId}/venues", organizationId)
                        .with(jwt().jwt(token -> token.issuer(ISSUER).subject(ADMIN_SUBJECT)))
                        .header("Idempotency-Key", UUID.randomUUID())
                        .header("X-Correlation-ID", "correlation-create-venue")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validVenueRequest()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.organizationId").value(organizationId.toString()))
                .andExpect(jsonPath("$.name").value("Athens Central"))
                .andExpect(jsonPath("$.address.city").value("Athens"))
                .andExpect(jsonPath("$.address.countryCode").value("GR"))
                .andExpect(jsonPath("$.latitude").value(37.9838))
                .andExpect(jsonPath("$.longitude").value(23.7275))
                .andExpect(jsonPath("$.timeZone").value("Europe/Athens"))
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    @DisplayName("GIVEN a created venue WHEN the same idempotency key and payload are retried THEN the original venue is returned")
    void returnsOriginalVenueForIdempotentRetry() throws Exception {
        var organizationId = provisionOrganization(ADMIN_SUBJECT);
        var idempotencyKey = UUID.randomUUID();

        var firstResponse = mockMvc.perform(post("/api/v1/organizations/{organizationId}/venues", organizationId)
                        .with(jwt().jwt(token -> token.issuer(ISSUER).subject(ADMIN_SUBJECT)))
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validVenueRequest()))
                .andExpect(status().isCreated())
                .andReturn();
        var firstVenueId = JsonPath.read(
                firstResponse.getResponse().getContentAsString(),
                "$.id").toString();

        mockMvc.perform(post("/api/v1/organizations/{organizationId}/venues", organizationId)
                        .with(jwt().jwt(token -> token.issuer(ISSUER).subject(ADMIN_SUBJECT)))
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validVenueRequest()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(firstVenueId));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("GIVEN concurrent identical venue commands WHEN they use one idempotency key THEN every request returns the same venue")
    void convergesConcurrentIdempotentRequests() throws Exception {
        var subject = "00u-concurrent-" + UUID.randomUUID();
        var organizationId = provisionOrganization(subject);
        var idempotencyKey = UUID.randomUUID();
        var requestCount = 8;
        var start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(requestCount)) {
            var requests = IntStream.range(0, requestCount)
                    .mapToObj(index -> executor.submit(() -> {
                        start.await();
                        return mockMvc.perform(post(
                                                "/api/v1/organizations/{organizationId}/venues",
                                                organizationId)
                                        .with(jwt().jwt(token -> token
                                                .issuer(ISSUER)
                                                .subject(subject)))
                                        .header("Idempotency-Key", idempotencyKey)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(validVenueRequest()))
                                .andExpect(status().isCreated())
                                .andReturn()
                                .getResponse()
                                .getContentAsString();
                    }))
                    .toList();

            start.countDown();

            var venueIds = new HashSet<String>();
            for (var request : requests) {
                venueIds.add(JsonPath.read(request.get(), "$.id").toString());
            }
            assertThat(venueIds).hasSize(1);
        }
    }

    @Test
    @DisplayName("GIVEN a used idempotency key WHEN it is retried with a different payload THEN a 409 Problem Detail is returned")
    void rejectsIdempotencyKeyReusedWithDifferentPayload() throws Exception {
        var organizationId = provisionOrganization(ADMIN_SUBJECT);
        var idempotencyKey = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/organizations/{organizationId}/venues", organizationId)
                        .with(jwt().jwt(token -> token.issuer(ISSUER).subject(ADMIN_SUBJECT)))
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validVenueRequest()))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/organizations/{organizationId}/venues", organizationId)
                        .with(jwt().jwt(token -> token.issuer(ISSUER).subject(ADMIN_SUBJECT)))
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validVenueRequest().replace("Athens Central", "Other Venue")))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"))
                .andExpect(jsonPath("$.errorCode").doesNotExist())
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    @DisplayName("GIVEN an organization ADMIN and existing venue WHEN reading it THEN the versioned API returns the venue")
    void readsVenue() throws Exception {
        var organizationId = provisionOrganization(ADMIN_SUBJECT);
        var createResponse = mockMvc.perform(
                        post("/api/v1/organizations/{organizationId}/venues", organizationId)
                                .with(jwt().jwt(token -> token.issuer(ISSUER).subject(ADMIN_SUBJECT)))
                                .header("Idempotency-Key", UUID.randomUUID())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(validVenueRequest()))
                .andExpect(status().isCreated())
                .andReturn();
        var venueId = JsonPath.read(
                createResponse.getResponse().getContentAsString(),
                "$.id").toString();

        mockMvc.perform(get(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}",
                        organizationId,
                        venueId)
                        .with(jwt().jwt(token -> token.issuer(ISSUER).subject(ADMIN_SUBJECT))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(venueId))
                .andExpect(jsonPath("$.organizationId").value(organizationId.toString()));
    }

    @Test
    @DisplayName("GIVEN an ADMIN from another organization WHEN reading a venue THEN its identifier is hidden behind 404")
    void hidesVenueFromAnotherOrganization() throws Exception {
        var organizationId = provisionOrganization(ADMIN_SUBJECT);
        var createResponse = mockMvc.perform(
                        post("/api/v1/organizations/{organizationId}/venues", organizationId)
                                .with(jwt().jwt(token -> token.issuer(ISSUER).subject(ADMIN_SUBJECT)))
                                .header("Idempotency-Key", UUID.randomUUID())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(validVenueRequest()))
                .andExpect(status().isCreated())
                .andReturn();
        var venueId = JsonPath.read(
                createResponse.getResponse().getContentAsString(),
                "$.id").toString();
        provisionOrganization(OTHER_ADMIN_SUBJECT);

        mockMvc.perform(get(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}",
                        organizationId,
                        venueId)
                        .with(jwt().jwt(token -> token.issuer(ISSUER).subject(OTHER_ADMIN_SUBJECT))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("GIVEN an organization ADMIN WHEN creating a venue THEN required safe audit evidence is recorded")
    void auditsVenueCreation() throws Exception {
        var organizationId = provisionOrganization(ADMIN_SUBJECT);
        var actorUserId = identityService.resolve(
                new IdentityService.ResolveOidcIdentityCommand(
                        ISSUER,
                        ADMIN_SUBJECT)).userId();

        var response = mockMvc.perform(post(
                        "/api/v1/organizations/{organizationId}/venues",
                        organizationId)
                        .with(jwt().jwt(token -> token.issuer(ISSUER).subject(ADMIN_SUBJECT)))
                        .header("Idempotency-Key", UUID.randomUUID())
                        .header("X-Correlation-ID", "correlation-audit-venue")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validVenueRequest()))
                .andExpect(status().isCreated())
                .andReturn();
        var venueId = UUID.fromString(JsonPath.read(
                response.getResponse().getContentAsString(),
                "$.id").toString());

        var auditEntry = auditService.findLatest(
                        organizationId,
                        "VENUE",
                        venueId)
                .orElseThrow();
        assertThat(auditEntry.actorUserId()).isEqualTo(actorUserId);
        assertThat(auditEntry.organizationId()).isEqualTo(organizationId);
        assertThat(auditEntry.action()).isEqualTo("VENUE_CREATED");
        assertThat(auditEntry.targetType()).isEqualTo("VENUE");
        assertThat(auditEntry.targetId()).isEqualTo(venueId);
        assertThat(auditEntry.occurredAt()).isNotNull();
        assertThat(auditEntry.correlationId()).isEqualTo("correlation-audit-venue");
        assertThat(auditEntry.safeData()).contains("Athens Central");
        assertThat(auditEntry.safeData()).doesNotContain("00u-admin-venue");
    }

    @Test
    @DisplayName("GIVEN a non-IANA venue time zone WHEN creating a venue THEN semantic validation returns 422")
    void rejectsNonIanaTimeZone() throws Exception {
        var organizationId = provisionOrganization(ADMIN_SUBJECT);

        mockMvc.perform(post("/api/v1/organizations/{organizationId}/venues", organizationId)
                        .with(jwt().jwt(token -> token.issuer(ISSUER).subject(ADMIN_SUBJECT)))
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validVenueRequest().replace("Europe/Athens", "Invalid/Zone")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.errors[0].pointer").value("/timeZone"))
                .andExpect(jsonPath("$.errors[0].code").value("INVALID_TIME_ZONE"));
    }

    @Test
    @DisplayName("GIVEN no authenticated OIDC principal WHEN creating a venue THEN a 401 Problem Detail is returned")
    void rejectsUnauthenticatedVenueCreation() throws Exception {
        mockMvc.perform(post(
                        "/api/v1/organizations/{organizationId}/venues",
                        UUID.randomUUID())
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validVenueRequest()))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    @DisplayName("GIVEN malformed JSON WHEN creating a venue THEN a 400 Problem Detail is returned")
    void rejectsMalformedJson() throws Exception {
        var organizationId = provisionOrganization(ADMIN_SUBJECT);

        mockMvc.perform(post("/api/v1/organizations/{organizationId}/venues", organizationId)
                        .with(jwt().jwt(token -> token.issuer(ISSUER).subject(ADMIN_SUBJECT)))
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    @DisplayName("GIVEN no idempotency key WHEN creating a venue THEN a 400 Problem Detail is returned")
    void requiresIdempotencyKey() throws Exception {
        var organizationId = provisionOrganization(ADMIN_SUBJECT);

        mockMvc.perform(post("/api/v1/organizations/{organizationId}/venues", organizationId)
                        .with(jwt().jwt(token -> token.issuer(ISSUER).subject(ADMIN_SUBJECT)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validVenueRequest()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    @DisplayName("GIVEN an ADMIN from another organization WHEN creating a venue THEN the organization identifier is hidden behind 404")
    void hidesOrganizationFromAnotherAdminDuringVenueCreation() throws Exception {
        var organizationId = provisionOrganization(ADMIN_SUBJECT);
        provisionOrganization(OTHER_ADMIN_SUBJECT);

        mockMvc.perform(post("/api/v1/organizations/{organizationId}/venues", organizationId)
                        .with(jwt().jwt(token -> token.issuer(ISSUER).subject(OTHER_ADMIN_SUBJECT)))
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validVenueRequest()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    private UUID provisionOrganization(String subject) {
        var userId = identityService.resolve(
                new IdentityService.ResolveOidcIdentityCommand(ISSUER, subject)).userId();
        return organizationService.provision(
                new OrganizationService.ProvisionOrganizationCommand(
                        "Athens Sports Club",
                        userId)).organizationId();
    }

    private String validVenueRequest() {
        return """
                {
                  "name": "Athens Central",
                  "address": {
                    "line1": "1 Ermou Street",
                    "line2": null,
                    "city": "Athens",
                    "region": "Attica",
                    "postalCode": "10563",
                    "countryCode": "GR"
                  },
                  "latitude": 37.9838,
                  "longitude": 23.7275,
                  "timeZone": "Europe/Athens",
                  "active": false
                }
                """;
    }
}
