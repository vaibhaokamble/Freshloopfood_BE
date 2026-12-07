package com.freshloop.auth.service;

import com.freshloop.FreshLoopApplication;
import com.freshloop.auth.request.SignUpRequest;
import com.freshloop.dashboard.service.DashboardService;
import com.freshloop.shared.error.ApiException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.context.ConfigurableWebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SignUpIntegrationTest {
    @Test
    void createsIsolatedStoreAndOwnerAndRejectsDuplicateUsername() {
        try (var application = (ConfigurableWebApplicationContext) new SpringApplicationBuilder(FreshLoopApplication.class)
                .run("--server.port=0", "--server.address=127.0.0.1")) {
            var database = application.getBean(JdbcClient.class);
            var signUpService = application.getBean(SignUpService.class);
            var passwordEncoder = application.getBean(PasswordEncoder.class);
            var username = "owner-" + UUID.randomUUID().toString().substring(0, 12);
            var request = new SignUpRequest("Corner Foods", username, username + "@example.com", "a-strong-password");
            var previousStoreCount = database.sql("SELECT count(*) FROM store").query(Long.class).single();

            var owner = signUpService.signUp(request);
            assertThat(owner.role()).isEqualTo("ADMIN");
            assertThat(database.sql("SELECT name FROM store WHERE id = :id").param("id", owner.storeId())
                    .query(String.class).single()).isEqualTo("Corner Foods");
            var hash = database.sql("SELECT password_hash FROM app_user WHERE id = :id")
                    .param("id", owner.id()).query(String.class).single();
            assertThat(passwordEncoder.matches("a-strong-password", hash)).isTrue();
            assertThat(database.sql("SELECT count(*) FROM app_user WHERE store_id = :storeId")
                    .param("storeId", owner.storeId()).query(Long.class).single()).isEqualTo(2);

            var authentication = UsernamePasswordAuthenticationToken.authenticated(owner, null, owner.getAuthorities());
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            try {
                assertThat(application.getBean(DashboardService.class).getDashboard(null, null).activeProducts()).isZero();
            } finally {
                SecurityContextHolder.clearContext();
            }

            assertThatThrownBy(() -> signUpService.signUp(request))
                    .isInstanceOfSatisfying(ApiException.class, error ->
                            assertThat(error.getCode()).isEqualTo("USERNAME_TAKEN"));
            assertThat(database.sql("SELECT count(*) FROM store").query(Long.class).single())
                    .isEqualTo(previousStoreCount + 1);
        }
    }
}
