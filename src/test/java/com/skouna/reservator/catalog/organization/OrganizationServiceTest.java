package com.skouna.reservator.catalog.organization;

import com.skouna.reservator.exception.ResourceNotFoundException;
import com.skouna.reservator.identity.user.IdentityService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class OrganizationServiceTest {

    @Autowired
    OrganizationService organizationService;

    @Autowired
    IdentityService identityService;

    @Test
    @DisplayName("GIVEN an internal user WHEN an organization is provisioned THEN that user is its initial ADMIN")
    void provisionsOrganizationWithInitialAdmin() {
        var initialAdminUserId = identityService.resolve(
                new IdentityService.ResolveOidcIdentityCommand(
                        "https://identity.example.com",
                        "00u-admin-123")).userId();

        var organization = organizationService.provision(
                new OrganizationService.ProvisionOrganizationCommand(
                        "Athens Sports Club",
                        initialAdminUserId));

        assertThat(organization.organizationId()).isNotNull();
        assertThat(organization.name()).isEqualTo("Athens Sports Club");
        assertThat(organizationService.hasAdminMembership(
                organization.organizationId(),
                initialAdminUserId)).isTrue();
    }

    @Test
    @DisplayName("GIVEN an organization ADMIN WHEN checking staff access THEN the ADMIN role is returned")
    void allowsAdminStaffAccess() {
        var adminId = identityService.resolve(new IdentityService.ResolveOidcIdentityCommand(
                "https://identity.example.com", "staff-access-admin")).userId();
        var organization = organizationService.provision(
                new OrganizationService.ProvisionOrganizationCommand("Athens Sports Club", adminId));

        assertThat(organizationService.requireStaff(organization.organizationId(), adminId))
                .isEqualTo(OrganizationRole.ADMIN);
    }

    @Test
    @DisplayName("GIVEN an ADMIN at another organization WHEN checking admin access THEN the requested organization is not found")
    void refusesAdminAccessOutsideOrganization() {
        var adminId = identityService.resolve(new IdentityService.ResolveOidcIdentityCommand(
                "https://identity.example.com", "admin-access-other-admin")).userId();
        organizationService.provision(
                new OrganizationService.ProvisionOrganizationCommand("Athens Sports Club", adminId));

        assertThatThrownBy(() -> organizationService.requireAdmin(UUID.randomUUID(), adminId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("GIVEN an unknown user ID WHEN requiring a registered user THEN the user is not found")
    void refusesUnknownUser() {
        assertThatThrownBy(() -> organizationService.requireRegisteredUser(UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
