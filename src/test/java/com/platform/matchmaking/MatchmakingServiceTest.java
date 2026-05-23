package com.platform.matchmaking;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.platform.auth.entity.User;
import com.platform.auth.repository.UserRepository;
import com.platform.common.encryption.EncryptionService;
import com.platform.common.exception.PlatformException;
import com.platform.matchmaking.entity.Connection;
import com.platform.matchmaking.entity.MatchmakingRequest;
import com.platform.matchmaking.entity.MatchmakingRequest.RequestStatus;
import com.platform.matchmaking.repository.ConnectionRepository;
import com.platform.matchmaking.repository.MatchmakingRequestRepository;
import com.platform.matchmaking.service.MatchmakingService;
import com.platform.matchmaking.service.PiiAccessService;
import com.platform.profile.entity.Profile;
import com.platform.profile.repository.ProfileRepository;
import com.platform.profile.repository.UserConditionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class MatchmakingServiceTest {

    @Mock MatchmakingRequestRepository requestRepository;
    @Mock ConnectionRepository connectionRepository;
    @Mock UserRepository userRepository;
    @Mock ProfileRepository profileRepository;
    @Mock UserConditionRepository conditionRepository;
    @Mock EncryptionService encryptionService;
    @Mock PiiAccessService piiAccessService;

    @InjectMocks MatchmakingService matchmakingService;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private UUID senderId, receiverId;
    private User sender, receiver;
    private Profile senderProfile, receiverProfile;

    @BeforeEach
    void setUp() throws Exception {
        var field = MatchmakingService.class.getDeclaredField("objectMapper");
        field.setAccessible(true);
        field.set(matchmakingService, objectMapper);

        senderId   = UUID.randomUUID();
        receiverId = UUID.randomUUID();

        sender   = User.builder().id(senderId).build();
        receiver = User.builder().id(receiverId).build();

        senderProfile = verifiedCompleteProfile(sender);
        receiverProfile = verifiedCompleteProfile(receiver);
    }

    // ── sendRequest ──────────────────────────────────────────────────────────

    @Test
    void sendRequest_succeedsForVerifiedUsers() {
        mockVerifiedUser(senderId, sender, senderProfile);
        mockVerifiedUser(receiverId, receiver, receiverProfile);
        when(requestRepository.existsBySenderIdAndReceiverIdAndStatusIn(any(), any(), any())).thenReturn(false);
        when(conditionRepository.findByUserId(senderId)).thenReturn(List.of());
        lenient().when(encryptionService.decrypt(any())).thenReturn("decrypted");
        when(encryptionService.encrypt(anyString())).thenReturn("encrypted".getBytes());
        when(requestRepository.save(any())).thenAnswer(inv -> {
            MatchmakingRequest r = inv.getArgument(0);
            r.setId(UUID.randomUUID());
            r.setCreatedAt(OffsetDateTime.now());
            return r;
        });
        when(piiAccessService.resolvePii(any(), any())).thenReturn(null);

        matchmakingService.sendRequest(senderId, receiverId);

        verify(requestRepository).save(any(MatchmakingRequest.class));
    }

    @Test
    void sendRequest_rejectsSelfRequest() {
        assertThatThrownBy(() -> matchmakingService.sendRequest(senderId, senderId))
                .isInstanceOf(PlatformException.class)
                .hasMessageContaining("yourself");
    }

    @Test
    void sendRequest_rejectsUnverifiedSender() {
        Profile unverified = Profile.builder().user(sender).verified(false).profileComplete(true).build();
        when(userRepository.findById(senderId)).thenReturn(Optional.of(sender));
        when(profileRepository.findByUserId(senderId)).thenReturn(Optional.of(unverified));

        assertThatThrownBy(() -> matchmakingService.sendRequest(senderId, receiverId))
                .isInstanceOf(PlatformException.class)
                .hasMessageContaining("verified");
    }

    @Test
    void sendRequest_rejectsDuplicatePendingRequest() {
        mockVerifiedUser(senderId, sender, senderProfile);
        mockVerifiedUser(receiverId, receiver, receiverProfile);
        when(requestRepository.existsBySenderIdAndReceiverIdAndStatusIn(any(), any(), any())).thenReturn(true);

        assertThatThrownBy(() -> matchmakingService.sendRequest(senderId, receiverId))
                .isInstanceOf(PlatformException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void sendRequest_rejectsIncompleteProfile() {
        Profile incomplete = Profile.builder().user(sender).verified(true).profileComplete(false).build();
        // Both users must pass verifiedUserOrThrow — receiver is verified, sender is not complete
        mockVerifiedUser(receiverId, receiver, receiverProfile);
        when(userRepository.findById(senderId)).thenReturn(Optional.of(sender));
        when(profileRepository.findByUserId(senderId)).thenReturn(Optional.of(incomplete));
        when(requestRepository.existsBySenderIdAndReceiverIdAndStatusIn(any(), any(), any())).thenReturn(false);

        assertThatThrownBy(() -> matchmakingService.sendRequest(senderId, receiverId))
                .isInstanceOf(PlatformException.class)
                .hasMessageContaining("profile");
    }

    // ── acceptRequest ────────────────────────────────────────────────────────

    @Test
    void acceptRequest_createsConnection() {
        MatchmakingRequest request = pendingRequest();
        when(requestRepository.findById(request.getId())).thenReturn(Optional.of(request));
        when(requestRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(connectionRepository.findBetweenUsers(any(), any())).thenReturn(Optional.empty());
        when(connectionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(piiAccessService.resolvePii(any(), any())).thenReturn(null);

        matchmakingService.acceptRequest(request.getId(), receiverId);

        verify(connectionRepository).save(any(Connection.class));
        verify(requestRepository).save(any(MatchmakingRequest.class));
    }

    @Test
    void acceptRequest_forbiddenForNonReceiver() {
        MatchmakingRequest request = pendingRequest();
        when(requestRepository.findById(request.getId())).thenReturn(Optional.of(request));

        assertThatThrownBy(() -> matchmakingService.acceptRequest(request.getId(), senderId))
                .isInstanceOf(PlatformException.class)
                .hasMessageContaining("Not your request");
    }

    @Test
    void acceptRequest_rejectsExpiredRequest() {
        MatchmakingRequest request = pendingRequest();
        request.setExpiresAt(OffsetDateTime.now().minusHours(1));
        when(requestRepository.findById(request.getId())).thenReturn(Optional.of(request));
        when(requestRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> matchmakingService.acceptRequest(request.getId(), receiverId))
                .isInstanceOf(PlatformException.class)
                .hasMessageContaining("expired");
    }

    // ── rejectRequest ────────────────────────────────────────────────────────

    @Test
    void rejectRequest_setsStatusRejected() {
        MatchmakingRequest request = pendingRequest();
        when(requestRepository.findById(request.getId())).thenReturn(Optional.of(request));
        when(requestRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(piiAccessService.resolvePii(any(), any())).thenReturn(null);

        matchmakingService.rejectRequest(request.getId(), receiverId);

        verify(requestRepository).save(argThat(r ->
                ((MatchmakingRequest) r).getStatus() == RequestStatus.rejected));
    }

    // ── withdrawRequest ──────────────────────────────────────────────────────

    @Test
    void withdrawRequest_onlyBySender() {
        MatchmakingRequest request = pendingRequest();
        when(requestRepository.findById(request.getId())).thenReturn(Optional.of(request));

        assertThatThrownBy(() -> matchmakingService.withdrawRequest(request.getId(), receiverId))
                .isInstanceOf(PlatformException.class)
                .hasMessageContaining("Not your request");
    }

    @Test
    void withdrawRequest_onlyWhenPending() {
        MatchmakingRequest request = pendingRequest();
        request.setStatus(RequestStatus.accepted);
        when(requestRepository.findById(request.getId())).thenReturn(Optional.of(request));

        assertThatThrownBy(() -> matchmakingService.withdrawRequest(request.getId(), senderId))
                .isInstanceOf(PlatformException.class)
                .hasMessageContaining("pending");
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private void mockVerifiedUser(UUID id, User user, Profile profile) {
        when(userRepository.findById(id)).thenReturn(Optional.of(user));
        when(profileRepository.findByUserId(id)).thenReturn(Optional.of(profile));
    }

    private Profile verifiedCompleteProfile(User user) {
        return Profile.builder()
                .user(user)
                .verified(true)
                .profileComplete(true)
                .displayName("User")
                .build();
    }

    private MatchmakingRequest pendingRequest() {
        return MatchmakingRequest.builder()
                .id(UUID.randomUUID())
                .sender(sender)
                .receiver(receiver)
                .status(RequestStatus.pending)
                .snapshotData(Map.of("displayName", "Test"))
                .expiresAt(OffsetDateTime.now().plusDays(7))
                .createdAt(OffsetDateTime.now())
                .build();
    }
}
