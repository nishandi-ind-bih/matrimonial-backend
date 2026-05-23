package com.platform.profile;

import com.platform.auth.entity.User;
import com.platform.auth.repository.UserRepository;
import com.platform.common.aws.S3Service;
import com.platform.common.encryption.EncryptionService;
import com.platform.common.exception.PlatformException;
import com.platform.profile.dto.ProfileRequest;
import com.platform.profile.dto.ProfileResponse;
import com.platform.profile.entity.Profile;
import com.platform.profile.entity.UserCondition;
import com.platform.profile.repository.ProfileRepository;
import com.platform.profile.repository.UserConditionRepository;
import com.platform.profile.service.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProfileServiceTest {

    @Mock ProfileRepository profileRepository;
    @Mock UserConditionRepository conditionRepository;
    @Mock UserRepository userRepository;
    @Mock EncryptionService encryptionService;
    @Mock S3Service s3Service;

    @InjectMocks
    ProfileService profileService;

    private UUID userId;
    private User user;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        user = User.builder().id(userId).accountStatus(User.AccountStatus.active).build();
    }

    @Test
    void createOrUpdate_createsNewProfile() {
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(profileRepository.findByUserId(userId)).thenReturn(Optional.empty());
        when(profileRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(conditionRepository.findByUserId(userId)).thenReturn(List.of());

        ProfileRequest req = new ProfileRequest(
                "Test User", LocalDate.of(1990, 1, 1), "male",
                "Hindu", "General", "Mumbai", "Maharashtra", "India",
                null, null, "Bio text", List.of()
        );

        ProfileResponse resp = profileService.createOrUpdate(userId, req);

        assertThat(resp.displayName()).isEqualTo("Test User");
        assertThat(resp.city()).isEqualTo("Mumbai");
        assertThat(resp.profileComplete()).isTrue();
        verify(profileRepository).save(any(Profile.class));
    }

    @Test
    void createOrUpdate_setsProfileCompleteOnlyWhenRequiredFieldsPresent() {
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(profileRepository.findByUserId(userId)).thenReturn(Optional.empty());
        when(profileRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(conditionRepository.findByUserId(userId)).thenReturn(List.of());

        // Missing state — profile should NOT be complete
        ProfileRequest req = new ProfileRequest(
                "Test User", LocalDate.of(1990, 1, 1), "male",
                null, null, "Mumbai", null, "India",
                null, null, null, List.of()
        );

        ProfileResponse resp = profileService.createOrUpdate(userId, req);
        assertThat(resp.profileComplete()).isFalse();
    }

    @Test
    void getPublicProfile_throwsWhenProfileNotComplete() {
        Profile incomplete = Profile.builder().user(user).profileComplete(false).build();
        when(profileRepository.findByUserId(userId)).thenReturn(Optional.of(incomplete));

        assertThatThrownBy(() -> profileService.getPublicProfile(UUID.randomUUID(), userId))
                .isInstanceOf(PlatformException.class);
    }

    @Test
    void getPublicProfile_doesNotExposePhoto() {
        Profile profile = Profile.builder()
                .user(user)
                .displayName("Test")
                .dateOfBirth(LocalDate.of(1990, 1, 1))
                .gender("male")
                .city("Mumbai")
                .state("Maharashtra")
                .profileComplete(true)
                .encryptedPhotoUrl("some-encrypted-bytes".getBytes())
                .build();
        when(profileRepository.findByUserId(userId)).thenReturn(Optional.of(profile));
        when(conditionRepository.findByUserId(userId)).thenReturn(List.of());

        ProfileResponse resp = profileService.getPublicProfile(UUID.randomUUID(), userId);
        assertThat(resp.photoUrl()).isNull();
        verify(encryptionService, never()).decrypt(any());
    }

    @Test
    void confirmPhotoUpload_deletesOldPhotoFromS3() {
        Profile profile = Profile.builder()
                .user(user)
                .encryptedPhotoUrl("old-encrypted".getBytes())
                .build();
        when(profileRepository.findByUserId(userId)).thenReturn(Optional.of(profile));
        when(encryptionService.decrypt(any())).thenReturn("old-object-key");
        when(encryptionService.encrypt(anyString())).thenReturn("new-encrypted".getBytes());
        when(profileRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        profileService.confirmPhotoUpload(userId, "new-object-key");

        verify(s3Service).deleteObject("old-object-key");
        verify(profileRepository).save(any(Profile.class));
    }

    @Test
    void updatePrivacyVisibility_togglesFlag() {
        Profile profile = Profile.builder().user(user).privateDataVisible(true).build();
        when(profileRepository.findByUserId(userId)).thenReturn(Optional.of(profile));
        when(profileRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        profileService.updatePrivacyVisibility(userId, false);

        verify(profileRepository).save(argThat(p -> !((Profile) p).isPrivateDataVisible()));
    }
}
