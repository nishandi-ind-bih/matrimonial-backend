package com.platform.matchmaking.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record SendRequestDto(@NotNull UUID receiverId) {}
