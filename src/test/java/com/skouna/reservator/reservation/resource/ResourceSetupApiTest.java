package com.skouna.reservator.reservation.resource;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.catalog.resource.BookableResourceService;
import com.skouna.reservator.catalog.sport.SportService;
import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.identity.user.IdentityService;
import com.jayway.jsonpath.JsonPath;
import com.skouna.reservator.reservation.audit.AuditService;
import com.skouna.reservator.reservation.availability.AvailabilityEligibilityService;
import com.skouna.reservator.reservation.AuditClockFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(AuditClockFixture.class)
class ResourceSetupApiTest {

    private static final String ISSUER = "https://identity.example.com";
    private static final String ADMIN_SUBJECT = "00u-admin-resource";
    private static final String OTHER_ADMIN_SUBJECT = "00u-other-resource-admin";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    IdentityService identityService;

    @Autowired
    OrganizationService organizationService;

    @Autowired
    VenueService venueService;

    @Autowired
    AuditService auditService;

    @Autowired
    AvailabilityEligibilityService eligibilityService;

    @Autowired
    BookableResourceService resourceService;

    @Autowired
    SportService sportService;

    @Autowired
    ResourceSportConfigurationService configurationService;

    @Test
    @DisplayName("GIVEN an organization ADMIN and venue WHEN creating a bookable resource THEN it is inactive and ineligible for availability")
    void createsInactiveBookableResource() throws Exception {
        var organizationId = provisionOrganization();
        var venueId = createVenue(organizationId);

        mockMvc.perform(post(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources",
                        organizationId,
                        venueId)
                        .with(jwt().jwt(token -> token
                                .issuer(ISSUER)
                                .subject(ADMIN_SUBJECT)))
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Panoramic Court 1",
                                  "description": "Covered padel court"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.organizationId").value(organizationId.toString()))
                .andExpect(jsonPath("$.venueId").value(venueId.toString()))
                .andExpect(jsonPath("$.name").value("Panoramic Court 1"))
                .andExpect(jsonPath("$.description").value("Covered padel court"))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.eligibleForAvailability").value(false));
    }

    @Test
    @DisplayName("GIVEN an organization ADMIN WHEN configuring booking policy THEN every organization-wide booking rule is returned")
    void configuresOrganizationBookingPolicy() throws Exception {
        var organizationId = provisionOrganization();

        mockMvc.perform(put(
                        "/api/v1/organizations/{organizationId}/booking-policy",
                        organizationId)
                        .with(jwt().jwt(token -> token
                                .issuer(ISSUER)
                                .subject(ADMIN_SUBJECT)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "holdTtlMinutes": 10,
                                  "minimumNoticeMinutes": 60,
                                  "maximumAdvanceDays": 30,
                                  "confirmationMode": "AUTO_CONFIRM",
                                  "cancellationCutoffMinutes": 120,
                                  "approvalTimeoutMinutes": 30
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organizationId").value(
                        organizationId.toString()))
                .andExpect(jsonPath("$.holdTtlMinutes").value(10))
                .andExpect(jsonPath("$.minimumNoticeMinutes").value(60))
                .andExpect(jsonPath("$.maximumAdvanceDays").value(30))
                .andExpect(jsonPath("$.confirmationMode").value("AUTO_CONFIRM"))
                .andExpect(jsonPath("$.cancellationCutoffMinutes").value(120))
                .andExpect(jsonPath("$.approvalTimeoutMinutes").value(30));
    }

    @Test
    @DisplayName("GIVEN an organization ADMIN WHEN creating a named weekly schedule template THEN its venue-local window is returned")
    void createsWeeklyScheduleTemplate() throws Exception {
        var organizationId = provisionOrganization();

        mockMvc.perform(post(
                        "/api/v1/organizations/{organizationId}/schedule-templates",
                        organizationId)
                        .with(jwt().jwt(token -> token
                                .issuer(ISSUER)
                                .subject(ADMIN_SUBJECT)))
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Standard Week",
                                  "windows": [
                                    {
                                      "dayOfWeek": "MONDAY",
                                      "startTime": "08:00",
                                      "endTime": "22:00",
                                      "endDayOffset": 0
                                    }
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.organizationId").value(
                        organizationId.toString()))
                .andExpect(jsonPath("$.name").value("Standard Week"))
                .andExpect(jsonPath("$.windows.length()").value(1))
                .andExpect(jsonPath("$.windows[0].dayOfWeek").value("MONDAY"))
                .andExpect(jsonPath("$.windows[0].startTime").value("08:00:00"))
                .andExpect(jsonPath("$.windows[0].endTime").value("22:00:00"))
                .andExpect(jsonPath("$.windows[0].endDayOffset").value(0));
    }

    @Test
    @DisplayName("GIVEN overlapping daily windows WHEN creating a schedule template THEN semantic validation returns 422")
    void rejectsOverlappingScheduleWindows() throws Exception {
        var organizationId = provisionOrganization();

        mockMvc.perform(post(
                        "/api/v1/organizations/{organizationId}/schedule-templates",
                        organizationId)
                        .with(jwt().jwt(token -> token
                                .issuer(ISSUER)
                                .subject(ADMIN_SUBJECT)))
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Overlapping Week",
                                  "windows": [
                                    {
                                      "dayOfWeek": "MONDAY",
                                      "startTime": "08:00",
                                      "endTime": "12:00",
                                      "endDayOffset": 0
                                    },
                                    {
                                      "dayOfWeek": "MONDAY",
                                      "startTime": "11:00",
                                      "endTime": "13:00",
                                      "endDayOffset": 0
                                    }
                                  ]
                                }
                                """))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].pointer").value("/windows"))
                .andExpect(jsonPath("$.errors[0].code").value(
                        "OVERLAPPING_WINDOWS"));
    }

    @Test
    @DisplayName("GIVEN a resource and weekly template WHEN an organization ADMIN attaches the template THEN the resource schedule assignment is returned")
    void attachesScheduleTemplateToResource() throws Exception {
        var organizationId = provisionOrganization();
        var venueId = createVenue(organizationId);
        var resourceId = createBookableResource(organizationId, venueId);
        var templateId = createScheduleTemplate(organizationId);

        mockMvc.perform(put(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/schedule",
                        organizationId,
                        venueId,
                                resourceId)
                        .with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scheduleTemplateId":"%s"}
                                """.formatted(templateId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organizationId").value(
                        organizationId.toString()))
                .andExpect(jsonPath("$.resourceId").value(resourceId.toString()))
                .andExpect(jsonPath("$.scheduleTemplateId").value(
                        templateId.toString()));
    }

    @Test
    @DisplayName("GIVEN an inactive resource and global Sport WHEN an organization ADMIN enables the Sport THEN its booking parameters are returned")
    void enablesGlobalSportForResource() throws Exception {
        var organizationId = provisionOrganization();
        var venueId = createVenue(organizationId);
        var resourceId = createBookableResource(organizationId, venueId);

        mockMvc.perform(put(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/sports/{sportCode}",
                        organizationId,
                        venueId,
                        resourceId,
                        "padel")
                        .with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "allowedDurationsMinutes": [60, 90],
                                  "startIntervalMinutes": 30,
                                  "postBookingBufferMinutes": 15
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.organizationId").value(
                        organizationId.toString()))
                .andExpect(jsonPath("$.resourceId").value(resourceId.toString()))
                .andExpect(jsonPath("$.sportCode").value("padel"))
                .andExpect(jsonPath("$.allowedDurationsMinutes[0]").value(60))
                .andExpect(jsonPath("$.allowedDurationsMinutes[1]").value(90))
                .andExpect(jsonPath("$.startIntervalMinutes").value(30))
                .andExpect(jsonPath("$.postBookingBufferMinutes").value(15))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    @DisplayName("GIVEN an incompletely configured resource WHEN an organization ADMIN activates it THEN a documented 422 identifies missing booking facts")
    void rejectsActivationOfIncompleteResource() throws Exception {
        var organizationId = provisionOrganization();
        var venueId = createVenue(organizationId);
        var resourceId = createBookableResource(organizationId, venueId);

        mockMvc.perform(post(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/activate",
                        organizationId,
                        venueId,
                        resourceId)
                        .with(adminJwt())
                        .header("Idempotency-Key", UUID.randomUUID()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(
                        "RESOURCE_CONFIGURATION_INCOMPLETE"))
                .andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[0].pointer").value("/bookingPolicy"))
                .andExpect(jsonPath("$.errors[1].pointer").value("/scheduleTemplate"))
                .andExpect(jsonPath("$.errors[2].pointer").value("/sportConfigurations"));
    }

    @Test
    @DisplayName("GIVEN complete policy schedule and Sport configuration WHEN an organization ADMIN activates a resource THEN it becomes availability-eligible and activation is audited")
    void activatesCompletelyConfiguredResource() throws Exception {
        var organizationId = provisionOrganization();
        var venueId = createVenue(organizationId);
        var resourceId = createBookableResource(organizationId, venueId);
        assertThat(eligibilityService.findEligibleResources(venueId, "padel"))
                .isEmpty();
        configureCompleteResource(
                organizationId,
                venueId,
                resourceId);

        mockMvc.perform(post(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/activate",
                        organizationId,
                        venueId,
                        resourceId)
                        .with(adminJwt())
                        .header("Idempotency-Key", UUID.randomUUID())
                        .header("X-Correlation-ID", "correlation-activate-resource"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(resourceId.toString()))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.eligibleForAvailability").value(true));

        var auditEntry = auditService.findLatest(
                        organizationId,
                        "BOOKABLE_RESOURCE",
                        resourceId)
                .orElseThrow();
        assertThat(auditEntry.action()).isEqualTo("BOOKABLE_RESOURCE_ACTIVATED");
        assertThat(auditEntry.correlationId())
                .isEqualTo("correlation-activate-resource");
        assertThat(eligibilityService.findEligibleResources(venueId, "padel"))
                .singleElement()
                .satisfies(resource -> {
                    assertThat(resource.resourceId()).isEqualTo(resourceId);
                    assertThat(resource.sportCode()).isEqualTo("padel");
                });
    }

    @Test
    @DisplayName("GIVEN an inactive venue with an active configured resource WHEN availability eligibility is queried THEN the resource remains undiscoverable")
    void hidesActiveResourceAtInactiveVenueFromAvailability() throws Exception {
        var organizationId = provisionOrganization();
        var venueId = createVenue(organizationId, false);
        var resourceId = createBookableResource(organizationId, venueId);
        configureCompleteResource(organizationId, venueId, resourceId);

        mockMvc.perform(post(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/activate",
                        organizationId,
                        venueId,
                        resourceId)
                        .with(adminJwt())
                        .header("Idempotency-Key", UUID.randomUUID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.eligibleForAvailability").value(false));

        assertThat(eligibilityService.findEligibleResources(venueId, "padel"))
                .isEmpty();
    }

    @Test
    @DisplayName("GIVEN another organization's schedule template WHEN an ADMIN assigns it to a resource THEN tenant isolation hides the template behind 404")
    void rejectsCrossOrganizationScheduleAssignment() throws Exception {
        var organizationId = provisionOrganization();
        var venueId = createVenue(organizationId);
        var resourceId = createBookableResource(organizationId, venueId);
        var otherOrganizationId = provisionOrganization(OTHER_ADMIN_SUBJECT);
        var otherTemplateId = createScheduleTemplate(
                otherOrganizationId,
                OTHER_ADMIN_SUBJECT);

        mockMvc.perform(put(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/schedule",
                        organizationId,
                        venueId,
                        resourceId)
                        .with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scheduleTemplateId":"%s"}
                                """.formatted(otherTemplateId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("GIVEN invalid duration interval and buffer values WHEN enabling a Sport THEN all semantic field problems are returned")
    void rejectsInvalidResourceSportConfiguration() throws Exception {
        var organizationId = provisionOrganization();
        var venueId = createVenue(organizationId);
        var resourceId = createBookableResource(organizationId, venueId);

        mockMvc.perform(put(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/sports/{sportCode}",
                        organizationId,
                        venueId,
                        resourceId,
                        "padel")
                        .with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "allowedDurationsMinutes": [0],
                                  "startIntervalMinutes": 0,
                                  "postBookingBufferMinutes": -1
                                }
                                """))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[0].pointer").value(
                        "/allowedDurationsMinutes"))
                .andExpect(jsonPath("$.errors[1].pointer").value(
                        "/startIntervalMinutes"))
                .andExpect(jsonPath("$.errors[2].pointer").value(
                        "/postBookingBufferMinutes"));
    }

    @Test
    @DisplayName("GIVEN a complete resource WHEN activation is retried with the same idempotency key THEN the original active resource is returned")
    void returnsOriginalResourceForIdempotentActivationRetry() throws Exception {
        var organizationId = provisionOrganization();
        var venueId = createVenue(organizationId);
        var resourceId = createBookableResource(organizationId, venueId);
        configureCompleteResource(organizationId, venueId, resourceId);
        var idempotencyKey = UUID.randomUUID();

        mockMvc.perform(post(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/activate",
                        organizationId,
                        venueId,
                        resourceId)
                        .with(adminJwt())
                        .header("Idempotency-Key", idempotencyKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(resourceId.toString()))
                .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(post(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/activate",
                        organizationId,
                        venueId,
                        resourceId)
                        .with(adminJwt())
                        .header("Idempotency-Key", idempotencyKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(resourceId.toString()))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    @DisplayName("GIVEN an activated resource WHEN its creation is retried THEN the original inactive result is replayed and the resource stays active")
    void replaysCreationAfterActivation() throws Exception {
        var organizationId = provisionOrganization();
        var venueId = createVenue(organizationId);
        var creationKey = UUID.randomUUID();
        var resourceId = createBookableResource(organizationId, venueId, creationKey);
        configureAndActivate(organizationId, venueId, resourceId);

        assertThat(createBookableResource(organizationId, venueId, creationKey))
                .isEqualTo(resourceId);
        assertThat(eligibilityService.findEligibleResources(venueId, "padel"))
                .extracting(AvailabilityEligibilityService.EligibleResource::resourceId)
                .containsExactly(resourceId);
    }

    @Test
    @DisplayName("GIVEN an active resource WHEN catalog is queried with a different organization and the same venue THEN no resources are returned")
    void scopesActiveResourcesToVenueOwner() throws Exception {
        var owner = provisionOrganization();
        var other = provisionOrganization(OTHER_ADMIN_SUBJECT);
        var venueId = createVenue(owner);
        var resourceId = createBookableResource(owner, venueId);
        configureAndActivate(owner, venueId, resourceId);

        assertThat(resourceService.findActiveByVenue(owner, venueId))
                .extracting(BookableResourceService.ResourceResult::id)
                .containsExactly(resourceId);
        assertThat(resourceService.findActiveByVenue(other, venueId)).isEmpty();
    }

    @Test
    @DisplayName("GIVEN an organization schedule template WHEN an admin assigns it as a sport restriction THEN the configuration returns its ID")
    void assignsSportRestrictionTemplate() throws Exception {
        var organizationId = provisionOrganization();
        var venueId = createVenue(organizationId);
        var resourceId = createBookableResource(organizationId, venueId);
        var templateId = createScheduleTemplate(organizationId);

        mockMvc.perform(configurePadel(organizationId, venueId, resourceId, """
                {
                  "allowedDurationsMinutes": [90, 60],
                  "startIntervalMinutes": 30,
                  "postBookingBufferMinutes": 15,
                  "scheduleTemplateId": "%s"
                }
                """.formatted(templateId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduleTemplateId").value(templateId.toString()));
    }

    private MockHttpServletRequestBuilder configurePadel(
            UUID organizationId, UUID venueId, UUID resourceId, String requestBody) {
        return put(
                "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/sports/{sportCode}",
                organizationId, venueId, resourceId, "padel")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody);
    }

    @Test
    @DisplayName("GIVEN another organization's schedule template WHEN an admin assigns it as a sport restriction THEN the template is hidden behind 404")
    void rejectsCrossOrganizationSportRestriction() throws Exception {
        var organizationId = provisionOrganization();
        var venueId = createVenue(organizationId);
        var resourceId = createBookableResource(organizationId, venueId);
        var otherOrganizationId = provisionOrganization(OTHER_ADMIN_SUBJECT);
        var templateId = createScheduleTemplate(otherOrganizationId, OTHER_ADMIN_SUBJECT);

        mockMvc.perform(configurePadel(organizationId, venueId, resourceId, """
                {
                  "allowedDurationsMinutes": [60],
                  "startIntervalMinutes": 30,
                  "postBookingBufferMinutes": 0,
                  "scheduleTemplateId": "%s"
                }
                """.formatted(templateId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }


    @Test
    @DisplayName("GIVEN a sport restriction WHEN an admin replaces the configuration without a template THEN the active configuration has no restriction")
    void clearsSportRestrictionTemplate() throws Exception {
        var organizationId = provisionOrganization();
        var venueId = createVenue(organizationId);
        var resourceId = createBookableResource(organizationId, venueId);
        var templateId = createScheduleTemplate(organizationId);

        mockMvc.perform(configurePadel(organizationId, venueId, resourceId, """
                {
                  "allowedDurationsMinutes": [90, 75],
                  "startIntervalMinutes": 45,
                  "postBookingBufferMinutes": 20,
                  "scheduleTemplateId": "%s"
                }
                """.formatted(templateId)))
                .andExpect(status().isOk());

        var sport = sportService.getActiveByCode("padel");
        assertThat(configurationService.findActive(organizationId, resourceId, sport).orElseThrow().scheduleTemplateId())
                .isEqualTo(templateId);

        enablePadel(organizationId, venueId, resourceId);

        var configuration = configurationService.findActive(organizationId, resourceId, sport).orElseThrow();
        assertThat(configuration.scheduleTemplateId()).isNull();
        assertThat(configuration.allowedDurationsMinutes()).containsExactly(60, 90);

        var evidence = auditService.findLatest(organizationId, "RESOURCE_SPORT_CONFIGURATION", configuration.id())
                .orElseThrow();
        assertThat(evidence.safeData())
                .contains("before={sportCode=padel,allowedDurationsMinutes=[75, 90],startIntervalMinutes=45,"
                        + "postBookingBufferMinutes=20,scheduleTemplateId=" + templateId + ",active=true}")
                .contains("after={sportCode=padel,allowedDurationsMinutes=[60, 90],startIntervalMinutes=30,"
                        + "postBookingBufferMinutes=15,scheduleTemplateId=null,active=true}");
    }

    @Test
    @DisplayName("GIVEN a resource with an assigned template WHEN an admin replaces it THEN audit preserves both template identifiers")
    void recordsPreviousAndCurrentResourceSchedule() throws Exception {
        var organizationId = provisionOrganization();
        var venueId = createVenue(organizationId);
        var resourceId = createBookableResource(organizationId, venueId);
        var originalTemplate = createScheduleTemplate(organizationId);
        var replacementTemplate = createScheduleTemplate(organizationId);

        assignScheduleTemplate(organizationId, venueId, resourceId, originalTemplate);
        assignScheduleTemplate(organizationId, venueId, resourceId, replacementTemplate);

        var auditEntry = auditService.findLatest(organizationId, "BOOKABLE_RESOURCE", resourceId).orElseThrow();
        assertThat(auditEntry.action()).isEqualTo("RESOURCE_SCHEDULE_ASSIGNED");
        assertThat(auditEntry.safeData()).isEqualTo(
                "before={scheduleTemplateId=" + originalTemplate + "};after={scheduleTemplateId=" + replacementTemplate + "}");
    }

    private void configureAndActivate(UUID organizationId, UUID venueId, UUID resourceId)
            throws Exception {
        configureCompleteResource(organizationId, venueId, resourceId);
        mockMvc.perform(post(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/activate",
                        organizationId, venueId, resourceId)
                        .with(adminJwt())
                        .header("Idempotency-Key", UUID.randomUUID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    private UUID provisionOrganization() {
        return provisionOrganization(ADMIN_SUBJECT);
    }

    private UUID provisionOrganization(String subject) {
        var userId = identityService.resolve(
                new IdentityService.ResolveOidcIdentityCommand(
                        ISSUER,
                        subject)).userId();
        return organizationService.provision(
                new OrganizationService.ProvisionOrganizationCommand(
                        "Athens Sports Club",
                        userId)).organizationId();
    }

    private UUID createBookableResource(UUID organizationId, UUID venueId)
            throws Exception {
        return createBookableResource(organizationId, venueId, UUID.randomUUID());
    }

    private UUID createBookableResource(UUID organizationId, UUID venueId, UUID creationKey)
            throws Exception {
        var response = mockMvc.perform(post(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources",
                        organizationId,
                        venueId)
                        .with(adminJwt())
                        .header("Idempotency-Key", creationKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Panoramic Court 1",
                                  "description": "Covered padel court"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.eligibleForAvailability").value(false))
                .andReturn();
        return UUID.fromString(JsonPath.read(
                response.getResponse().getContentAsString(),
                "$.id").toString());
    }

    private UUID createScheduleTemplate(UUID organizationId) throws Exception {
        return createScheduleTemplate(organizationId, ADMIN_SUBJECT);
    }

    private UUID createScheduleTemplate(
            UUID organizationId,
            String subject) throws Exception {
        var response = mockMvc.perform(post(
                        "/api/v1/organizations/{organizationId}/schedule-templates",
                        organizationId)
                        .with(adminJwt(subject))
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Standard Week %s",
                                  "windows": [
                                    {
                                      "dayOfWeek": "MONDAY",
                                      "startTime": "08:00",
                                      "endTime": "22:00",
                                      "endDayOffset": 0
                                    }
                                  ]
                                }
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(JsonPath.read(
                response.getResponse().getContentAsString(),
                "$.id").toString());
    }

    private void configureCompleteResource(
            UUID organizationId,
            UUID venueId,
            UUID resourceId) throws Exception {
        configureBookingPolicy(organizationId);
        var templateId = createScheduleTemplate(organizationId);
        assignScheduleTemplate(
                organizationId,
                venueId,
                resourceId,
                templateId);
        enablePadel(organizationId, venueId, resourceId);
    }

    private void configureBookingPolicy(UUID organizationId) throws Exception {
        mockMvc.perform(put(
                        "/api/v1/organizations/{organizationId}/booking-policy",
                        organizationId)
                        .with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "holdTtlMinutes": 10,
                                  "minimumNoticeMinutes": 60,
                                  "maximumAdvanceDays": 30,
                                  "confirmationMode": "AUTO_CONFIRM",
                                  "cancellationCutoffMinutes": 120,
                                  "approvalTimeoutMinutes": 30
                                }
                                """))
                .andExpect(status().isOk());
    }

    private void assignScheduleTemplate(
            UUID organizationId,
            UUID venueId,
            UUID resourceId,
            UUID templateId) throws Exception {
        mockMvc.perform(put(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/schedule",
                        organizationId,
                        venueId,
                        resourceId)
                        .with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scheduleTemplateId":"%s"}
                                """.formatted(templateId)))
                .andExpect(status().isOk());
    }

    private void enablePadel(
            UUID organizationId,
            UUID venueId,
            UUID resourceId) throws Exception {
        mockMvc.perform(put(
                        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/sports/{sportCode}",
                        organizationId,
                        venueId,
                        resourceId,
                        "padel")
                        .with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "allowedDurationsMinutes": [60, 90],
                                  "startIntervalMinutes": 30,
                                  "postBookingBufferMinutes": 15
                                }
                                """))
                .andExpect(status().isOk());
    }

    private RequestPostProcessor adminJwt() {
        return adminJwt(ADMIN_SUBJECT);
    }

    private RequestPostProcessor adminJwt(String subject) {
        return jwt().jwt(token -> token
                .issuer(ISSUER)
                .subject(subject));
    }

    private UUID createVenue(UUID organizationId) {
        return createVenue(organizationId, true);
    }

    private UUID createVenue(UUID organizationId, boolean active) {
        return venueService.create(new VenueService.CreateVenueCommand(
                organizationId,
                "Athens Central",
                new VenueService.AddressCommand(
                        "1 Ermou Street",
                        null,
                        "Athens",
                        "Attica",
                        "10563",
                        "GR"),
                new BigDecimal("37.9838"),
                new BigDecimal("23.7275"),
                "Europe/Athens",
                active)).id();
    }
}
