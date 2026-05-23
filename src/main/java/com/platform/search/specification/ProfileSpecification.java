package com.platform.search.specification;

import com.platform.profile.entity.Profile;
import com.platform.search.dto.SearchCursor;
import com.platform.search.dto.SearchRequest;
import jakarta.persistence.criteria.*;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class ProfileSpecification {

    private ProfileSpecification() {}

    /**
     * Builds the full WHERE clause from a SearchRequest.
     * All predicates are ANDed together.
     * Age is converted to a date-of-birth range so the DOB index is used.
     * PostGIS radius search uses a native function expression — Hibernate passes it through as-is.
     */
    public static Specification<Profile> fromRequest(SearchRequest req) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // Only search complete, verified profiles
            predicates.add(cb.isTrue(root.get("profileComplete")));
            predicates.add(cb.isTrue(root.get("verified")));

            // Age → DOB range (minAge means born before, maxAge means born after)
            if (req.minAge() != null) {
                predicates.add(cb.lessThanOrEqualTo(
                        root.get("dateOfBirth"),
                        LocalDate.now().minusYears(req.minAge())
                ));
            }
            if (req.maxAge() != null) {
                predicates.add(cb.greaterThanOrEqualTo(
                        root.get("dateOfBirth"),
                        LocalDate.now().minusYears(req.maxAge() + 1L).plusDays(1)
                ));
            }

            if (hasText(req.gender())) {
                predicates.add(cb.equal(cb.lower(root.get("gender")), req.gender().toLowerCase()));
            }
            if (hasText(req.religion())) {
                predicates.add(cb.equal(cb.lower(root.get("religion")), req.religion().toLowerCase()));
            }
            if (hasText(req.caste())) {
                predicates.add(cb.equal(cb.lower(root.get("caste")), req.caste().toLowerCase()));
            }
            if (hasText(req.state())) {
                predicates.add(cb.equal(cb.lower(root.get("state")), req.state().toLowerCase()));
            }
            if (hasText(req.city())) {
                predicates.add(cb.equal(cb.lower(root.get("city")), req.city().toLowerCase()));
            }

            // PostGIS radius — ST_DWithin(ST_MakePoint(lon, lat), ST_MakePoint(?, ?), ? * 1000)
            if (req.latitude() != null && req.longitude() != null && req.radiusKm() != null) {
                Expression<Boolean> withinRadius = cb.function(
                        "ST_DWithin",
                        Boolean.class,
                        cb.function("ST_MakePoint", Object.class,
                                root.get("longitude"), root.get("latitude")),
                        cb.function("ST_MakePoint", Object.class,
                                cb.literal(req.longitude()), cb.literal(req.latitude())),
                        cb.literal((double) req.radiusKm() * 1000)
                );
                predicates.add(cb.isTrue(withinRadius));
            }

            // Condition type filter — subquery into user_conditions
            if (hasText(req.conditionType())) {
                Subquery<Long> conditionSub = query.subquery(Long.class);
                Root<com.platform.profile.entity.UserCondition> condRoot =
                        conditionSub.from(com.platform.profile.entity.UserCondition.class);
                conditionSub.select(cb.literal(1L))
                        .where(
                                cb.equal(condRoot.get("user"), root.get("user")),
                                cb.equal(
                                        cb.lower(condRoot.get("conditionType").as(String.class)),
                                        req.conditionType().toLowerCase()
                                )
                        );
                predicates.add(cb.exists(conditionSub));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    /**
     * Keyset pagination predicate: fetch rows after the cursor position.
     * Uses (created_at, id) as the stable sort key — both are indexed.
     */
    public static Specification<Profile> afterCursor(SearchCursor cursor) {
        return (root, query, cb) -> cb.or(
                cb.greaterThan(root.get("createdAt"), cursor.createdAt()),
                cb.and(
                        cb.equal(root.get("createdAt"), cursor.createdAt()),
                        cb.greaterThan(root.get("id").as(String.class),
                                cursor.profileId().toString())
                )
        );
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
