package com.platform.matchmaking.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ConnectionResponse(
        UUID connectionId,
        UUID otherUserId,
        String otherUserDisplayName,
        String otherUserPhotoUrl,        // only when they have privateDataVisible=true
        String status,
        OffsetDateTime connectedAt
) {}
