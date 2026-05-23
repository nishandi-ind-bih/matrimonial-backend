package com.platform.search.controller;

import com.platform.auth.service.RateLimitService;
import com.platform.search.dto.SearchRequest;
import com.platform.search.dto.SearchResponse;
import com.platform.search.service.ProfileSearchService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/search")
@RequiredArgsConstructor
public class SearchController {

    private final ProfileSearchService searchService;
    private final RateLimitService rateLimitService;

    /**
     * GET /api/search/profiles
     * All parameters are optional query params mapped via @ModelAttribute.
     * Rate limited: 60 requests/minute per user.
     */
    @GetMapping("/profiles")
    public ResponseEntity<SearchResponse> searchProfiles(
            @AuthenticationPrincipal UUID requesterId,
            @Valid @ModelAttribute SearchRequest req) {

        rateLimitService.checkSearchLimit(requesterId);
        return ResponseEntity.ok(searchService.search(requesterId, req));
    }
}
