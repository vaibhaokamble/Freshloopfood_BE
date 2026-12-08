package com.freshloop.inventory.controller;

import com.freshloop.auth.configuration.SecurityConfiguration;
import com.freshloop.auth.controller.AuthenticationController;
import com.freshloop.auth.entity.AppUser;
import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.auth.service.*;
import com.freshloop.inventory.response.SupplierReturnResponse;
import com.freshloop.inventory.service.SupplierReturnService;
import com.freshloop.settings.repository.StoreRepository;
import com.freshloop.shared.configuration.ApiJsonConfiguration;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({SupplierReturnController.class, AuthenticationController.class})
@Import({SecurityConfiguration.class, ApiJsonConfiguration.class, SupplierReturnControllerSecurityTest.Fixtures.class})
class SupplierReturnControllerSecurityTest {
    static final UUID STORE = UUID.randomUUID(), BATCH = UUID.randomUUID();
    static final String PATH = "/api/v1/batches/" + BATCH + "/supplier-returns";
    static final String BODY = "{\"quantity\":20,\"reason\":\"Damaged cartons\",\"version\":0}";
    @Autowired MockMvc http;
    @Autowired ObjectMapper mapper;
    record Session(MockHttpSession value, String csrf) {}
    Session session(String role) throws Exception {
        var response = http.perform(get("/api/v1/auth/csrf")).andReturn();
        var session = new Session((MockHttpSession) response.getRequest().getSession(),
                mapper.readTree(response.getResponse().getContentAsString()).get("token").asText());
        if (role != null) http.perform(post("/api/v1/auth/login").session(session.value()).header("X-CSRF-TOKEN", session.csrf())
                .param("username", role).param("password", "correct-password")).andExpect(status().isOk());
        return session;
    }

    @Test void anonymousAndClerkCannotReturnOrReadHistory() throws Exception {
        for (String role : new String[]{null, "CLERK"}) {
            var session = session(role);
            http.perform(get(PATH).session(session.value())).andExpect(status().is(role == null ? 401 : 403));
            http.perform(post(PATH).session(session.value()).header("X-CSRF-TOKEN", session.csrf())
                    .header("Idempotency-Key", "return-1").contentType("application/json").content(BODY))
                    .andExpect(status().is(role == null ? 401 : 403));
        }
    }

    @Test void adminsAndManagersCanReturnButCsrfIsRequired() throws Exception {
        for (String role : new String[]{"ADMIN", "MANAGER"}) {
            var session = session(role);
            http.perform(post(PATH).session(session.value()).header("Idempotency-Key", "return-1")
                    .contentType("application/json").content(BODY)).andExpect(status().isForbidden());
            http.perform(post(PATH).session(session.value()).header("X-CSRF-TOKEN", session.csrf())
                    .header("Idempotency-Key", "return-1").contentType("application/json").content(BODY))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.data.quantity").value(20));
            http.perform(get(PATH).session(session.value())).andExpect(status().isOk());
        }
    }

    @Test void malformedReturnsAreRejectedAtTheApiBoundary() throws Exception {
        var session = session("MANAGER");
        for (String invalid : new String[]{BODY.replace(":20", ":0"), BODY.replace(":20", ":1000001"),
                BODY.replace(":20", ":1.5"), BODY.replace(":20", ":\"20\""), BODY.replace("Damaged cartons", " "),
                BODY.replace(",\"version\":0", ""), BODY.replace(":20", ":null")}) {
            http.perform(post(PATH).session(session.value()).header("X-CSRF-TOKEN", session.csrf())
                    .header("Idempotency-Key", "return-1").contentType("application/json").content(invalid))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    @TestConfiguration static class Fixtures {
        @Bean UserDetailsService details(PasswordEncoder encoder) {
            return username -> new AuthenticatedUser(UUID.randomUUID(), STORE, username,
                    encoder.encode("correct-password"), username, true);
        }
        @Bean AppUserRepository users() {
            var users = mock(AppUserRepository.class); var user = new AppUser(); user.setActive(true);
            when(users.findById(any())).thenReturn(Optional.of(user)); return users;
        }
        @Bean StoreRepository stores() {
            var stores = mock(StoreRepository.class); var store = mock(StoreRepository.StoreReference.class);
            when(store.getId()).thenReturn(STORE); when(store.getName()).thenReturn("Corner Foods");
            when(stores.findStoreReferenceById(STORE)).thenReturn(Optional.of(store)); return stores;
        }
        @Bean LoginAttemptService attempts() { return new LoginAttemptService(Clock.systemUTC()); }
        @Bean SignUpService signup() { return mock(SignUpService.class); }
        @Bean EmailVerificationService verification() { return mock(EmailVerificationService.class); }
        @Bean SupplierReturnService returns() {
            var service = mock(SupplierReturnService.class);
            var response = new SupplierReturnResponse(UUID.randomUUID(), BATCH, UUID.randomUUID(), UUID.randomUUID(), null,
                    20, -20, "22.10", "442.00", "Damaged cartons", "manager", Instant.now(), 1);
            when(service.returnStock(any(), any(), any())).thenReturn(new SupplierReturnService.Result(response, false));
            when(service.history(any(), anyInt(), anyInt())).thenReturn(new SupplierReturnService.ReturnPage(List.of(), 0, 20, 0, 0));
            return service;
        }
    }
}
