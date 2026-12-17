package com.freshloop.auth.request;

import jakarta.validation.constraints.*;

public record JoinAccountRequest(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9._-]{3,40}") String username,
        @NotBlank @Size(min = 12, max = 128) String password) {}
