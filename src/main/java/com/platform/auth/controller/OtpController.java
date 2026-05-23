package com.platform.auth.controller;

import com.platform.auth.dto.TokenPair;
import com.platform.auth.service.OtpService;
import com.platform.auth.service.RateLimitService;
import com.platform.common.exception.PlatformException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth/otp")
@RequiredArgsConstructor
public class OtpController {

    private final OtpService otpService;
    private final RateLimitService rateLimitService;

    @PostMapping("/send")
    public ResponseEntity<Map<String, String>> sendOtp(@Valid @RequestBody SendOtpRequest req) {
        rateLimitService.checkOtpSendLimit(req.mobile());
        otpService.registerMobileAndSendOtp(req.userId(), req.mobile());
        return ResponseEntity.ok(Map.of("message", "OTP sent"));
    }

    @PostMapping("/verify")
    public ResponseEntity<Map<String, String>> verifyOtp(
            @Valid @RequestBody VerifyOtpRequest req,
            @RequestHeader(value = "User-Agent", required = false) String userAgent) {

        TokenPair tokens = otpService.verifyOtp(req.userId(), req.otp(), userAgent);

        ResponseCookie refreshCookie = ResponseCookie.from("refreshToken", tokens.refreshToken())
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .maxAge(Duration.ofDays(30))
                .path("/api/auth/token/refresh")
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie.toString())
                .body(Map.of("accessToken", tokens.accessToken()));
    }

    public record SendOtpRequest(
            UUID userId,
            @NotBlank @Pattern(regexp = "^\\+91[6-9]\\d{9}$", message = "Must be a valid Indian mobile number") String mobile
    ) {}

    public record VerifyOtpRequest(
            UUID userId,
            @NotBlank @Size(min = 6, max = 6, message = "OTP must be 6 digits") String otp
    ) {}
}
