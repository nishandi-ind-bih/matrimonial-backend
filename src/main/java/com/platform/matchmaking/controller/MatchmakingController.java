package com.platform.matchmaking.controller;

import com.platform.auth.service.RateLimitService;
import com.platform.matchmaking.dto.ConnectionResponse;
import com.platform.matchmaking.dto.MatchmakingRequestResponse;
import com.platform.matchmaking.dto.SendRequestDto;
import com.platform.matchmaking.service.MatchmakingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/matchmaking")
@RequiredArgsConstructor
public class MatchmakingController {

    private final MatchmakingService matchmakingService;
    private final RateLimitService rateLimitService;

    @PostMapping("/request")
    public ResponseEntity<MatchmakingRequestResponse> sendRequest(
            @AuthenticationPrincipal UUID senderId,
            @Valid @RequestBody SendRequestDto dto) {
        rateLimitService.checkMatchmakingRequestLimit(senderId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(matchmakingService.sendRequest(senderId, dto.receiverId()));
    }

    @GetMapping("/inbox")
    public ResponseEntity<List<MatchmakingRequestResponse>> inbox(
            @AuthenticationPrincipal UUID userId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return ResponseEntity.ok(matchmakingService.getInbox(userId, page, size));
    }

    @GetMapping("/sent")
    public ResponseEntity<List<MatchmakingRequestResponse>> sent(
            @AuthenticationPrincipal UUID userId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return ResponseEntity.ok(matchmakingService.getSent(userId, page, size));
    }

    @PatchMapping("/{requestId}/accept")
    public ResponseEntity<MatchmakingRequestResponse> accept(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID requestId) {
        return ResponseEntity.ok(matchmakingService.acceptRequest(requestId, userId));
    }

    @PatchMapping("/{requestId}/reject")
    public ResponseEntity<MatchmakingRequestResponse> reject(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID requestId) {
        return ResponseEntity.ok(matchmakingService.rejectRequest(requestId, userId));
    }

    @DeleteMapping("/{requestId}")
    public ResponseEntity<Void> withdraw(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID requestId) {
        matchmakingService.withdrawRequest(requestId, userId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/connections")
    public ResponseEntity<List<ConnectionResponse>> connections(
            @AuthenticationPrincipal UUID userId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return ResponseEntity.ok(matchmakingService.getConnections(userId, page, size));
    }
}
