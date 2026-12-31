package com.skouna.reservator.config.security;

import com.skouna.reservator.identity.user.IdentityService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class AuthenticatedActorResolver {

    private final IdentityService identityService;

    AuthenticatedActorResolver(IdentityService identityService) {
        this.identityService = identityService;
    }

    public UUID resolveUserId(JwtAuthenticationToken authentication) {
        var command = new IdentityService.ResolveOidcIdentityCommand(
                authentication.getToken().getIssuer().toString(),
                authentication.getToken().getSubject());
        try {
            return identityService.resolve(command).userId();
        } catch (DataIntegrityViolationException failure) {
            // A simultaneous first login may have committed the same mapping. Read after rollback.
            return identityService.find(command).orElseThrow(() -> failure).userId();
        }
    }
}
