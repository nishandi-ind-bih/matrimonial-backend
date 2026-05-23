package com.platform.auth.service;

import com.platform.auth.dto.OAuthUserInfo;
import com.platform.auth.dto.TokenPair;
import com.platform.auth.entity.User;
import com.platform.auth.repository.UserRepository;
import com.platform.common.encryption.EncryptionService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class OAuthService {

    private final UserRepository userRepository;
    private final EncryptionService encryptionService;
    private final TokenService tokenService;
    private final OtpService otpService;

    @Transactional
    public OAuthCallbackResult handleCallback(OAuthUserInfo userInfo, HttpServletRequest request) {
        String emailHash = sha256Hex(userInfo.email());

        User user = userRepository.findByProviderAndProviderId(userInfo.provider(), userInfo.providerId())
                .orElseGet(() -> createUser(userInfo, emailHash));

        // Update encrypted email if changed (e.g. user updated email at provider)
        if (!emailHash.equals(user.getEmailHash())) {
            user.setEncryptedEmail(encryptionService.encrypt(userInfo.email()));
            user.setEmailHash(emailHash);
            userRepository.save(user);
        }

        // Trigger OTP to mobile if already registered, otherwise frontend must collect mobile
        boolean mobileRegistered = user.getMobileHash() != null;
        if (mobileRegistered) {
            String mobile = encryptionService.decrypt(user.getEncryptedMobile());
            otpService.sendSmsOtp(mobile, user.getId());
        }

        return new OAuthCallbackResult(user.getId(), mobileRegistered, user.getAccountStatus());
    }

    private User createUser(OAuthUserInfo info, String emailHash) {
        User user = User.builder()
                .provider(info.provider())
                .providerId(info.providerId())
                .encryptedEmail(encryptionService.encrypt(info.email()))
                .emailHash(emailHash)
                .emailVerified(true)    // email comes from OAuth provider — already verified
                .consentGivenAt(OffsetDateTime.now())
                .build();
        return userRepository.save(user);
    }

    public static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) {
            throw new RuntimeException("Hashing failed", e);
        }
    }

    public record OAuthCallbackResult(java.util.UUID userId, boolean mobileRegistered, User.AccountStatus accountStatus) {}
}
