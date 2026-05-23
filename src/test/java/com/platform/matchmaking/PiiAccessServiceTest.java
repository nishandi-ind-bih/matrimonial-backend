package com.platform.matchmaking;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.platform.auth.entity.User;
import com.platform.common.encryption.EncryptionService;
import com.platform.matchmaking.dto.MatchmakingRequestResponse.PiiData;
import com.platform.matchmaking.entity.MatchmakingRequest;
import com.platform.matchmaking.entity.MatchmakingRequest.RequestStatus;
import com.platform.matchmaking.service.PiiAccessService;
import com.platform.profile.entity.Profile;
import com.platform.profile.repository.ProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PiiAccessServiceTest {

    @Mock EncryptionService encryptionService;
    @Mock ProfileRepository profileRepository;

    @InjectMocks PiiAccessService piiAccessService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private UUID senderId, receiverId;
    private User sender, receiver;

    @BeforeEach
    void setUp() throws Exception {
        var field = PiiAccessService.class.getDeclaredField("objectMapper");
        field.setAccessible(true);
        field.set(piiAccessService, objectMapper);

        senderId   = UUID.randomUUID();
        receiverId = UUID.randomUUID();
        sender   = User.builder().id(senderId).build();
        receiver = User.builder().id(receiverId).build();
    }

    @Test
    void resolvePii_returnsNullWhenNotAccepted() {
        MatchmakingRequest req = request(RequestStatus.pending);
        assertThat(piiAccessService.resolvePii(req, receiverId)).isNull();
    }

    @Test
    void resolvePii_returnsNullWhenCallerIsSender() {
        MatchmakingRequest req = request(RequestStatus.accepted);
        // sender is not entitled to see PII via this path
        assertThat(piiAccessService.resolvePii(req, senderId)).isNull();
    }

    @Test
    void resolvePii_returnsNullWhenReceiverNotVerified() {
        MatchmakingRequest req = request(RequestStatus.accepted);
        Profile unverified = Profile.builder().user(receiver).verified(false).build();
        when(profileRepository.findByUserId(receiverId)).thenReturn(Optional.of(unverified));

        assertThat(piiAccessService.resolvePii(req, receiverId)).isNull();
    }

    @Test
    void resolvePii_returnsNullWhenSenderPrivacyOff() {
        MatchmakingRequest req = request(RequestStatus.accepted);
        when(profileRepository.findByUserId(receiverId))
                .thenReturn(Optional.of(Profile.builder().user(receiver).verified(true).build()));
        when(profileRepository.findByUserId(senderId))
                .thenReturn(Optional.of(Profile.builder().user(sender).privateDataVisible(false).build()));

        assertThat(piiAccessService.resolvePii(req, receiverId)).isNull();
    }

    @Test
    void resolvePii_returnsPiiWhenAllConditionsMet() throws Exception {
        MatchmakingRequest req = request(RequestStatus.accepted);

        when(profileRepository.findByUserId(receiverId))
                .thenReturn(Optional.of(Profile.builder().user(receiver).verified(true).build()));
        when(profileRepository.findByUserId(senderId))
                .thenReturn(Optional.of(Profile.builder().user(sender).privateDataVisible(true).build()));

        String piiJson = objectMapper.writeValueAsString(
                Map.of("email", "test@example.com", "mobile", "+919999999999", "photoUrl", "photos/x.jpg"));
        when(encryptionService.decrypt(any())).thenReturn(piiJson);

        PiiData pii = piiAccessService.resolvePii(req, receiverId);

        assertThat(pii).isNotNull();
        assertThat(pii.email()).isEqualTo("test@example.com");
        assertThat(pii.mobile()).isEqualTo("+919999999999");
    }

    private MatchmakingRequest request(RequestStatus status) {
        return MatchmakingRequest.builder()
                .id(UUID.randomUUID())
                .sender(sender)
                .receiver(receiver)
                .status(status)
                .snapshotData(Map.of())
                .encryptedPiiSnapshot("encrypted".getBytes())
                .expiresAt(OffsetDateTime.now().plusDays(7))
                .createdAt(OffsetDateTime.now())
                .build();
    }
}
