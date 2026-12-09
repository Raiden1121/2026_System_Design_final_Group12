package edu.ncu.systemdesign;

import edu.ncu.systemdesign.common.AppException;
import edu.ncu.systemdesign.common.CurrentUser;
import edu.ncu.systemdesign.common.JwtService;
import edu.ncu.systemdesign.common.UploadStorage;
import edu.ncu.systemdesign.auth.MemberRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt-secret=testing-only-secret-with-32-characters")
@AutoConfigureMockMvc
@Import(CommonInfrastructureTest.ProbeController.class)
class CommonInfrastructureTest {
    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final Path UPLOAD_DIR = createUploadDirectory();

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("app.upload-dir", UPLOAD_DIR::toString);
    }

    private static Path createUploadDirectory() {
        try {
            return Files.createTempDirectory("systemdesign-upload-test-");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static EmbeddedPostgres startPostgres() {
        try {
            return EmbeddedPostgres.builder().start();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterAll
    static void stopPostgres() throws IOException {
        POSTGRES.close();
        try (var paths = Files.walk(UPLOAD_DIR)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try { Files.deleteIfExists(path); } catch (IOException e) { throw new IllegalStateException(e); }
            });
        }
    }

    @Autowired MockMvc mvc;
    @Autowired JwtService jwtService;
    @Autowired UploadStorage uploads;
    @Autowired MemberRepository users;

    @Test
    void bearerTokenExposesUserIdAndRejectsMissingOrInvalidTokens() throws Exception {
        mvc.perform(get("/api/_test/whoami"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/_test/whoami").header("Authorization", "Bearer invalid"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/_test/whoami").header("Authorization", "Bearer " + jwtService.issue(42)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(42));
    }

    @Test
    void developmentOriginCanPreflightApiRequest() throws Exception {
        mvc.perform(options("/api/_test/whoami")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }

    @Test
    void applicationErrorsUseMessageJson() throws Exception {
        mvc.perform(get("/api/_test/error").header("Authorization", "Bearer " + jwtService.issue(42)))
                .andExpect(status().isConflict())
                .andExpect(content().json("{\"message\":\"duplicate\"}"));
    }

    @Test
    void uploadedImageIsReadableAtTheExistingPublicPath() throws Exception {
        byte[] image = ImageFixtures.png();
        String path = uploads.save(new MockMultipartFile("image", "picture.png", "image/png", image));
        mvc.perform(get(path)).andExpect(status().isOk())
                .andExpect(content().bytes(image));
    }

    @Test
    void missingMailAndPortalSettingsReturnClearServiceErrors() throws Exception {
        mvc.perform(post("/api/auth/register").contentType("application/json").content("""
                {"email":"unavailable@example.invalid","password":"secret12","name":"無郵件","studentId":"555555555"}
                """))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("郵件服務尚未設定"));
        mvc.perform(post("/api/auth/forgot-password").contentType("application/json")
                        .content("{\"email\":\"missing@example.invalid\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("郵件服務尚未設定"));
        mvc.perform(get("/api/auth/portal"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "http://localhost:5173/login?error=portal_unavailable"));
        org.assertj.core.api.Assertions.assertThat(users.findByEmail("unavailable@example.invalid")).isEmpty();
    }

    @Test
    void authEndpointsLimitRepeatedRequestsPerIpWithoutLimitingOtherIps() throws Exception {
        for (int attempt = 0; attempt < 300; attempt++) {
            mvc.perform(post("/api/auth/login").with(request -> {
                        request.setRemoteAddr("198.51.100.37");
                        return request;
                    }).contentType("application/json").content("{\"email\":\"\",\"password\":\"\"}"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/auth/login").with(request -> {
                    request.setRemoteAddr("198.51.100.37");
                    return request;
                }).contentType("application/json").content("{\"email\":\"\",\"password\":\"\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("登入嘗試次數過多，為保護帳戶安全，請稍後再試。"));
        mvc.perform(post("/api/auth/login").with(request -> {
                    request.setRemoteAddr("198.51.100.38");
                    return request;
                }).contentType("application/json").content("{\"email\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void allAnonymousAuthPostRoutesShareTheSameRateLimit() throws Exception {
        String ip = "198.51.100.39";
        for (int attempt = 0; attempt < 298; attempt++) {
            mvc.perform(post("/api/auth/login").with(request -> {
                        request.setRemoteAddr(ip);
                        return request;
                    }).contentType("application/json").content("{\"email\":\"\",\"password\":\"\"}"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/auth/forgot-password").with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                }).contentType("application/json").content("{\"email\":\"\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/reset-password").with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                }).contentType("application/json").content("{\"token\":\"\",\"newPassword\":\"\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/verify-email").with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                }).contentType("application/json").content("{\"token\":\"\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @RestController
    static class ProbeController {
        private final CurrentUser currentUser;

        ProbeController(CurrentUser currentUser) {
            this.currentUser = currentUser;
        }

        @GetMapping("/api/_test/whoami")
        Map<String, Integer> whoAmI() {
            return Map.of("id", currentUser.id());
        }

        @GetMapping("/api/_test/error")
        void fail() {
            throw new AppException(HttpStatus.CONFLICT, "duplicate");
        }
    }
}
