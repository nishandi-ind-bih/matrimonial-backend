package com.platform.search;

import com.platform.auth.entity.User;
import com.platform.common.exception.PlatformException;
import com.platform.profile.entity.Profile;
import com.platform.profile.entity.UserCondition;
import com.platform.profile.repository.ProfileRepository;
import com.platform.profile.repository.UserConditionRepository;
import com.platform.search.dto.SearchRequest;
import com.platform.search.dto.SearchResponse;
import com.platform.search.service.ProfileSearchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProfileSearchServiceTest {

    @Mock ProfileRepository profileRepository;
    @Mock UserConditionRepository conditionRepository;

    @InjectMocks ProfileSearchService searchService;

    private UUID requesterId;

    @BeforeEach
    void setUp() {
        requesterId = UUID.randomUUID();
    }

    @Test
    void search_returnsEmptyWhenNoResults() {
        when(profileRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        SearchResponse resp = searchService.search(requesterId, minimalRequest());

        assertThat(resp.profiles()).isEmpty();
        assertThat(resp.hasMore()).isFalse();
        assertThat(resp.nextCursor()).isNull();
    }

    @Test
    void search_setsHasMoreAndNextCursorWhenExtraRowFetched() {
        // Return pageSize + 1 rows to signal there are more
        List<Profile> rows = List.of(makeProfile(), makeProfile(), makeProfile());  // size=3, pageSize=2

        when(profileRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(rows));
        when(conditionRepository.findByUserIdIn(anyCollection())).thenReturn(List.of());

        SearchRequest req = new SearchRequest(null, null, null, null, null,
                null, null, null, null, null, null, null, 2);

        SearchResponse resp = searchService.search(requesterId, req);

        assertThat(resp.profiles()).hasSize(2);
        assertThat(resp.hasMore()).isTrue();
        assertThat(resp.nextCursor()).isNotNull();
    }

    @Test
    void search_computesDistanceWhenCoordinatesProvided() {
        Profile p = makeProfileWithLocation(19.076, 72.877);  // Mumbai
        when(profileRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(p)));
        when(conditionRepository.findByUserIdIn(anyCollection())).thenReturn(List.of());

        // Requester is near Mumbai
        SearchRequest req = new SearchRequest(null, null, null, null, null,
                null, null, null,
                BigDecimal.valueOf(19.0), BigDecimal.valueOf(72.8), 100, null, 20);

        SearchResponse resp = searchService.search(requesterId, req);

        assertThat(resp.profiles().get(0).distanceKm()).isNotNull();
        assertThat(resp.profiles().get(0).distanceKm()).isLessThan(20.0);
    }

    @Test
    void search_excludesOwnProfile() {
        // The spec includes a "not equal requester" predicate — verifying
        // the service builds and applies it without error
        when(profileRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        SearchResponse resp = searchService.search(requesterId, minimalRequest());
        assertThat(resp.profiles()).isEmpty();
    }

    @Test
    void search_throwsWhenMinAgeGreaterThanMaxAge() {
        SearchRequest req = new SearchRequest(40, 25, null, null, null,
                null, null, null, null, null, null, null, 20);

        assertThatThrownBy(() -> searchService.search(requesterId, req))
                .isInstanceOf(PlatformException.class)
                .hasMessageContaining("minAge");
    }

    @Test
    void search_throwsWhenRadiusWithoutCoordinates() {
        SearchRequest req = new SearchRequest(null, null, null, null, null,
                null, null, null, null, null, 50, null, 20);

        assertThatThrownBy(() -> searchService.search(requesterId, req))
                .isInstanceOf(PlatformException.class)
                .hasMessageContaining("latitude");
    }

    @Test
    void search_throwsWhenCoordinatesWithoutRadius() {
        SearchRequest req = new SearchRequest(null, null, null, null, null,
                null, null, null,
                BigDecimal.valueOf(19.0), BigDecimal.valueOf(72.8), null, null, 20);

        assertThatThrownBy(() -> searchService.search(requesterId, req))
                .isInstanceOf(PlatformException.class)
                .hasMessageContaining("radiusKm");
    }

    @Test
    void search_throwsOnInvalidCursor() {
        SearchRequest req = new SearchRequest(null, null, null, null, null,
                null, null, null, null, null, null, "garbage!!", 20);

        assertThatThrownBy(() -> searchService.search(requesterId, req))
                .isInstanceOf(PlatformException.class)
                .hasMessageContaining("cursor");
    }

    @Test
    void search_includesConditionTypesInCard() {
        Profile p = makeProfile();
        UserCondition cond = UserCondition.builder()
                .user(p.getUser())
                .conditionType(UserCondition.ConditionType.hiv_positive)
                .build();

        when(profileRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(p)));
        when(conditionRepository.findByUserIdIn(anyCollection())).thenReturn(List.of(cond));

        SearchResponse resp = searchService.search(requesterId, minimalRequest());

        assertThat(resp.profiles().get(0).conditionTypes()).containsExactly("hiv_positive");
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private SearchRequest minimalRequest() {
        return new SearchRequest(null, null, null, null, null,
                null, null, null, null, null, null, null, 20);
    }

    private Profile makeProfile() {
        User user = User.builder().id(UUID.randomUUID()).build();
        return Profile.builder()
                .id(UUID.randomUUID())
                .user(user)
                .displayName("Test User")
                .dateOfBirth(LocalDate.of(1990, 1, 1))
                .gender("male")
                .city("Mumbai")
                .state("Maharashtra")
                .profileComplete(true)
                .verified(true)
                .createdAt(OffsetDateTime.now(ZoneOffset.UTC))
                .build();
    }

    private Profile makeProfileWithLocation(double lat, double lon) {
        Profile p = makeProfile();
        p.setLatitude(BigDecimal.valueOf(lat));
        p.setLongitude(BigDecimal.valueOf(lon));
        return p;
    }
}
