package com.platform.search.dto;

import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.UUID;

/**
 * Opaque cursor encoding the last-seen row for stable keyset pagination.
 * Format (base64): <profileId>|<createdAt ISO>
 */
public record SearchCursor(UUID profileId, OffsetDateTime createdAt) {

    public String encode() {
        String raw = profileId.toString() + "|" + createdAt.toString();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes());
    }

    public static SearchCursor decode(String encoded) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(encoded));
            String[] parts = raw.split("\\|", 2);
            return new SearchCursor(UUID.fromString(parts[0]), OffsetDateTime.parse(parts[1]));
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid search cursor");
        }
    }
}
