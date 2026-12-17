package com.freshloop.auth.configuration;

import com.freshloop.shared.error.ApiError;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.csrf.InvalidCsrfTokenException;
import org.springframework.security.web.csrf.MissingCsrfTokenException;
import tools.jackson.databind.ObjectMapper;

@Configuration
@EnableWebSecurity
public class SecurityConfiguration {
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean AuthenticationManager authenticationManager(UserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder) {
        var provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    @Bean HttpSessionSecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean HttpSessionCsrfTokenRepository csrfTokenRepository() {
        var repository = new HttpSessionCsrfTokenRepository();
        repository.setHeaderName("X-CSRF-TOKEN");
        return repository;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectMapper objectMapper,
            HttpSessionSecurityContextRepository contextRepository,
            HttpSessionCsrfTokenRepository csrfTokenRepository,
            com.freshloop.auth.repository.AppUserRepository users) throws Exception {
        http.addFilterAfter(new SessionVersionFilter(users),
                org.springframework.security.web.context.SecurityContextHolderFilter.class);
        http.httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .logout(logout -> logout.disable())
                .securityContext(context -> context.securityContextRepository(contextRepository))
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokenRepository))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**",
                                "/api/v1/auth/csrf", "/api/v1/auth/login", "/api/v1/auth/signup",
                                "/api/v1/auth/verify-email", "/api/v1/auth/resend-verification",
                                "/api/v1/auth/request-password-reset", "/api/v1/auth/reset-password").permitAll()
                        .requestMatchers("/api/v1/auth/invitations/inspect", "/api/v1/auth/invitations/accept",
                                "/api/v1/auth/customer-store/*", "/api/v1/auth/customer-signup").permitAll()
                        .requestMatchers("/api/v1/auth/me", "/api/v1/auth/logout").authenticated()
                        .requestMatchers("/api/v1/team/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/portal/customer/products").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/portal/supplier/orders").hasRole("SUPPLIER")
                        .requestMatchers("/api/v1/portal/**").denyAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/products", "/api/v1/products/*",
                                "/api/v1/products/*/image",
                                "/api/v1/suppliers", "/api/v1/batches", "/api/v1/batches/*",
                                "/api/v1/sales", "/api/v1/sales/*").hasAnyRole("ADMIN", "MANAGER", "CLERK")
                        .requestMatchers(HttpMethod.POST, "/api/v1/sales").hasAnyRole("ADMIN", "MANAGER", "CLERK")
                        .requestMatchers("/api/v1/purchase-orders", "/api/v1/purchase-orders/**").hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/batches/*/stock-counts").hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/batches/*/stock-counts").hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/batches/*/supplier-returns").hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/batches/*/supplier-returns").hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/products", "/api/v1/suppliers").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/products/*/image").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/products/*/image").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/products/*", "/api/v1/suppliers/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/products/*", "/api/v1/suppliers/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/suppliers/*", "/api/v1/receipts/**",
                                "/api/v1/batches/*/movements", "/api/v1/batches/*/status-changes",
                                "/api/v1/waste/**", "/api/v1/analysis-runs/**", "/api/v1/risk/**",
                                "/api/v1/alerts/**", "/api/v1/dashboard/**").hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/receipts", "/api/v1/waste",
                                "/api/v1/analysis-runs").hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/batches/*/status",
                                "/api/v1/alerts/*/review").hasAnyRole("ADMIN", "MANAGER")
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) ->
                                writeError(response, objectMapper, 401, "AUTHENTICATION_REQUIRED", "Sign in to continue."))
                        .accessDeniedHandler((request, response, exception) ->
                                writeError(response, objectMapper, 403,
                                        exception instanceof InvalidCsrfTokenException || exception instanceof MissingCsrfTokenException
                                                ? "CSRF_INVALID" : "FORBIDDEN",
                                        exception instanceof InvalidCsrfTokenException || exception instanceof MissingCsrfTokenException
                                                ? "Refresh the page and try again." : "You cannot perform this action.")));
        return http.build();
    }

    private static void writeError(HttpServletResponse response, ObjectMapper objectMapper,
            int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write(objectMapper.writeValueAsString(ApiError.of(code, message, List.of())));
    }
}
