package com.platform.profile.service;

import com.platform.auth.entity.User;
import com.platform.auth.repository.UserRepository;
import com.platform.common.aws.S3Service;
import com.platform.common.encryption.EncryptionService;
import com.platform.common.exception.PlatformException;
import com.platform.profile.dto.PhotoUploadResponse;
import com.platform.profile.dto.ProfileRequest;
import com.platform.profile.dto.ProfileResponse;
import com.platform.profile.entity.Profile;
import com.platform.profile.entity.UserCondition;
import com.platform.profile.repository.ProfileRepository;
import com.platform.profile.repository.UserConditionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProfileService {

    private final ProfileRepository profileRepository;
    private final UserConditionRepository conditionRepository;
    private final UserRepository userRepository;
    private final EncryptionService encryptionService;
    private final S3Service s3Service;

    @Transactional
    public ProfileResponse createOrUpdate(UUID userId, ProfileRequest req) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> PlatformException.notFound("User not found"));

        Profile profile = profileRepository.findByUserId(userId)
                .orElseGet(() -> Profile.builder().user(user).build());

        applyRequest(profile, req);
        profile.setProfileComplete(isComplete(profile));
        profileRepository.save(profile);

        saveConditions(user, req.conditions());

        List<UserCondition> conditions = conditionRepository.findByUserId(userId);
        return toResponse(profile, conditions, true);
    }

    @Transactional(readOnly = true)
    public ProfileResponse getOwnProfile(UUID userId) {
        Profile profile = profileRepository.findByUserId(userId)
                .orElseThrow(() -> PlatformException.notFound("Profile not found"));
        List<UserCondition> conditions = conditionRepository.findByUserId(userId);
        return toResponse(profile, conditions, true);
    }

    @Transactional(readOnly = true)
    public ProfileResponse getPublicProfile(UUID requesterId, UUID targetUserId) {
        Profile profile = profileRepository.findByUserId(targetUserId)
                .orElseThrow(() -> PlatformException.notFound("Profile not found"));

        if (!profile.isProfileComplete()) {
            throw PlatformException.notFound("Profile not found");
        }

        List<UserCondition> conditions = conditionRepository.findByUserId(targetUserId);
        // Photo is only exposed when PII is visible — for public view it's always hidden
        return toResponse(profile, conditions, false);
    }

    @Transactional
    public PhotoUploadResponse generatePhotoUploadUrl(UUID userId, String contentType) {
        validatePhotoContentType(contentType);
        S3Service.PresignResult result = s3Service.generatePhotoUploadUrl(userId, contentType);
        return new PhotoUploadResponse(result.presignedUrl(), result.objectKey());
    }

    @Transactional
    public void confirmPhotoUpload(UUID userId, String objectKey) {
        Profile profile = profileRepository.findByUserId(userId)
                .orElseThrow(() -> PlatformException.notFound("Profile not found"));

        // Delete previous photo from S3 if present
        if (profile.getEncryptedPhotoUrl() != null) {
            String oldKey = encryptionService.decrypt(profile.getEncryptedPhotoUrl());
            s3Service.deleteObject(oldKey);
        }

        profile.setEncryptedPhotoUrl(encryptionService.encrypt(objectKey));
        profileRepository.save(profile);
    }

    @Transactional
    public void updatePrivacyVisibility(UUID userId, boolean privateDataVisible) {
        Profile profile = profileRepository.findByUserId(userId)
                .orElseThrow(() -> PlatformException.notFound("Profile not found"));
        profile.setPrivateDataVisible(privateDataVisible);
        profileRepository.save(profile);
    }

    private void applyRequest(Profile profile, ProfileRequest req) {
        profile.setDisplayName(req.displayName());
        profile.setDateOfBirth(req.dateOfBirth());
        profile.setGender(req.gender());
        profile.setReligion(req.religion());
        profile.setCaste(req.caste());
        profile.setCity(req.city());
        profile.setState(req.state());
        profile.setCountry(req.country() != null ? req.country() : "India");
        profile.setLatitude(req.latitude());
        profile.setLongitude(req.longitude());
        profile.setBio(req.bio());
    }

    @Transactional
    protected void saveConditions(User user, List<ProfileRequest.ConditionRequest> conditionRequests) {
        if (conditionRequests == null || conditionRequests.isEmpty()) return;

        conditionRepository.deleteByUserId(user.getId());

        List<UserCondition> conditions = conditionRequests.stream()
                .map(cr -> UserCondition.builder()
                        .user(user)
                        .conditionType(UserCondition.ConditionType.valueOf(cr.conditionType()))
                        .encryptedDetail(cr.detail() != null ? encryptionService.encrypt(cr.detail()) : null)
                        .build())
                .toList();
        conditionRepository.saveAll(conditions);
    }

    private boolean isComplete(Profile p) {
        return p.getDisplayName() != null
                && p.getDateOfBirth() != null
                && p.getGender() != null
                && p.getCity() != null
                && p.getState() != null;
    }

    private void validatePhotoContentType(String contentType) {
        if (!List.of("image/jpeg", "image/png", "image/webp").contains(contentType)) {
            throw PlatformException.badRequest("Unsupported photo type. Use JPEG, PNG, or WebP.");
        }
    }

    public ProfileResponse toResponse(Profile profile, List<UserCondition> conditions, boolean includePhoto) {
        String photoUrl = null;
        if (includePhoto && profile.getEncryptedPhotoUrl() != null) {
            photoUrl = encryptionService.decrypt(profile.getEncryptedPhotoUrl());
        }

        List<ProfileResponse.ConditionResponse> conditionResponses = conditions.stream()
                .map(c -> new ProfileResponse.ConditionResponse(
                        c.getId(),
                        c.getConditionType().name(),
                        c.isVerified(),
                        c.getSelfDeclaredAt()))
                .toList();

        int age = profile.getDateOfBirth() != null
                ? Period.between(profile.getDateOfBirth(), LocalDate.now()).getYears()
                : 0;

        return new ProfileResponse(
                profile.getId(),
                profile.getUser().getId(),
                profile.getDisplayName(),
                profile.getDateOfBirth(),
                age,
                profile.getGender(),
                profile.getReligion(),
                profile.getCaste(),
                profile.getCity(),
                profile.getState(),
                profile.getCountry(),
                profile.getLatitude(),
                profile.getLongitude(),
                profile.getBio(),
                profile.isProfileComplete(),
                profile.isVerified(),
                profile.isPrivateDataVisible(),
                photoUrl,
                conditionResponses,
                profile.getCreatedAt(),
                profile.getUpdatedAt()
        );
    }
}
