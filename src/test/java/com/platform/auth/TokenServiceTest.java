package com.platform.auth;

import com.platform.auth.entity.User;
import com.platform.auth.repository.RefreshTokenRepository;
import com.platform.auth.repository.UserRepository;
import com.platform.auth.service.TokenService;
import com.platform.auth.dto.TokenPair;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TokenServiceTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private TokenService tokenService;

    private KeyPair keyPair;

    @BeforeEach
    void setUp() throws Exception {
        keyPair = KeyPairGenerator.getInstance("RSA").generateKeyPair();

        String privatePem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder().encodeToString(keyPair.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----";
        String publicPem = "-----BEGIN PUBLIC KEY-----\n"
                + Base64.getMimeEncoder().encodeToString(keyPair.getPublic().getEncoded())
                + "\n-----END PUBLIC KEY-----";

        ReflectionTestUtils.setField(tokenService, "privateKeyPem", privatePem);
        ReflectionTestUtils.setField(tokenService, "publicKeyPem", publicPem);
        ReflectionTestUtils.setField(tokenService, "accessTokenExpiryMinutes", 15);
        ReflectionTestUtils.setField(tokenService, "refreshTokenExpiryDays", 30);
        // @PostConstruct doesn't fire in Mockito tests — initialise keys manually
        ReflectionTestUtils.invokeMethod(tokenService, "initKeys");

        lenient().when(refreshTokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void issueTokenPair_returnsValidAccessToken() {
        User user = User.builder()
                .id(UUID.randomUUID())
                .accountStatus(User.AccountStatus.active)
                .build();

        TokenPair pair = tokenService.issueTokenPair(user, "test-device");

        assertThat(pair.accessToken()).isNotBlank();
        assertThat(pair.refreshToken()).isNotBlank();
    }

    @Test
    void validateAccessToken_trueForValidToken() {
        User user = User.builder()
                .id(UUID.randomUUID())
                .accountStatus(User.AccountStatus.active)
                .build();

        TokenPair pair = tokenService.issueTokenPair(user, null);

        assertThat(tokenService.validateAccessToken(pair.accessToken())).isTrue();
    }

    @Test
    void validateAccessToken_falseForGarbage() {
        assertThat(tokenService.validateAccessToken("not.a.jwt")).isFalse();
    }

    @Test
    void extractUserId_returnsCorrectId() {
        UUID userId = UUID.randomUUID();
        User user = User.builder()
                .id(userId)
                .accountStatus(User.AccountStatus.active)
                .build();

        TokenPair pair = tokenService.issueTokenPair(user, null);

        assertThat(tokenService.extractUserId(pair.accessToken())).isEqualTo(userId);
    }
}
