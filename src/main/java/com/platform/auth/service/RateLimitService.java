package com.platform.auth.service;

import com.platform.common.exception.PlatformException;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-process rate limiting using Bucket4j local buckets.
 * For multi-instance prod: replace the bucket cache with a Redis-backed
 * LettuceBasedProxyManager — the call sites don't need to change.
 */
@Service
@RequiredArgsConstructor
public class RateLimitService {

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    // OTP send: 3 per 10 minutes per mobile
    public void checkOtpSendLimit(String mobile) {
        consumeOrThrow("rate:otp:send:" + mobile,
                Bandwidth.builder().capacity(3).refillGreedy(3, Duration.ofMinutes(10)).build(),
                "OTP send limit exceeded. Try again in 10 minutes.");
    }

    // Matchmaking requests: 10 per 24h per user
    public void checkMatchmakingRequestLimit(UUID userId) {
        consumeOrThrow("rate:matchmaking:request:" + userId,
                Bandwidth.builder().capacity(10).refillGreedy(10, Duration.ofHours(24)).build(),
                "Daily matchmaking request limit reached.");
    }

    // Search: 60 per minute per user
    public void checkSearchLimit(UUID userId) {
        consumeOrThrow("rate:search:" + userId,
                Bandwidth.builder().capacity(60).refillGreedy(60, Duration.ofMinutes(1)).build(),
                "Search rate limit exceeded.");
    }

    // Chat: 60 messages per minute per user
    public void checkChatLimit(UUID userId) {
        consumeOrThrow("rate:chat:" + userId,
                Bandwidth.builder().capacity(60).refillGreedy(60, Duration.ofMinutes(1)).build(),
                "Chat message rate limit exceeded.");
    }

    private void consumeOrThrow(String key, Bandwidth bandwidth, String message) {
        Bucket bucket = buckets.computeIfAbsent(key, k ->
                Bucket.builder().addLimit(bandwidth).build());
        if (!bucket.tryConsume(1)) {
            throw PlatformException.tooManyRequests(message);
        }
    }
}
