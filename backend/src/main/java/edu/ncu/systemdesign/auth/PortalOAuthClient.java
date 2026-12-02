package edu.ncu.systemdesign.auth;

import edu.ncu.systemdesign.common.AppException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;

@Component
public class PortalOAuthClient {
    public record Profile(String chineseName, String studentId, String email) {}

    private final String clientId;
    private final String clientSecret;
    private final String redirectUri;
    private final String authorizationUrl;
    private final String tokenUrl;
    private final String userInfoUrl;
    private final RestClient http;
    private final ObjectMapper json;

    public PortalOAuthClient(@Value("${app.portal.client-id:}") String clientId,
            @Value("${app.portal.client-secret:}") String clientSecret,
            @Value("${app.portal.redirect-uri:}") String redirectUri,
            @Value("${app.portal.authorization-url}") String authorizationUrl,
            @Value("${app.portal.token-url}") String tokenUrl,
            @Value("${app.portal.user-info-url}") String userInfoUrl,
            ObjectMapper json) {
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.redirectUri = redirectUri;
        this.authorizationUrl = authorizationUrl;
        this.tokenUrl = tokenUrl;
        this.userInfoUrl = userInfoUrl;
        this.json = json;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(5000);
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    public void ensureConfigured() {
        if (clientId.isBlank() || clientSecret.isBlank() || redirectUri.isBlank()) {
            throw new AppException(HttpStatus.SERVICE_UNAVAILABLE, "Portal 登入尚未設定");
        }
    }

    public String authorizationUrl(String state) {
        ensureConfigured();
        return UriComponentsBuilder.fromUriString(authorizationUrl)
                .queryParam("client_id", clientId)
                .queryParam("response_type", "code")
                .queryParam("scope", "identifier chinese-name student-id email mobile-phone")
                .queryParam("redirect_uri", redirectUri)
                .queryParam("state", state)
                .build().encode().toUriString();
    }

    public Profile exchange(String code) {
        ensureConfigured();
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", redirectUri);
        String tokenBody = http.post().uri(tokenUrl).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON)
                .headers(headers -> headers.setBasicAuth(clientId, clientSecret))
                .body(form).retrieve().body(String.class);
        JsonNode token = parseJson(tokenBody);
        if (token.path("access_token").asText().isBlank()) {
            throw new IllegalStateException("Portal token response missing access_token");
        }
        String profileBody = http.get().uri(userInfoUrl)
                .accept(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.path("access_token").asText())
                .retrieve().body(String.class);
        JsonNode profile = parseJson(profileBody);
        return new Profile(profile.path("chineseName").asText(null),
                profile.path("studentId").asText(null), profile.path("email").asText(null));
    }

    private JsonNode parseJson(String body) {
        if (body == null || body.isBlank()) {
            throw new IllegalStateException("Portal response is empty");
        }
        try {
            return json.readTree(body);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Portal response is not valid JSON");
        }
    }
}
