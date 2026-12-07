package com.freshloop.auth.controller;

import com.freshloop.auth.configuration.SecurityConfiguration;
import com.freshloop.auth.service.AuthenticatedUser;
import com.freshloop.auth.service.LoginAttemptService;
import com.freshloop.auth.service.SignUpService;
import com.freshloop.auth.service.EmailVerificationService;
import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.auth.request.SignUpRequest;
import com.freshloop.settings.repository.StoreRepository;
import java.util.Optional;
import java.util.UUID;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthenticationController.class)
@Import({SecurityConfiguration.class, AuthenticationControllerSecurityTest.Fixtures.class})
class AuthenticationControllerSecurityTest {
    private static final UUID STORE_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
    @Autowired MockMvc http;
    @Autowired ObjectMapper objectMapper;

    @Test
    void sessionRequiresCsrfAndEnforcesClerkPermissions() throws Exception {
        http.perform(get("/api/v1/dashboard")).andExpect(status().isUnauthorized());
        var csrfResult = http.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk()).andReturn();
        var token = objectMapper.readTree(csrfResult.getResponse().getContentAsString()).get("token").asText();
        var session = (MockHttpSession) csrfResult.getRequest().getSession();
        http.perform(post("/api/v1/auth/login").session(session)
                        .param("username", "clerk").param("password", "correct-password"))
                .andExpect(status().isForbidden());
        http.perform(post("/api/v1/auth/login").session(session).header("X-CSRF-TOKEN", token)
                        .param("username", "clerk").param("password", "correct-password"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.role").value("CLERK"));
        http.perform(get("/api/v1/auth/me").session(session)).andExpect(status().isOk());
        http.perform(post("/api/v1/receipts").session(session).header("X-CSRF-TOKEN", token))
                .andExpect(status().isForbidden());
        http.perform(post("/api/v1/auth/logout").session(session).header("X-CSRF-TOKEN", token))
                .andExpect(status().isNoContent());
        http.perform(get("/api/v1/auth/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void signupRequiresCsrfAndStartsOwnerSession() throws Exception {
        var csrfResult = http.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk()).andReturn();
        var token = objectMapper.readTree(csrfResult.getResponse().getContentAsString()).get("token").asText();
        var session = (MockHttpSession) csrfResult.getRequest().getSession();
        var body = """
                {"storeName":"Corner Foods","username":"owner","email":"owner@example.com","password":"a-strong-password"}
                """;
        http.perform(post("/api/v1/auth/signup").session(session).contentType("application/json").content(body))
                .andExpect(status().isForbidden());
        http.perform(post("/api/v1/auth/signup").session(session).header("X-CSRF-TOKEN", token)
                        .contentType("application/json").content(body))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.data").doesNotExist());
        http.perform(get("/api/v1/auth/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void resendIsPublicButRequiresCsrfAndAValidEmail() throws Exception {
        var result = http.perform(get("/api/v1/auth/csrf")).andReturn();
        var session = (MockHttpSession) result.getRequest().getSession();
        var token = objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
        http.perform(post("/api/v1/auth/resend-verification").session(session)
                        .contentType("application/json").content("{\"email\":\"owner@example.com\"}"))
                .andExpect(status().isForbidden());
        http.perform(post("/api/v1/auth/resend-verification").session(session).header("X-CSRF-TOKEN", token)
                        .contentType("application/json").content("{\"email\":\"invalid\"}"))
                .andExpect(status().isBadRequest());
        http.perform(post("/api/v1/auth/resend-verification").session(session).header("X-CSRF-TOKEN", token)
                        .contentType("application/json").content("{\"email\":\"owner@example.com\"}"))
                .andExpect(status().isAccepted());
        http.perform(get("/api/v1/auth/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void verificationEndpointAcceptsEmailAndSixDigitCodeWithoutStartingSession() throws Exception {
        var result = http.perform(get("/api/v1/auth/csrf")).andReturn();
        var session = (MockHttpSession) result.getRequest().getSession();
        var token = objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
        http.perform(post("/api/v1/auth/verify-email").session(session).header("X-CSRF-TOKEN", token)
                        .contentType("application/json").content("{\"email\":\"owner@example.com\",\"code\":\"12345\"}"))
                .andExpect(status().isBadRequest());
        http.perform(post("/api/v1/auth/verify-email").session(session).header("X-CSRF-TOKEN", token)
                        .contentType("application/json").content("{\"email\":\"owner@example.com\",\"code\":\"012345\"}"))
                .andExpect(status().isOk());
        http.perform(get("/api/v1/auth/me").session(session)).andExpect(status().isUnauthorized());
    }

    @TestConfiguration
    static class Fixtures {
        @Bean LoginAttemptService loginAttemptService() { return new LoginAttemptService(Clock.systemUTC()); }
        @Bean StoreRepository storeRepository() {
            var repository = mock(StoreRepository.class);
            var store = mock(StoreRepository.StoreReference.class);
            when(store.getId()).thenReturn(STORE_ID);
            when(store.getName()).thenReturn("Test store");
            when(repository.findStoreReferenceById(STORE_ID)).thenReturn(Optional.of(store));
            return repository;
        }
        @Bean UserDetailsService userDetailsService(PasswordEncoder encoder) {
            return username -> new AuthenticatedUser(UUID.randomUUID(), STORE_ID,
                    "clerk", encoder.encode("correct-password"), "CLERK", true);
        }
        @Bean SignUpService signUpService() {
            var service = mock(SignUpService.class);
                when(service.signUp(new SignUpRequest("Corner Foods", "owner", "owner@example.com", "a-strong-password")))
                    .thenReturn(new AuthenticatedUser(UUID.randomUUID(), STORE_ID,
                            "owner", "unused", "ADMIN", true));
            return service;
        }
        @Bean AppUserRepository appUserRepository() {
            var repository = mock(AppUserRepository.class);
            var user = new com.freshloop.auth.entity.AppUser();
            user.setActive(true);
            when(repository.findById(org.mockito.ArgumentMatchers.any())).thenReturn(Optional.of(user));
            return repository;
        }
        @Bean EmailVerificationService emailVerificationService() { return mock(EmailVerificationService.class); }
    }
}
