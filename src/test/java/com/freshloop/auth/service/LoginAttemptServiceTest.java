package com.freshloop.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class LoginAttemptServiceTest {
    @Test
    void blocksFifthFailedLoginWithoutAffectingAnotherUser() {
        var clock = Clock.fixed(Instant.parse("2026-12-05T00:00:00Z"), ZoneOffset.UTC);
        var attempts = new LoginAttemptService(clock);
        for (int index = 0; index < 5; index++) attempts.failed("127.0.0.1", "Admin");
        assertThat(attempts.retryAfterSeconds("127.0.0.1", "admin")).isEqualTo(900);
        assertThat(attempts.retryAfterSeconds("127.0.0.1", "clerk")).isZero();
        attempts.succeeded("127.0.0.1", "admin");
        assertThat(attempts.retryAfterSeconds("127.0.0.1", "admin")).isZero();
    }
}
