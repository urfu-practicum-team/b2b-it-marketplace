package ru.urfu.marketplace.users.profiles.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

public record CustomerProfileUpdate(@Size(max = 120) String jobTitle, @Valid CompanyInput company) {}
