package edu.ncu.systemdesign;

import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import edu.ncu.systemdesign.auth.MemberRepository;
import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.common.JwtService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt-secret=testing-only-secret-with-32-characters")
@AutoConfigureMockMvc
class PortalApiTest {
    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final HttpServer PORTAL = startPortal();
    private static final AtomicReference<String> TOKEN_AUTH = new AtomicReference<>();
    private static final AtomicReference<String> TOKEN_ACCEPT = new AtomicReference<>();
    private static final AtomicReference<String> TOKEN_FORM = new AtomicReference<>();
    private static final AtomicReference<String> USER_AUTH = new AtomicReference<>();
    private static final AtomicReference<String> TOKEN_CONTENT_TYPE = new AtomicReference<>("application/json");
    private static final AtomicReference<String> USER_CONTENT_TYPE = new AtomicReference<>("application/json");

    private static EmbeddedPostgres startPostgres() {
        try { return EmbeddedPostgres.builder().start(); }
        catch (IOException error) { throw new IllegalStateException(error); }
    }

    private static HttpServer startPortal() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/oauth2/token", exchange -> {
                TOKEN_AUTH.set(exchange.getRequestHeaders().getFirst("Authorization"));
                TOKEN_ACCEPT.set(exchange.getRequestHeaders().getFirst("Accept"));
                TOKEN_FORM.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                String result = "{\"access_token\":\"test-access-token\",\"token_type\":\"Bearer\"}";
                exchange.getResponseHeaders().add("Content-Type", TOKEN_CONTENT_TYPE.get());
                exchange.sendResponseHeaders(200, result.getBytes(StandardCharsets.UTF_8).length);
                exchange.getResponseBody().write(result.getBytes(StandardCharsets.UTF_8));
                exchange.close();
            });
            server.createContext("/apis/oauth/v1/info", exchange -> {
                USER_AUTH.set(exchange.getRequestHeaders().getFirst("Authorization"));
                String result = "{\"identifier\":\"portal-456\",\"chineseName\":\"入口學生\","
                        + "\"studentId\":\"987654321\",\"email\":\"portal@example.invalid\","
                        + "\"mobilePhone\":\"0912345678\"}";
                exchange.getResponseHeaders().add("Content-Type", USER_CONTENT_TYPE.get());
                exchange.sendResponseHeaders(200, result.getBytes(StandardCharsets.UTF_8).length);
                exchange.getResponseBody().write(result.getBytes(StandardCharsets.UTF_8));
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException error) { throw new IllegalStateException(error); }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        String base = "http://127.0.0.1:" + PORTAL.getAddress().getPort();
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("app.portal.client-id", () -> "portal-client");
        registry.add("app.portal.client-secret", () -> "portal-secret");
        registry.add("app.portal.redirect-uri", () -> "http://localhost:8080/api/auth/portal/callback");
        registry.add("app.portal.authorization-url", () -> base + "/oauth2/authorization");
        registry.add("app.portal.token-url", () -> base + "/oauth2/token");
        registry.add("app.portal.user-info-url", () -> base + "/apis/oauth/v1/info");
    }

    @AfterAll
    static void close() throws IOException {
        PORTAL.stop(0);
        POSTGRES.close();
    }

    @Autowired MockMvc mvc;
    @Autowired MemberRepository users;
    @Autowired JwtService jwt;
    @Autowired PasswordEncoder passwords;

    @BeforeEach
    void resetData() {
        users.deleteAll();
        TOKEN_AUTH.set(null);
        TOKEN_ACCEPT.set(null);
        TOKEN_FORM.set(null);
        USER_AUTH.set(null);
        TOKEN_CONTENT_TYPE.set("application/json");
        USER_CONTENT_TYPE.set("application/json");
    }

    private String parameter(String url, String key) {
        String query = URI.create(url).getRawQuery();
        for (String pair : query.split("&")) {
            String[] parts = pair.split("=", 2);
            if (parts[0].equals(key)) return URLDecoder.decode(parts[1], StandardCharsets.UTF_8);
        }
        throw new AssertionError("Missing URL parameter " + key);
    }

    @Test
    void authorizationCodeUsesProviderAndCreatesVerifiedLocalUser() throws Exception {
        MvcResult start = mvc.perform(get("/api/auth/portal")).andExpect(status().isFound()).andReturn();
        String authorizationUrl = start.getResponse().getHeader("Location");
        assertThat(authorizationUrl).contains("/oauth2/authorization?");
        assertThat(parameter(authorizationUrl, "scope")).isEqualTo("identifier chinese-name student-id email mobile-phone");
        assertThat(parameter(authorizationUrl, "client_id")).isEqualTo("portal-client");
        String state = parameter(authorizationUrl, "state");
        String cookie = start.getResponse().getHeader("Set-Cookie");
        assertThat(cookie).contains("portal_oauth_state=").contains("HttpOnly").contains("SameSite=Lax");

        MvcResult callback = mvc.perform(get("/api/auth/portal/callback")
                        .param("code", "good-code").param("state", state)
                        .cookie(start.getResponse().getCookie("portal_oauth_state")))
                .andExpect(status().isFound()).andReturn();
        String location = callback.getResponse().getHeader("Location");
        assertThat(location).startsWith("http://localhost:5173/?token=");
        String localToken = parameter(location, "token");
        int userId = ((Number) jwt.decoder().decode(localToken).getClaim("id")).intValue();
        assertThat(users.findById(userId).orElseThrow().isVerified()).isTrue();
        assertThat(users.findById(userId).orElseThrow().getStudentId()).isEqualTo("987654321");
        assertThat(TOKEN_AUTH.get()).isEqualTo("Basic " + Base64.getEncoder().encodeToString(
                "portal-client:portal-secret".getBytes(StandardCharsets.UTF_8)));
        assertThat(TOKEN_ACCEPT.get()).contains("application/json");
        assertThat(TOKEN_FORM.get()).contains("grant_type=authorization_code").contains("code=good-code")
                .contains("redirect_uri=http%3A%2F%2Flocalhost%3A8080%2Fapi%2Fauth%2Fportal%2Fcallback");
        assertThat(USER_AUTH.get()).isEqualTo("Bearer test-access-token");
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + localToken))
                .andExpect(status().isOk());
    }

    @Test
    void acceptsJsonPayloadsWhenPortalLabelsThemAsPlainText() throws Exception {
        TOKEN_CONTENT_TYPE.set("text/plain; charset=UTF-8");
        USER_CONTENT_TYPE.set("text/plain; charset=UTF-8");

        MvcResult start = mvc.perform(get("/api/auth/portal")).andExpect(status().isFound()).andReturn();
        String state = parameter(start.getResponse().getHeader("Location"), "state");
        MvcResult callback = mvc.perform(get("/api/auth/portal/callback")
                        .param("code", "good-code").param("state", state)
                        .cookie(start.getResponse().getCookie("portal_oauth_state")))
                .andExpect(status().isFound()).andReturn();

        assertThat(callback.getResponse().getHeader("Location"))
                .startsWith("http://localhost:5173/?token=");
        assertThat(users.findByStudentId("987654321")).isPresent();
    }

    @Test
    void missingCodeOrMismatchedStateNeverContactsProvider() throws Exception {
        MvcResult missing = mvc.perform(get("/api/auth/portal/callback"))
                .andExpect(status().isFound()).andReturn();
        assertThat(missing.getResponse().getHeader("Location"))
                .isEqualTo("http://localhost:5173/login?error=no_code");
        MvcResult invalid = mvc.perform(get("/api/auth/portal/callback")
                        .param("code", "good-code").param("state", "attacker-state")
                        .cookie(new Cookie("portal_oauth_state", "another-state")))
                .andExpect(status().isFound()).andReturn();
        assertThat(invalid.getResponse().getHeader("Location"))
                .isEqualTo("http://localhost:5173/login?error=auth_failed");
        assertThat(TOKEN_AUTH.get()).isNull();
        assertThat(users.count()).isZero();
    }

    @Test
    void portalIdentityDoesNotTakeOverAConflictingLocalAccount() throws Exception {
        Member existing = new Member();
        existing.setEmail("attacker@example.invalid");
        existing.setStudentId("987654321");
        existing.setName("既有帳號");
        existing.setPassword("unusable-password");
        existing.setVerified(true);
        users.saveAndFlush(existing);

        MvcResult start = mvc.perform(get("/api/auth/portal")).andExpect(status().isFound()).andReturn();
        String state = parameter(start.getResponse().getHeader("Location"), "state");
        MvcResult callback = mvc.perform(get("/api/auth/portal/callback")
                        .param("code", "good-code").param("state", state)
                        .cookie(start.getResponse().getCookie("portal_oauth_state")))
                .andExpect(status().isFound()).andReturn();
        assertThat(callback.getResponse().getHeader("Location"))
                .isEqualTo("http://localhost:5173/login?error=auth_failed");
        assertThat(users.count()).isEqualTo(1);
        assertThat(users.findById(existing.getId()).orElseThrow().getName()).isEqualTo("既有帳號");
    }

    @Test
    void portalVerificationInvalidatesPasswordFromUnverifiedPreRegistration() throws Exception {
        Member existing = new Member();
        existing.setEmail("portal@example.invalid");
        existing.setStudentId("987654321");
        existing.setName("預先註冊");
        existing.setPassword(passwords.encode("attacker-known-password"));
        existing.setVerified(false);
        users.saveAndFlush(existing);

        MvcResult start = mvc.perform(get("/api/auth/portal")).andExpect(status().isFound()).andReturn();
        String state = parameter(start.getResponse().getHeader("Location"), "state");
        MvcResult callback = mvc.perform(get("/api/auth/portal/callback")
                        .param("code", "good-code").param("state", state)
                        .cookie(start.getResponse().getCookie("portal_oauth_state")))
                .andExpect(status().isFound()).andReturn();
        assertThat(callback.getResponse().getHeader("Location"))
                .startsWith("http://localhost:5173/?token=");
        Member linked = users.findById(existing.getId()).orElseThrow();
        assertThat(linked.isVerified()).isTrue();
        assertThat(passwords.matches("attacker-known-password", linked.getPassword())).isFalse();
        assertThat(users.count()).isEqualTo(1);
    }
}
