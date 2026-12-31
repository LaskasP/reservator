package com.skouna.reservator.identity.user;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class IdentityServiceTest {

    @Autowired
    IdentityService identityService;

    @Test
    @DisplayName("GIVEN a valid OIDC identity WHEN it is resolved repeatedly THEN the same opaque user ID is returned")
    void resolvesStableInternalUserId() {
        var command = new IdentityService.ResolveOidcIdentityCommand(
                "https://identity.example.com",
                "00u-user-123");

        var firstResolution = identityService.resolve(command);
        var secondResolution = identityService.resolve(command);

        assertThat(secondResolution.userId()).isEqualTo(firstResolution.userId());
    }
}
