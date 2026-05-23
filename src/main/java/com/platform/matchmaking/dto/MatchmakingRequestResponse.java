package com.platform.matchmaking.dto;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

public record MatchmakingRequestResponse(
        UUID id,
        UUID senderId,
        UUID receiverId,
        String status,
        Map<String, Object> snapshotData,
        PiiData piiData,           // null unless status=accepted AND receiver has privateDataVisible=true
        OffsetDateTime expiresAt,
        OffsetDateTime createdAt
) {
    public record PiiData(String email, String mobile, String photoUrl) {}
}
