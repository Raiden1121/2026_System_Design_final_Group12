package edu.ncu.systemdesign;

import edu.ncu.systemdesign.common.AppException;
import edu.ncu.systemdesign.common.CurrentUser;
import edu.ncu.systemdesign.common.JwtService;
import edu.ncu.systemdesign.common.UploadStorage;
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
        String path = uploads.save(new MockMultipartFile("image", "picture.png", "image/png", new byte[] {1, 2, 3}));
        mvc.perform(get(path)).andExpect(status().isOk())
                .andExpect(content().bytes(new byte[] {1, 2, 3}));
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
