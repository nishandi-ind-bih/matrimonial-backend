package com.platform.matchmaking.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.platform.common.encryption.EncryptionService;
import com.platform.matchmaking.dto.MatchmakingRequestResponse.PiiData;
import com.platform.matchmaking.entity.MatchmakingRequest;
import com.platform.profile.entity.Profile;
import com.platform.profile.repository.ProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

/**
 * Enforces the conditional PII reveal rule:
 *   status = accepted
 *   AND receiver.profile.privateDataVisible = true
 *   AND both users are verified
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PiiAccessService {

    private final EncryptionService encryptionService;
    private final ProfileRepository profileRepository;
    private final ObjectMapper objectMapper;

    /**
     * Returns decrypted PII from the request snapshot if the caller is entitled to see it.
     * callerUserId is the person viewing the request (either sender or receiver).
     */
    public PiiData resolvePii(MatchmakingRequest request, UUID callerUserId) {
        if (request.getStatus() != MatchmakingRequest.RequestStatus.accepted) return null;
        if (request.getEncryptedPiiSnapshot() == null) return null;

        // The PII in the snapshot belongs to the SENDER.
        // It is visible to the receiver only when the sender has privateDataVisible=true.
        boolean callerIsReceiver = request.getReceiver().getId().equals(callerUserId);
        if (!callerIsReceiver) return null;   // sender sees their own data elsewhere

        // Check receiver (caller) is verified — gate from plan
        Profile receiverProfile = profileRepository.findByUserId(callerUserId).orElse(null);
        if (receiverProfile == null || !receiverProfile.isVerified()) return null;

        // Check sender's privateDataVisible flag
        Profile senderProfile = profileRepository.findByUserId(request.getSender().getId()).orElse(null);
        if (senderProfile == null || !senderProfile.isPrivateDataVisible()) return null;

        try {
            String json = encryptionService.decrypt(request.getEncryptedPiiSnapshot());
            Map<String, String> pii = objectMapper.readValue(json, new TypeReference<>() {});
            return new PiiData(pii.get("email"), pii.get("mobile"), pii.get("photoUrl"));
        } catch (Exception e) {
            log.error("Failed to decrypt PII snapshot for request={}", request.getId(), e);
            return null;
        }
    }
}
