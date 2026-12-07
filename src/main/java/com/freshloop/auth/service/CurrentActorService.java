package com.freshloop.auth.service;

import com.freshloop.shared.audit.entity.DevelopmentActor;
import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.shared.audit.repository.DevelopmentActorRepository;
import com.freshloop.shared.error.ApiException;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CurrentActorService {
    private final DevelopmentActorRepository developmentActorRepository;
    private final AppUserRepository appUserRepository;

    public String actorLabel(UUID actorId) {
        return appUserRepository.findById(actorId)
                .map(user -> user.getUsername().startsWith("local-development-")
                        ? "Local development" : user.getUsername())
                .orElse("Unknown actor");
    }

    public Optional<AuthenticatedUser> authenticatedUser() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user
                ? Optional.of(user) : Optional.empty();
    }

    public DevelopmentActor lockActor(UUID storeId) {
        var authenticated = authenticatedUser();
        var actor = authenticated.isPresent()
                ? developmentActorRepository.findByStoreIdAndId(storeId, authenticated.get().id())
                : developmentActorRepository.findByStoreIdAndUsername(storeId, "local-development-" + storeId);
        return actor.orElseThrow(() -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                "ACTOR_UNAVAILABLE", "The current actor is unavailable."));
    }
}
