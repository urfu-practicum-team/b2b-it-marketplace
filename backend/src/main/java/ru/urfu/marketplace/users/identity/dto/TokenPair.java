package ru.urfu.marketplace.users.identity.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

public record TokenPair(String accessToken, @JsonIgnore String refreshToken, long expiresIn) {}
