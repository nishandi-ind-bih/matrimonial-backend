package com.platform.search.dto;

import java.util.List;

public record SearchResponse(
        List<ProfileCard> profiles,
        String nextCursor,    // null when no more results
        boolean hasMore
) {
    public record ProfileCard(
            String profileId,
            String displayName,
            int age,
            String gender,
            String religion,
            String caste,
            String city,
            String state,
            String bio,
            boolean verified,
            List<String> conditionTypes,   // condition labels — detail stays encrypted
            Double distanceKm              // null when no radius filter applied
    ) {}
}
