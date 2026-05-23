package com.platform.profile.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record ProfileResponse(
        UUID id,
        UUID userId,
        String displayName,
        LocalDate dateOfBirth,
        int age,
        String gender,
        String religion,
        String caste,
        String city,
        String state,
        String country,
        BigDecimal latitude,
        BigDecimal longitude,
        String bio,
        boolean profileComplete,
        boolean verified,
        boolean privateDataVisible,
        String photoUrl,            // null when not visible to caller
        List<ConditionResponse> conditions,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public record ConditionResponse(
            UUID id,
            String conditionType,
            boolean verified,
            OffsetDateTime selfDeclaredAt
    ) {}
}
