package com.platform.profile.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record ProfileRequest(

        @NotBlank @Size(min = 2, max = 100)
        String displayName,

        @NotNull @Past
        LocalDate dateOfBirth,

        @NotBlank @Pattern(regexp = "male|female|non_binary|prefer_not_to_say")
        String gender,

        @Size(max = 50)
        String religion,

        @Size(max = 100)
        String caste,

        @NotBlank @Size(max = 100)
        String city,

        @NotBlank @Size(max = 100)
        String state,

        @Size(max = 100)
        String country,

        @DecimalMin("-90.0") @DecimalMax("90.0")
        BigDecimal latitude,

        @DecimalMin("-180.0") @DecimalMax("180.0")
        BigDecimal longitude,

        @Size(max = 1000)
        String bio,

        List<ConditionRequest> conditions
) {
    public record ConditionRequest(
            @NotBlank String conditionType,
            String detail
    ) {}
}
