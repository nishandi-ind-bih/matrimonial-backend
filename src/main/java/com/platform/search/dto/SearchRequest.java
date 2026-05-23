package com.platform.search.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record SearchRequest(

        @Min(18) @Max(80)
        Integer minAge,

        @Min(18) @Max(80)
        Integer maxAge,

        String gender,
        String religion,
        String caste,
        String state,
        String city,
        String conditionType,

        @DecimalMin("-90.0") @DecimalMax("90.0")
        BigDecimal latitude,

        @DecimalMin("-180.0") @DecimalMax("180.0")
        BigDecimal longitude,

        @Min(1) @Max(500)
        Integer radiusKm,

        // Cursor-based pagination
        String cursor,       // opaque: base64(lastProfileId:lastCreatedAt)

        @Min(1) @Max(50)
        Integer size
) {
    public int pageSize() {
        return size != null ? size : 20;
    }
}
