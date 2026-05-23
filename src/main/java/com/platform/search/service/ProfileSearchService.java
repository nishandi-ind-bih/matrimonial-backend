package com.platform.search.service;

import com.platform.common.exception.PlatformException;
import com.platform.profile.entity.Profile;
import com.platform.profile.entity.UserCondition;
import com.platform.profile.repository.ProfileRepository;
import com.platform.profile.repository.UserConditionRepository;
import com.platform.search.dto.SearchCursor;
import com.platform.search.dto.SearchRequest;
import com.platform.search.dto.SearchResponse;
import com.platform.search.dto.SearchResponse.ProfileCard;
import com.platform.search.specification.ProfileSpecification;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProfileSearchService {

    private final ProfileRepository profileRepository;
    private final UserConditionRepository conditionRepository;

    @Transactional(readOnly = true)
    public SearchResponse search(UUID requesterId, SearchRequest req) {
        validateAgeRange(req);

        Specification<Profile> spec = ProfileSpecification.fromRequest(req);

        // Exclude own profile from results
        spec = spec.and((root, query, cb) ->
                cb.notEqual(root.get("user").get("id"), requesterId));

        if (req.cursor() != null) {
            try {
                SearchCursor cursor = SearchCursor.decode(req.cursor());
                spec = spec.and(ProfileSpecification.afterCursor(cursor));
            } catch (IllegalArgumentException e) {
                throw PlatformException.badRequest("Invalid cursor");
            }
        }

        // Fetch one extra to know if there's a next page
        int pageSize = req.pageSize();
        PageRequest page = PageRequest.of(0, pageSize + 1,
                Sort.by(Sort.Direction.ASC, "createdAt", "id"));

        List<Profile> rows = profileRepository.findAll(spec, page).getContent();

        boolean hasMore = rows.size() > pageSize;
        List<Profile> pageRows = hasMore ? rows.subList(0, pageSize) : rows;

        // Batch-load conditions for all profiles in one query
        List<UUID> userIds = pageRows.stream()
                .map(p -> p.getUser().getId())
                .toList();

        Map<UUID, List<UserCondition>> conditionsByUser = userIds.isEmpty()
                ? Map.of()
                : conditionRepository.findByUserIdIn(userIds).stream()
                        .collect(Collectors.groupingBy(c -> c.getUser().getId()));

        List<ProfileCard> cards = pageRows.stream()
                .map(p -> toCard(p, conditionsByUser.getOrDefault(p.getUser().getId(), List.of()), req))
                .toList();

        String nextCursor = null;
        if (hasMore && !pageRows.isEmpty()) {
            Profile lastRow = pageRows.get(pageRows.size() - 1);
            nextCursor = new SearchCursor(lastRow.getId(), lastRow.getCreatedAt()).encode();
        }

        return new SearchResponse(cards, nextCursor, hasMore);
    }

    private ProfileCard toCard(Profile p, List<UserCondition> conditions, SearchRequest req) {
        int age = p.getDateOfBirth() != null
                ? Period.between(p.getDateOfBirth(), LocalDate.now()).getYears()
                : 0;

        Double distanceKm = null;
        if (req.latitude() != null && req.longitude() != null
                && p.getLatitude() != null && p.getLongitude() != null) {
            distanceKm = haversineKm(
                    req.latitude().doubleValue(), req.longitude().doubleValue(),
                    p.getLatitude().doubleValue(), p.getLongitude().doubleValue());
        }

        List<String> conditionTypes = conditions.stream()
                .map(c -> c.getConditionType().name())
                .toList();

        return new ProfileCard(
                p.getId().toString(),
                p.getDisplayName(),
                age,
                p.getGender(),
                p.getReligion(),
                p.getCaste(),
                p.getCity(),
                p.getState(),
                p.getBio(),
                p.isVerified(),
                conditionTypes,
                distanceKm
        );
    }

    private void validateAgeRange(SearchRequest req) {
        if (req.minAge() != null && req.maxAge() != null && req.minAge() > req.maxAge()) {
            throw PlatformException.badRequest("minAge cannot be greater than maxAge");
        }
        boolean hasLocation = req.latitude() != null || req.longitude() != null;
        if (hasLocation && req.radiusKm() == null) {
            throw PlatformException.badRequest("radiusKm is required when latitude/longitude are provided");
        }
        if (req.radiusKm() != null && !hasLocation) {
            throw PlatformException.badRequest("latitude and longitude are required when radiusKm is provided");
        }
    }

    /** Haversine formula — used for approximate display distance on the card. */
    private double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        final double R = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
