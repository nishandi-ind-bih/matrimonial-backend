package com.platform.profile.controller;

import com.platform.profile.dto.PhotoUploadResponse;
import com.platform.profile.dto.ProfileRequest;
import com.platform.profile.dto.ProfileResponse;
import com.platform.profile.service.ProfileService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/profile")
@RequiredArgsConstructor
public class ProfileController {

    private final ProfileService profileService;

    @GetMapping("/me")
    public ResponseEntity<ProfileResponse> getOwnProfile(@AuthenticationPrincipal UUID userId) {
        return ResponseEntity.ok(profileService.getOwnProfile(userId));
    }

    @PutMapping("/me")
    public ResponseEntity<ProfileResponse> updateProfile(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody ProfileRequest req) {
        return ResponseEntity.ok(profileService.createOrUpdate(userId, req));
    }

    @GetMapping("/{targetUserId}")
    public ResponseEntity<ProfileResponse> getPublicProfile(
            @AuthenticationPrincipal UUID requesterId,
            @PathVariable UUID targetUserId) {
        return ResponseEntity.ok(profileService.getPublicProfile(requesterId, targetUserId));
    }

    @PostMapping("/photo")
    public ResponseEntity<PhotoUploadResponse> requestPhotoUploadUrl(
            @AuthenticationPrincipal UUID userId,
            @RequestParam @Pattern(regexp = "image/(jpeg|png|webp)") String contentType) {
        return ResponseEntity.ok(profileService.generatePhotoUploadUrl(userId, contentType));
    }

    @PostMapping("/photo/confirm")
    public ResponseEntity<Void> confirmPhotoUpload(
            @AuthenticationPrincipal UUID userId,
            @RequestBody Map<String, String> body) {
        profileService.confirmPhotoUpload(userId, body.get("objectKey"));
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/privacy")
    public ResponseEntity<Void> updatePrivacy(
            @AuthenticationPrincipal UUID userId,
            @RequestBody Map<String, Boolean> body) {
        profileService.updatePrivacyVisibility(userId, body.get("privateDataVisible"));
        return ResponseEntity.noContent().build();
    }
}
