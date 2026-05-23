package com.platform.matchmaking.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.platform.auth.entity.User;
import com.platform.auth.repository.UserRepository;
import com.platform.common.encryption.EncryptionService;
import com.platform.common.exception.PlatformException;
import com.platform.matchmaking.dto.ConnectionResponse;
import com.platform.matchmaking.dto.MatchmakingRequestResponse;
import com.platform.matchmaking.entity.Connection;
import com.platform.matchmaking.entity.MatchmakingRequest;
import com.platform.matchmaking.entity.MatchmakingRequest.RequestStatus;
import com.platform.matchmaking.repository.ConnectionRepository;
import com.platform.matchmaking.repository.MatchmakingRequestRepository;
import com.platform.profile.entity.Profile;
import com.platform.profile.entity.UserCondition;
import com.platform.profile.repository.ProfileRepository;
import com.platform.profile.repository.UserConditionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.Period;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class MatchmakingService {

    private final MatchmakingRequestRepository requestRepository;
    private final ConnectionRepository connectionRepository;
    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final UserConditionRepository conditionRepository;
    private final EncryptionService encryptionService;
    private final PiiAccessService piiAccessService;
    private final ObjectMapper objectMapper;

    // ── Send Request ─────────────────────────────────────────────────────────

    @Transactional
    public MatchmakingRequestResponse sendRequest(UUID senderId, UUID receiverId) {
        if (senderId.equals(receiverId)) {
            throw PlatformException.badRequest("Cannot send a request to yourself");
        }

        User sender   = verifiedUserOrThrow(senderId, "Sender");
        User receiver = verifiedUserOrThrow(receiverId, "Receiver");

        // Block if a pending or accepted request already exists either way
        boolean duplicate = requestRepository.existsBySenderIdAndReceiverIdAndStatusIn(
                senderId, receiverId, List.of(RequestStatus.pending, RequestStatus.accepted));
        if (duplicate) {
            throw PlatformException.conflict("A pending or accepted request already exists");
        }

        Profile senderProfile = profileRepository.findByUserId(senderId)
                .orElseThrow(() -> PlatformException.badRequest("Complete your profile before sending requests"));
        if (!senderProfile.isProfileComplete()) {
            throw PlatformException.badRequest("Complete your profile before sending requests");
        }

        Map<String, Object> snapshot = buildSnapshot(senderProfile, conditionRepository.findByUserId(senderId));
        byte[] encryptedPii = buildEncryptedPii(sender, senderProfile);

        MatchmakingRequest request = MatchmakingRequest.builder()
                .sender(sender)
                .receiver(receiver)
                .status(RequestStatus.pending)
                .snapshotData(snapshot)
                .encryptedPiiSnapshot(encryptedPii)
                .expiresAt(OffsetDateTime.now().plusDays(7))
                .build();

        requestRepository.save(request);
        log.info("Matchmaking request sent sender={} receiver={}", senderId, receiverId);
        return toResponse(request, senderId);
    }

    // ── Accept ───────────────────────────────────────────────────────────────

    @Transactional
    public MatchmakingRequestResponse acceptRequest(UUID requestId, UUID receiverId) {
        MatchmakingRequest request = loadAndAssertReceiver(requestId, receiverId);
        assertPending(request);

        request.setStatus(RequestStatus.accepted);
        requestRepository.save(request);

        createConnection(request);

        log.info("Request accepted requestId={}", requestId);
        return toResponse(request, receiverId);
    }

    // ── Reject ───────────────────────────────────────────────────────────────

    @Transactional
    public MatchmakingRequestResponse rejectRequest(UUID requestId, UUID receiverId) {
        MatchmakingRequest request = loadAndAssertReceiver(requestId, receiverId);
        assertPending(request);

        request.setStatus(RequestStatus.rejected);
        requestRepository.save(request);

        log.info("Request rejected requestId={}", requestId);
        return toResponse(request, receiverId);
    }

    // ── Withdraw ─────────────────────────────────────────────────────────────

    @Transactional
    public void withdrawRequest(UUID requestId, UUID senderId) {
        MatchmakingRequest request = requestRepository.findById(requestId)
                .orElseThrow(() -> PlatformException.notFound("Request not found"));

        if (!request.getSender().getId().equals(senderId)) {
            throw PlatformException.forbidden("Not your request");
        }
        if (request.getStatus() != RequestStatus.pending) {
            throw PlatformException.badRequest("Only pending requests can be withdrawn");
        }

        request.setStatus(RequestStatus.withdrawn);
        requestRepository.save(request);
    }

    // ── Inbox / Sent ─────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<MatchmakingRequestResponse> getInbox(UUID userId, int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        return requestRepository.findByReceiverIdAndStatus(userId, RequestStatus.pending, pageRequest)
                .stream()
                .map(r -> toResponse(r, userId))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MatchmakingRequestResponse> getSent(UUID userId, int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        return requestRepository.findBySenderIdAndStatusNot(userId, RequestStatus.withdrawn, pageRequest)
                .stream()
                .map(r -> toResponse(r, userId))
                .toList();
    }

    // ── Connections ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<ConnectionResponse> getConnections(UUID userId, int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        return connectionRepository.findActiveConnectionsForUser(userId, pageRequest)
                .stream()
                .map(c -> toConnectionResponse(c, userId))
                .toList();
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private User verifiedUserOrThrow(UUID userId, String label) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> PlatformException.notFound(label + " not found"));
        Profile profile = profileRepository.findByUserId(userId)
                .orElseThrow(() -> PlatformException.badRequest(label + " has no profile"));
        if (!profile.isVerified()) {
            throw PlatformException.forbidden(label + " account is not verified");
        }
        return user;
    }

    private MatchmakingRequest loadAndAssertReceiver(UUID requestId, UUID receiverId) {
        MatchmakingRequest request = requestRepository.findById(requestId)
                .orElseThrow(() -> PlatformException.notFound("Request not found"));
        if (!request.getReceiver().getId().equals(receiverId)) {
            throw PlatformException.forbidden("Not your request");
        }
        return request;
    }

    private void assertPending(MatchmakingRequest request) {
        if (request.getStatus() != RequestStatus.pending) {
            throw PlatformException.badRequest("Request is no longer pending");
        }
        if (request.isExpired()) {
            request.setStatus(RequestStatus.expired);
            requestRepository.save(request);
            throw PlatformException.badRequest("Request has expired");
        }
    }

    private void createConnection(MatchmakingRequest request) {
        UUID idA = request.getSender().getId();
        UUID idB = request.getReceiver().getId();

        // Canonical ordering: smaller UUID string goes to user_id_a
        User userA = idA.compareTo(idB) < 0 ? request.getSender() : request.getReceiver();
        User userB = idA.compareTo(idB) < 0 ? request.getReceiver() : request.getSender();

        // Idempotent — don't create duplicate if somehow called twice
        connectionRepository.findBetweenUsers(userA.getId(), userB.getId()).ifPresent(c -> {
            throw PlatformException.conflict("Connection already exists");
        });

        Connection connection = Connection.builder()
                .userA(userA)
                .userB(userB)
                .request(request)
                .status(Connection.ConnectionStatus.active)
                .build();
        connectionRepository.save(connection);
    }

    private Map<String, Object> buildSnapshot(Profile profile, List<UserCondition> conditions) {
        int age = profile.getDateOfBirth() != null
                ? Period.between(profile.getDateOfBirth(), LocalDate.now()).getYears()
                : 0;

        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("displayName", profile.getDisplayName());
        snapshot.put("age", age);
        snapshot.put("gender", profile.getGender());
        snapshot.put("religion", profile.getReligion());
        snapshot.put("caste", profile.getCaste());
        snapshot.put("city", profile.getCity());
        snapshot.put("state", profile.getState());
        snapshot.put("bio", profile.getBio());
        snapshot.put("conditions", conditions.stream()
                .map(c -> c.getConditionType().name())
                .collect(Collectors.toList()));
        return snapshot;
    }

    private byte[] buildEncryptedPii(User sender, Profile senderProfile) {
        try {
            String mobile = sender.getEncryptedMobile() != null
                    ? encryptionService.decrypt(sender.getEncryptedMobile()) : null;
            String email = sender.getEncryptedEmail() != null
                    ? encryptionService.decrypt(sender.getEncryptedEmail()) : null;
            String photoUrl = senderProfile.getEncryptedPhotoUrl() != null
                    ? encryptionService.decrypt(senderProfile.getEncryptedPhotoUrl()) : null;

            Map<String, String> pii = new LinkedHashMap<>();
            pii.put("email",    email);
            pii.put("mobile",   mobile);
            pii.put("photoUrl", photoUrl);

            return encryptionService.encrypt(objectMapper.writeValueAsString(pii));
        } catch (Exception e) {
            throw new RuntimeException("Failed to build encrypted PII snapshot", e);
        }
    }

    private MatchmakingRequestResponse toResponse(MatchmakingRequest r, UUID callerUserId) {
        return new MatchmakingRequestResponse(
                r.getId(),
                r.getSender().getId(),
                r.getReceiver().getId(),
                r.getStatus().name(),
                r.getSnapshotData(),
                piiAccessService.resolvePii(r, callerUserId),
                r.getExpiresAt(),
                r.getCreatedAt()
        );
    }

    private ConnectionResponse toConnectionResponse(Connection c, UUID myUserId) {
        User other = c.otherUser(myUserId);
        Profile otherProfile = profileRepository.findByUserId(other.getId()).orElse(null);

        String photoUrl = null;
        if (otherProfile != null && otherProfile.isPrivateDataVisible()
                && otherProfile.getEncryptedPhotoUrl() != null) {
            photoUrl = encryptionService.decrypt(otherProfile.getEncryptedPhotoUrl());
        }

        return new ConnectionResponse(
                c.getId(),
                other.getId(),
                otherProfile != null ? otherProfile.getDisplayName() : null,
                photoUrl,
                c.getStatus().name(),
                c.getCreatedAt()
        );
    }
}
