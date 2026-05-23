package com.platform.auth.controller;

import com.platform.auth.dto.OAuthUserInfo;
import com.platform.auth.service.OAuthService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth/oauth")
@RequiredArgsConstructor
public class OAuthController {

    private final OAuthService oauthService;

    /**
     * Spring Security handles the OAuth PKCE flow and redirects here after successful authentication.
     * We extract the user info from the OAuth2User principal and proceed with our auth logic.
     */
    @GetMapping("/callback/{provider}")
    public ResponseEntity<Map<String, Object>> callback(
            @PathVariable String provider,
            @AuthenticationPrincipal OAuth2User oAuth2User,
            HttpServletRequest request) {

        String providerId = oAuth2User.getAttribute("sub") != null
                ? oAuth2User.getAttribute("sub")
                : oAuth2User.getAttribute("id");     // Facebook uses "id"
        String email = oAuth2User.getAttribute("email");

        OAuthUserInfo userInfo = new OAuthUserInfo(provider, providerId, email);
        OAuthService.OAuthCallbackResult result = oauthService.handleCallback(userInfo, request);

        return ResponseEntity.ok(Map.of(
                "userId", result.userId(),
                "mobileRegistered", result.mobileRegistered(),
                "accountStatus", result.accountStatus()
        ));
    }
}
