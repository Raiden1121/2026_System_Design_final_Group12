package edu.ncu.systemdesign.auth;

import edu.ncu.systemdesign.common.AppException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;

@RestController
@RequestMapping("/api/auth/portal")
public class PortalAuthController {
    private static final Logger LOG = LoggerFactory.getLogger(PortalAuthController.class);
    private static final String STATE_COOKIE = "portal_oauth_state";
    private final PortalOAuthClient portal;
    private final PortalAuthService auth;
    private final String frontendUrl;

    public PortalAuthController(PortalOAuthClient portal, PortalAuthService auth,
            @Value("${app.frontend-url}") String frontendUrl) {
        this.portal = portal;
        this.auth = auth;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
    }

    @GetMapping
    ResponseEntity<Void> begin(HttpServletRequest request) {
        String state = AuthService.randomToken();
        String url;
        try {
            url = portal.authorizationUrl(state);
        } catch (AppException unavailable) {
            return ResponseEntity.status(HttpStatus.FOUND)
                    .location(URI.create(frontendUrl + "/login?error=portal_unavailable")).build();
        }
        ResponseCookie cookie = ResponseCookie.from(STATE_COOKIE, state).httpOnly(true)
                .secure(request.isSecure()).sameSite("Lax").path("/api/auth/portal/callback")
                .maxAge(Duration.ofMinutes(5)).build();
        return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.SET_COOKIE, cookie.toString())
                .location(URI.create(url)).build();
    }

    @GetMapping("/callback")
    ResponseEntity<Void> callback(@RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @CookieValue(name = STATE_COOKIE, required = false) String expectedState,
            HttpServletRequest request) {
        ResponseCookie cleared = ResponseCookie.from(STATE_COOKIE, "").httpOnly(true)
                .secure(request.isSecure()).sameSite("Lax").path("/api/auth/portal/callback")
                .maxAge(Duration.ZERO).build();
        String location;
        if (AuthService.blank(code)) {
            location = frontendUrl + "/login?error=no_code";
        } else if (AuthService.blank(state) || AuthService.blank(expectedState)
                || !MessageDigest.isEqual(state.getBytes(StandardCharsets.UTF_8),
                        expectedState.getBytes(StandardCharsets.UTF_8))) {
            LOG.warn("Portal callback rejected: state cookie missing or mismatched");
            location = frontendUrl + "/login?error=auth_failed";
        } else {
            try {
                String token = auth.login(portal.exchange(code));
                location = frontendUrl + "/?token=" + token;
            } catch (RuntimeException error) {
                if (error instanceof RestClientResponseException response) {
                    LOG.warn("Portal API request failed with HTTP {}", response.getStatusCode().value());
                } else if (error instanceof AppException) {
                    LOG.warn("Portal account rejected: {}", error.getMessage());
                } else {
                    LOG.warn("Portal callback failed after state validation: {}",
                            error.getClass().getSimpleName());
                }
                location = frontendUrl + "/login?error=auth_failed";
            }
        }
        return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.SET_COOKIE, cleared.toString())
                .location(URI.create(location)).build();
    }
}
