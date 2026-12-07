package com.freshloop.auth.configuration;

import com.freshloop.auth.entity.AppUser;
import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.auth.service.AuthenticatedUser;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SessionVersionFilterTest {
    @Test void outdatedSessionIsInvalidatedWhileFreshLoginRemainsAuthenticated() throws Exception {
        var users = mock(AppUserRepository.class);
        var user = new AppUser();
        user.setId(UUID.randomUUID());
        user.setActive(true);
        user.setSessionVersion(1);
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        var filter = new SessionVersionFilter(users);
        try {
            for (long version : new long[]{0, 1}) {
                var principal = new AuthenticatedUser(user.getId(), UUID.randomUUID(), "owner", "hash", "ADMIN", true, version);
                SecurityContextHolder.getContext().setAuthentication(
                        UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
                var request = new MockHttpServletRequest();
                var session = new MockHttpSession();
                request.setSession(session);
                filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
                    assertThat(SecurityContextHolder.getContext().getAuthentication() != null).isEqualTo(version == 1);
                });
                assertThat(session.isInvalid()).isEqualTo(version == 0);
            }
        } finally { SecurityContextHolder.clearContext(); }
    }
}
