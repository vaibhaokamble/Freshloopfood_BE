package com.freshloop.auth.controller;

import com.freshloop.auth.configuration.SecurityConfiguration;
import com.freshloop.auth.service.PasswordResetService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({PasswordResetController.class, AuthenticationController.class})
@Import({SecurityConfiguration.class, AuthenticationControllerSecurityTest.Fixtures.class,
        PasswordResetControllerSecurityTest.Fixtures.class})
class PasswordResetControllerSecurityTest {
    @Autowired MockMvc http;
    @Autowired ObjectMapper mapper;
    @Autowired PasswordResetService resets;
    record Csrf(MockHttpSession session, String token) {}
    Csrf csrf() throws Exception {
        var result = http.perform(get("/api/v1/auth/csrf")).andReturn();
        return new Csrf((MockHttpSession) result.getRequest().getSession(),
                mapper.readTree(result.getResponse().getContentAsString()).get("token").asText());
    }

    @Test void resetRequiresCsrfAndValidPasswords() throws Exception {
        var csrf = csrf();
        String body = "{\"email\":\"owner@example.com\",\"code\":\"012345\",\"password\":\"new-password-123\",\"confirmation\":\"new-password-123\"}";
        http.perform(post("/api/v1/auth/reset-password").session(csrf.session()).contentType("application/json").content(body))
                .andExpect(status().isForbidden());
        for (String invalid : new String[]{body.replace("\"confirmation\":\"new-password-123\"", "\"confirmation\":\"wrong-password\""),
                body.replace("new-password-123", "short"), body.replace("012345", "12345"),
                body.replace("new-password-123", "😀".repeat(20))}) {
            http.perform(post("/api/v1/auth/reset-password").session(csrf.session()).header("X-CSRF-TOKEN", csrf.token())
                            .contentType("application/json").content(invalid))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        http.perform(post("/api/v1/auth/reset-password").session(csrf.session()).header("X-CSRF-TOKEN", csrf.token())
                        .contentType("application/json").content(body)).andExpect(status().isOk());
    }

    @Test void requestCodeRequiresCsrfAndConfirmsTheCompletedSend() throws Exception {
        var csrf = csrf();
        http.perform(post("/api/v1/auth/request-password-reset").session(csrf.session())
                        .contentType("application/json").content("{\"email\":\"owner@example.com\"}"))
                .andExpect(status().isForbidden());
        http.perform(post("/api/v1/auth/request-password-reset").session(csrf.session()).header("X-CSRF-TOKEN", csrf.token())
                        .contentType("application/json").content("{\"email\":\"invalid\"}"))
                .andExpect(status().isBadRequest());
        http.perform(post("/api/v1/auth/request-password-reset").session(csrf.session()).header("X-CSRF-TOKEN", csrf.token())
                        .contentType("application/json").content("{\"email\":\"owner@example.com\"}"))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.message").value(
                        "A password reset code was sent to your registered email."));
    }

    @Test void unavailableAccountDoesNotReturnAccepted() throws Exception {
        doThrow(new com.freshloop.shared.error.ApiException(org.springframework.http.HttpStatus.CONFLICT,
                "PASSWORD_RESET_UNAVAILABLE", "Create or verify your account first."))
                .when(resets).requestCode("missing@example.test");
        var csrf = csrf();
        http.perform(post("/api/v1/auth/request-password-reset").session(csrf.session()).header("X-CSRF-TOKEN", csrf.token())
                .contentType("application/json").content("{\"email\":\"missing@example.test\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PASSWORD_RESET_UNAVAILABLE"));
    }

    @TestConfiguration static class Fixtures {
        @Bean PasswordResetService passwordResetService() { return mock(PasswordResetService.class); }
    }
}
