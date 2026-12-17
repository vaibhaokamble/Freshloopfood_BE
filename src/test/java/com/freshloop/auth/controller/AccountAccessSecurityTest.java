package com.freshloop.auth.controller;

import com.freshloop.auth.configuration.SecurityConfiguration;
import com.freshloop.auth.entity.AppUser;
import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.auth.service.*;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.purchasing.repository.PurchaseOrderRepository;
import com.freshloop.supplier.repository.SupplierRepository;
import com.freshloop.settings.repository.StoreRepository;
import com.freshloop.shared.configuration.ApiJsonConfiguration;
import java.time.Clock;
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

@WebMvcTest({AuthenticationController.class, AccountAccessController.class, AccountPortalController.class})
@Import({SecurityConfiguration.class, ApiJsonConfiguration.class, AccountAccessSecurityTest.Fixtures.class})
class AccountAccessSecurityTest {
    static final UUID STORE = UUID.randomUUID();
    @Autowired MockMvc http;
    @Autowired ObjectMapper mapper;
    record Session(MockHttpSession value, String csrf) {}
    Session session(String role) throws Exception {
        var result = http.perform(get("/api/v1/auth/csrf")).andReturn();
        var session = new Session((MockHttpSession) result.getRequest().getSession(),
                mapper.readTree(result.getResponse().getContentAsString()).get("token").asText());
        if (role != null) http.perform(post("/api/v1/auth/login").session(session.value())
                .header("X-CSRF-TOKEN", session.csrf()).param("username", role).param("password", "correct-password"))
                .andExpect(status().isOk());
        return session;
    }
    @Test void onlyOwnersCanManageStoreAccounts() throws Exception {
        for (String role : new String[]{null, "MANAGER", "CLERK", "SUPPLIER", "CUSTOMER"}) {
            var session = session(role);
            http.perform(get("/api/v1/team/members").session(session.value())).andExpect(status().is(role == null ? 401 : 403));
            http.perform(post("/api/v1/team/invitations").session(session.value()).header("X-CSRF-TOKEN", session.csrf())
                    .contentType("application/json").content("{\"email\":\"staff@example.test\",\"role\":\"MANAGER\"}"))
                    .andExpect(status().is(role == null ? 401 : 403));
        }
        var owner = session("ADMIN");
        http.perform(get("/api/v1/team/members").session(owner.value())).andExpect(status().isOk());
        http.perform(post("/api/v1/team/invitations").session(owner.value())
                .contentType("application/json").content("{\"email\":\"staff@example.test\",\"role\":\"MANAGER\"}"))
                .andExpect(status().isForbidden());
    }
    @Test void externalAccountsCannotReadOrMutateInternalOperations() throws Exception {
        for (String role : new String[]{"CUSTOMER", "SUPPLIER"}) {
            var session = session(role);
            for (String path : new String[]{"products", "suppliers", "batches", "sales", "purchase-orders", "dashboard", "risk", "alerts"}) {
                http.perform(get("/api/v1/" + path).session(session.value())).andExpect(status().isForbidden());
            }
            http.perform(post("/api/v1/sales").session(session.value()).header("X-CSRF-TOKEN", session.csrf())
                    .contentType("application/json").content("{}")).andExpect(status().isForbidden());
            String otherPortal = role.equals("CUSTOMER") ? "supplier/orders" : "customer/products";
            http.perform(get("/api/v1/portal/" + otherPortal).session(session.value())).andExpect(status().isForbidden());
        }
    }
    @Test void invitationsRequireCsrfAndValidRegistrationFields() throws Exception {
        var session = session(null);
        http.perform(post("/api/v1/auth/invitations/accept").session(session.value())
                .contentType("application/json").content("{}")).andExpect(status().isForbidden());
        http.perform(post("/api/v1/auth/invitations/accept").session(session.value())
                .header("X-CSRF-TOKEN", session.csrf()).contentType("application/json")
                .content("{\"token\":\"code\",\"account\":{\"username\":\"x\",\"password\":\"short\"}}"))
                .andExpect(status().isBadRequest());
    }
    @Test void selectedLoginTypeCannotChangeOrMismatchSavedRole() throws Exception {
        var session = session(null);
        http.perform(post("/api/v1/auth/login").session(session.value()).header("X-CSRF-TOKEN", session.csrf())
                .param("username", "CUSTOMER").param("password", "correct-password").param("access", "ADMIN"))
                .andExpect(status().isUnauthorized());
        http.perform(get("/api/v1/auth/me").session(session.value())).andExpect(status().isUnauthorized());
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
        @Bean AccountAccessService accounts() { return mock(AccountAccessService.class); }
        @Bean CurrentActorService actors() { return mock(CurrentActorService.class); }
        @Bean ProductRepository products() { return mock(ProductRepository.class); }
        @Bean PurchaseOrderRepository orders() { return mock(PurchaseOrderRepository.class); }
        @Bean SupplierRepository suppliers() { return mock(SupplierRepository.class); }
    }
}
