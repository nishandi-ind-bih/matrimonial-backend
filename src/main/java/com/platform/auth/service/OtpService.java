package com.platform.auth.service;

import com.platform.auth.dto.TokenPair;
import com.platform.auth.entity.User;
import com.platform.auth.repository.UserRepository;
import com.platform.common.aws.SesService;
import com.platform.common.encryption.EncryptionService;
import com.platform.common.exception.PlatformException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class OtpService {

    private static final String OTP_KEY_PREFIX   = "otp:";
    private static final String OTP_TRIES_PREFIX = "otp:tries:";
    private static final int    MAX_ATTEMPTS     = 5;

    private final RedisTemplate<String, String> redisTemplate;
    private final UserRepository userRepository;
    private final EncryptionService encryptionService;
    private final TokenService tokenService;
    private final SmsService smsService;
    private final SesService sesService;

    @Value("${otp.expiry-minutes:10}")
    private int otpExpiryMinutes;

    @Value("${otp.length:6}")
    private int otpLength;

    /** Generates OTP, stores SHA-256 hash in Redis, sends via SMS. */
    public void sendSmsOtp(String mobile, UUID userId) {
        String otp = generateOtp();
        storeOtp(userId, otp);
        smsService.sendOtp(mobile, otp);
        log.info("SMS OTP sent for userId={}", userId);
    }

    /** Generates OTP, stores SHA-256 hash in Redis, sends via email (SES). */
    public void sendEmailOtp(String email, UUID userId) {
        String otp = generateOtp();
        storeOtp(userId, otp);
        sesService.sendOtpEmail(email, otp);
        log.info("Email OTP sent for userId={}", userId);
    }

    /** Verifies OTP, activates user, issues token pair. */
    @Transactional
    public TokenPair verifyOtp(UUID userId, String submittedOtp, String deviceHint) {
        String triesKey = OTP_TRIES_PREFIX + userId;
        String storedHash = redisTemplate.opsForValue().get(OTP_KEY_PREFIX + userId);

        if (storedHash == null) {
            throw PlatformException.badRequest("OTP expired or not found");
        }

        long tries = incrementTries(triesKey);
        if (tries > MAX_ATTEMPTS) {
            invalidateOtp(userId);
            throw PlatformException.tooManyRequests("Too many attempts. Request a new OTP.");
        }

        if (!sha256Hex(submittedOtp).equals(storedHash)) {
            throw PlatformException.badRequest("Invalid OTP");
        }

        invalidateOtp(userId);
        clearTries(triesKey);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> PlatformException.notFound("User not found"));

        user.setMobileVerified(true);
        if (user.getAccountStatus() == User.AccountStatus.pending_verification) {
            user.setAccountStatus(User.AccountStatus.active);
        }
        userRepository.save(user);

        return tokenService.issueTokenPair(user, deviceHint);
    }

    /** Registers mobile for a user who completed OAuth but hadn't registered mobile yet. */
    @Transactional
    public void registerMobileAndSendOtp(UUID userId, String mobile) {
        String mobileHash = OAuthService.sha256Hex(mobile);

        if (userRepository.existsByMobileHash(mobileHash)) {
            throw PlatformException.conflict("Mobile number already registered");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> PlatformException.notFound("User not found"));

        user.setEncryptedMobile(encryptionService.encrypt(mobile));
        user.setMobileHash(mobileHash);
        userRepository.save(user);

        sendSmsOtp(mobile, userId);
    }

    private String generateOtp() {
        SecureRandom rng = new SecureRandom();
        int bound = (int) Math.pow(10, otpLength);
        return String.format("%0" + otpLength + "d", rng.nextInt(bound));
    }

    private void storeOtp(UUID userId, String otp) {
        String hash = sha256Hex(otp);
        redisTemplate.opsForValue().set(
                OTP_KEY_PREFIX + userId,
                hash,
                Duration.ofMinutes(otpExpiryMinutes)
        );
    }

    private void invalidateOtp(UUID userId) {
        redisTemplate.delete(OTP_KEY_PREFIX + userId);
    }

    private long incrementTries(String key) {
        Long val = redisTemplate.opsForValue().increment(key);
        redisTemplate.expire(key, Duration.ofMinutes(otpExpiryMinutes));
        return val == null ? 1 : val;
    }

    private void clearTries(String key) {
        redisTemplate.delete(key);
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) {
            throw new RuntimeException("Hashing failed", e);
        }
    }
}
