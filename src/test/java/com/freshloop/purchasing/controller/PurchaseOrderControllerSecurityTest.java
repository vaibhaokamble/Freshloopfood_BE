package com.freshloop.purchasing.controller;

import com.freshloop.auth.configuration.SecurityConfiguration;
import com.freshloop.auth.controller.AuthenticationController;
import com.freshloop.auth.entity.AppUser;
import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.auth.service.*;
import com.freshloop.purchasing.response.PurchaseOrderResponse;
import com.freshloop.purchasing.service.PurchaseOrderService;
import com.freshloop.purchasing.service.PurchaseOrderHistoryService;
import com.freshloop.purchasing.response.PurchaseOrderHistoryResponse;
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

@WebMvcTest({PurchaseOrderController.class, AuthenticationController.class})
@Import({SecurityConfiguration.class, ApiJsonConfiguration.class, PurchaseOrderControllerSecurityTest.Fixtures.class})
class PurchaseOrderControllerSecurityTest {
    static final UUID STORE = UUID.randomUUID(), ORDER = UUID.randomUUID();
    static final String PATH = "/api/v1/purchase-orders";
    static final String BODY = "{\"reference\":\"PO-50\",\"productId\":\"" + UUID.randomUUID() + "\",\"supplierId\":\"" + UUID.randomUUID() + "\",\"quantity\":50}";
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

    @Test void anonymousAndClerkCannotCreateListOrReadOrders() throws Exception {
        for (String role : new String[]{null, "CLERK"}) {
            var session = session(role);
            for (String path : new String[]{PATH, PATH + "/" + ORDER, PATH + "/" + ORDER + "/deliveries"})
                http.perform(get(path).session(session.value())).andExpect(status().is(role == null ? 401 : 403));
            http.perform(post(PATH).session(session.value()).header("X-CSRF-TOKEN", session.csrf())
                    .header("Idempotency-Key", "order-1").contentType("application/json").content(BODY))
                    .andExpect(status().is(role == null ? 401 : 403));
        }
    }

    @Test void adminsAndManagersCanOrderButCsrfIsRequired() throws Exception {
        for (String role : new String[]{"ADMIN", "MANAGER"}) {
            var session = session(role);
            http.perform(post(PATH).session(session.value()).header("Idempotency-Key", "order-1")
                    .contentType("application/json").content(BODY)).andExpect(status().isForbidden());
            http.perform(post(PATH).session(session.value()).header("X-CSRF-TOKEN", session.csrf())
                    .header("Idempotency-Key", "order-1").contentType("application/json").content(BODY))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.data.remainingQuantity").value(50));
            http.perform(get(PATH).session(session.value())).andExpect(status().isOk());
            http.perform(get(PATH + "/" + ORDER).session(session.value())).andExpect(status().isOk());
            http.perform(get(PATH + "/" + ORDER + "/deliveries").session(session.value())).andExpect(status().isOk());
        }
    }

    @Test void invalidFieldsAndNumericCoercionAreRejected() throws Exception {
        var session = session("MANAGER");
        for (String invalid : new String[]{BODY.replace(":50", ":0"), BODY.replace(":50", ":1000001"),
                BODY.replace(":50", ":1.5"), BODY.replace(":50", ":\"50\""), BODY.replace("PO-50", " "),
                BODY.replace("PO-50", "x".repeat(81)), BODY.replace(",\"quantity\":50", ""), BODY.replace(":50", ":null")}) {
            http.perform(post(PATH).session(session.value()).header("X-CSRF-TOKEN", session.csrf())
                    .header("Idempotency-Key", "order-1").contentType("application/json").content(invalid))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    @Test void cancellationRequiresManagerOrAdminAndCsrf() throws Exception {
        String path = PATH + "/" + ORDER + "/cancel";
        for (String role : new String[]{null, "CLERK", "ADMIN", "MANAGER"}) {
            var session = session(role);
            String body = "{\"reason\":\"Supplier out of stock\",\"version\":0}";
            http.perform(post(path).session(session.value()).header("X-CSRF-TOKEN", session.csrf())
                    .header("Idempotency-Key", "cancel-1").contentType("application/json").content(body))
                    .andExpect(status().is(role == null ? 401 : role.equals("CLERK") ? 403 : 200));
            if (role != null && !role.equals("CLERK"))
                http.perform(post(path).session(session.value()).header("Idempotency-Key", "cancel-1")
                        .contentType("application/json").content(body)).andExpect(status().isForbidden());
        }
    }

    @Test void cancellationRejectsBlankLongAndMissingReasonsAndInvalidVersions() throws Exception {
        var session = session("MANAGER");
        for (String invalid : new String[]{"{\"reason\":\" \",\"version\":0}", "{\"reason\":null,\"version\":0}",
                "{\"version\":0}", "{\"reason\":\"" + "x".repeat(501) + "\",\"version\":0}",
                "{\"reason\":\"Stop\"}", "{\"reason\":\"Stop\",\"version\":-1}",
                "{\"reason\":\"Stop\",\"version\":1.5}", "{\"reason\":\"Stop\",\"version\":\"0\"}"}) {
            http.perform(post(PATH + "/" + ORDER + "/cancel").session(session.value()).header("X-CSRF-TOKEN", session.csrf())
                    .header("Idempotency-Key", "cancel-1").contentType("application/json").content(invalid))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    @TestConfiguration static class Fixtures {
        @Bean UserDetailsService details(PasswordEncoder encoder) {
            return username -> new AuthenticatedUser(UUID.randomUUID(), STORE, username, encoder.encode("correct-password"), username, true);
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
        @Bean PurchaseOrderService orders() {
            var service = mock(PurchaseOrderService.class);
            var response = new PurchaseOrderResponse(ORDER, "PO-50", UUID.randomUUID(), UUID.randomUUID(),
                    "Milk", "MILK", "packet", "Supplier", 50, 0, 50, "OPEN", Instant.now(), 0L, 0L, null, null, null, null);
            when(service.create(any(), any())).thenReturn(new PurchaseOrderService.Result(response, false));
            when(service.list(anyInt(), anyInt(), anyBoolean())).thenReturn(new PurchaseOrderService.OrderPage(List.of(response), 0, 20, 1, 1));
            when(service.get(any())).thenReturn(response);
            when(service.cancel(any(), any(), any())).thenReturn(new PurchaseOrderService.Result(
                    new PurchaseOrderResponse(ORDER, "PO-50", response.productId(), response.supplierId(),
                            "Milk", "MILK", "packet", "Supplier", 50, 30, 0, "CANCELLED", response.createdAt(),
                            1L, 20L, "Supplier out of stock", UUID.randomUUID(), "MANAGER", Instant.now()), false));
            return service;
        }
        @Bean PurchaseOrderHistoryService history(PurchaseOrderService orders) {
            var history = mock(PurchaseOrderHistoryService.class);
            var response = new PurchaseOrderHistoryResponse(orders.get(ORDER), List.of(), 0, 10, 0, 0);
            when(history.get(any(), anyInt(), anyInt())).thenReturn(response);
            return history;
        }
    }
}
