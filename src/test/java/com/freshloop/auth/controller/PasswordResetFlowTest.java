package com.freshloop.auth.controller;

import com.freshloop.auth.configuration.SecurityConfiguration;
import com.freshloop.auth.entity.AppUser;
import com.freshloop.auth.entity.PasswordReset;
import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.auth.repository.PasswordResetRepository;
import com.freshloop.auth.service.*;
import com.freshloop.settings.repository.StoreRepository;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({AuthenticationController.class, PasswordResetController.class})
@Import({SecurityConfiguration.class, PasswordResetFlowTest.Fixtures.class})
class PasswordResetFlowTest {
    @Autowired MockMvc http;
    @Autowired ObjectMapper mapper;
    @Autowired AppUser user;
    record Csrf(MockHttpSession session, String token) {}
    Csrf csrf() throws Exception {
        var response = http.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk()).andReturn();
        return new Csrf((MockHttpSession) response.getRequest().getSession(),
                mapper.readTree(response.getResponse().getContentAsString()).get("token").asText());
    }

    @Test void resetRevokesAnExistingHttpSessionAndOnlyNewPasswordLogsIn() throws Exception {
        var oldSession = csrf();
        http.perform(post("/api/v1/auth/login").session(oldSession.session()).header("X-CSRF-TOKEN", oldSession.token())
                        .param("username", "owner").param("password", "old-password-123"))
                .andExpect(status().isOk());
        http.perform(get("/api/v1/auth/me").session(oldSession.session())).andExpect(status().isOk());
        var recovery = csrf();
        http.perform(post("/api/v1/auth/reset-password").session(recovery.session()).header("X-CSRF-TOKEN", recovery.token())
                        .contentType("application/json").content("""
                        {"email":"owner@example.com","code":"012345","password":"new-password-123","confirmation":"new-password-123"}
                        """))
                .andExpect(status().isOk());
        assertThat(user.getSessionVersion()).isEqualTo(1);
        http.perform(get("/api/v1/auth/me").session(oldSession.session())).andExpect(status().isUnauthorized());
        assertThat(oldSession.session().isInvalid()).isTrue();
        var fresh = csrf();
        http.perform(post("/api/v1/auth/login").session(fresh.session()).header("X-CSRF-TOKEN", fresh.token())
                        .param("username", "owner").param("password", "old-password-123"))
                .andExpect(status().isUnauthorized());
        http.perform(post("/api/v1/auth/login").session(fresh.session()).header("X-CSRF-TOKEN", fresh.token())
                        .param("username", "owner").param("password", "new-password-123"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.username").value("owner"));
        http.perform(get("/api/v1/auth/me").session(fresh.session())).andExpect(status().isOk());
    }

    @TestConfiguration static class Fixtures {
        @Bean Clock clock() { return Clock.systemUTC(); }
        @Bean AppUser user(PasswordEncoder encoder) {
            var user = new AppUser();
            user.setId(UUID.randomUUID());
            user.setStoreId(UUID.randomUUID());
            user.setUsername("owner");
            user.setEmail("owner@example.com");
            user.setPasswordHash(encoder.encode("old-password-123"));
            user.setRole("ADMIN");
            user.setActive(true);
            return user;
        }
        @Bean AppUserRepository users(AppUser user) {
            var users = mock(AppUserRepository.class);
            when(users.findById(user.getId())).thenReturn(Optional.of(user));
            when(users.findByUsername("owner")).thenReturn(Optional.of(user));
            when(users.findLockedByEmail(user.getEmail())).thenReturn(Optional.of(user));
            return users;
        }
        @Bean AppUserDetailsService details(AppUserRepository users) { return new AppUserDetailsService(users); }
        @Bean LoginAttemptService attempts(Clock clock) { return new LoginAttemptService(clock); }
        @Bean SignUpService signup() { return mock(SignUpService.class); }
        @Bean EmailVerificationService verification() { return mock(EmailVerificationService.class); }
        @Bean PasswordResetService reset(AppUserRepository users, AppUser user, PasswordEncoder encoder, Clock clock) {
            var resets = mock(PasswordResetRepository.class);
            var reset = new PasswordReset();
            reset.setUserId(user.getId());
            reset.setCodeHash(encoder.encode("012345"));
            reset.setExpiresAt(clock.instant().plusSeconds(600));
            when(resets.findByUserId(user.getId())).thenReturn(Optional.of(reset));
            return new PasswordResetService(users, resets, mock(JavaMailSender.class), encoder, clock, "sender@example.com");
        }
        @Bean StoreRepository stores(AppUser user) {
            var stores = mock(StoreRepository.class);
            var store = mock(StoreRepository.StoreReference.class);
            when(store.getId()).thenReturn(user.getStoreId());
            when(store.getName()).thenReturn("Corner Foods");
            when(stores.findStoreReferenceById(user.getStoreId())).thenReturn(Optional.of(store));
            return stores;
        }
    }
}
