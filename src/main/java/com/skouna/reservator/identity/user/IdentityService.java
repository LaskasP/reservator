package com.skouna.reservator.identity.user;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.Optional;

@Service
public class IdentityService {

    private final UserAccountRepository userAccountRepository;
    private final OidcIdentityRepository oidcIdentityRepository;

    IdentityService(
            UserAccountRepository userAccountRepository,
            OidcIdentityRepository oidcIdentityRepository) {
        this.userAccountRepository = userAccountRepository;
        this.oidcIdentityRepository = oidcIdentityRepository;
    }

    @Transactional
    public IdentityResult resolve(ResolveOidcIdentityCommand command) {
        return find(command).orElseGet(() -> createIdentity(command));
    }

    @Transactional(readOnly = true)
    public Optional<IdentityResult> find(ResolveOidcIdentityCommand command) {
        return oidcIdentityRepository.findByIssuerAndSubject(command.issuer(), command.subject())
                .map(identity -> new IdentityResult(identity.getUserAccountId()));
    }

    @Transactional(readOnly = true)
    public boolean exists(UUID userId) {
        return userAccountRepository.existsById(userId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockIfExists(UUID userId) {
        return userAccountRepository.findForUpdateById(userId).isPresent();
    }

    private IdentityResult createIdentity(ResolveOidcIdentityCommand command) {
        var account = userAccountRepository.save(new UserAccountEntity());
        var identity = oidcIdentityRepository.save(
                new OidcIdentityEntity(command.issuer(), command.subject(), account.getId()));
        return new IdentityResult(identity.getUserAccountId());
    }

    public record ResolveOidcIdentityCommand(String issuer, String subject) {
    }

    public record IdentityResult(UUID userId) {
    }
}
