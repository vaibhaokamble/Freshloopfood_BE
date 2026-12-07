package com.freshloop.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class LoginAttemptService {
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private final Clock clock;
    private final ConcurrentHashMap<String, Attempt> attempts = new ConcurrentHashMap<>();
    private record Attempt(int failures, Instant startedAt) {}

    public long retryAfterSeconds(String address, String username) {
        var attempt = attempts.get(key(address, username));
        if (attempt == null || attempt.failures < 5) return 0;
        return Math.max(0, Duration.between(clock.instant(), attempt.startedAt.plus(WINDOW)).toSeconds());
    }

    public void failed(String address, String username) {
        attempts.compute(key(address, username), (key, previous) ->
                previous == null || !clock.instant().isBefore(previous.startedAt.plus(WINDOW))
                        ? new Attempt(1, clock.instant())
                        : new Attempt(previous.failures + 1, previous.startedAt));
    }

    public void succeeded(String address, String username) {
        attempts.remove(key(address, username));
    }

    private String key(String address, String username) {
        return address + ":" + username.strip().toLowerCase(Locale.ROOT);
    }
}
