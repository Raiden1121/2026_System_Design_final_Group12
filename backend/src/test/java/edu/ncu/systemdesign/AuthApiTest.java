package edu.ncu.systemdesign;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ncu.systemdesign.auth.MailGateway;
import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.auth.MemberRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt-secret=testing-only-secret-with-32-characters")
@AutoConfigureMockMvc
class AuthApiTest {
    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final Path UPLOAD_DIR = createUploadDirectory();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("app.upload-dir", UPLOAD_DIR::toString);
    }

    private static EmbeddedPostgres startPostgres() {
        try { return EmbeddedPostgres.builder().start(); }
        catch (IOException error) { throw new IllegalStateException(error); }
    }

    private static Path createUploadDirectory() {
        try { return Files.createTempDirectory("systemdesign-auth-uploads-"); }
        catch (IOException error) { throw new IllegalStateException(error); }
    }

    @AfterAll
    static void close() throws IOException {
        POSTGRES.close();
        try (var paths = Files.walk(UPLOAD_DIR)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try { Files.deleteIfExists(path); }
                catch (IOException error) { throw new IllegalStateException(error); }
            });
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired MemberRepository users;
    @MockitoBean MailGateway mail;

    @BeforeEach
    void resetData() {
        users.deleteAll();
        reset(mail);
    }

    private MvcResult postJson(String route, String body) throws Exception {
        return mvc.perform(post(route).contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
    }

    private JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    private String registeredAndVerified(String email, String studentId) throws Exception {
        MvcResult registration = postJson("/api/auth/register", json.writeValueAsString(
                java.util.Map.of("email", email, "password", "secret12", "name", "測試學生", "studentId", studentId)));
        assertThat(registration.getResponse().getStatus()).isEqualTo(201);
        var link = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(mail).sendVerification(eq(email), link.capture());
        String token = link.getValue().substring(link.getValue().indexOf("#verify-email=") + 14);
        assertThat(token).hasSize(64);
        assertThat(users.findByEmail(email).orElseThrow().getVerificationToken()).isNotEqualTo(token);
        assertThat(postJson("/api/auth/verify-email", "{\"token\":\"" + token + "\"}").getResponse().getStatus())
                .isEqualTo(200);
        return token;
    }

    @Test
    void registrationRequiresVerificationBeforeLoginAndReturnsExistingUserShape() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"x@example.invalid\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").exists());

        String email = "student@example.invalid";
        MvcResult registration = postJson("/api/auth/register", """
                {"email":"student@example.invalid","password":"secret12","name":"測試學生",
                 "studentId":"123456789","department":"資訊系","phone":"0912345678","gender":"female"}
                """);
        assertThat(registration.getResponse().getStatus()).isEqualTo(201);
        assertThat(body(registration).has("token")).isFalse();
        assertThat(users.findByEmail(email).orElseThrow().getPassword()).startsWith("$2");
        assertThat(postJson("/api/auth/login", "{\"email\":\"student@example.invalid\",\"password\":\"secret12\"}")
                .getResponse().getStatus()).isEqualTo(403);

        var link = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(mail).sendVerification(eq(email), link.capture());
        String token = link.getValue().substring(link.getValue().indexOf("#verify-email=") + 14);
        assertThat(postJson("/api/auth/verify-email", "{\"token\":\"" + token + "\"}").getResponse().getStatus())
                .isEqualTo(200);
        assertThat(postJson("/api/auth/verify-email", "{\"token\":\"" + token + "\"}").getResponse().getStatus())
                .isEqualTo(400);

        MvcResult login = postJson("/api/auth/login", "{\"email\":\"student@example.invalid\",\"password\":\"secret12\"}");
        assertThat(login.getResponse().getStatus()).isEqualTo(200);
        JsonNode response = body(login);
        assertThat(response.path("token").asText()).isNotBlank();
        assertThat(response.path("user").path("studentId").asText()).isEqualTo("123456789");
        assertThat(response.path("user").has("password")).isFalse();
        assertThat(postJson("/api/auth/login", "{\"email\":\"123456789\",\"password\":\"secret12\"}")
                .getResponse().getStatus()).isEqualTo(200);

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + response.path("token").asText()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.department").value("資訊系"));
        int id = response.path("user").path("id").asInt();
        mvc.perform(get("/api/auth/users/{id}", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("測試學生"))
                .andExpect(jsonPath("$.rating").value(4.8))
                .andExpect(jsonPath("$.reviewCount").value(12))
                .andExpect(jsonPath("$.email").doesNotExist());
    }

    @Test
    void resetPasswordChangesCredentialAndConsumesToken() throws Exception {
        registeredAndVerified("reset@example.invalid", "234567890");
        MvcResult unknown = postJson("/api/auth/forgot-password", "{\"email\":\"unknown@example.invalid\"}");
        MvcResult known = postJson("/api/auth/forgot-password", "{\"email\":\"reset@example.invalid\"}");
        assertThat(known.getResponse().getStatus()).isEqualTo(200);
        assertThat(body(known)).isEqualTo(body(unknown));
        var link = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(mail).sendPasswordReset(eq("reset@example.invalid"), link.capture());
        String token = link.getValue().substring(link.getValue().indexOf("#reset-password=") + 16);
        assertThat(users.findByEmail("reset@example.invalid").orElseThrow().getResetPasswordToken()).isNotEqualTo(token);
        assertThat(postJson("/api/auth/reset-password", "{\"token\":\"" + token
                + "\",\"newPassword\":\"newsecret12\"}").getResponse().getStatus()).isEqualTo(200);
        assertThat(postJson("/api/auth/reset-password", "{\"token\":\"" + token
                + "\",\"newPassword\":\"again123\"}").getResponse().getStatus()).isEqualTo(400);
        assertThat(postJson("/api/auth/login", "{\"email\":\"reset@example.invalid\",\"password\":\"secret12\"}")
                .getResponse().getStatus()).isEqualTo(400);
        assertThat(postJson("/api/auth/login", "{\"email\":\"reset@example.invalid\",\"password\":\"newsecret12\"}")
                .getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void profileUpdatePersistsFieldsAndAvatarAtPublicUploadPath() throws Exception {
        registeredAndVerified("profile@example.invalid", "345678901");
        String token = body(postJson("/api/auth/login", "{\"email\":\"profile@example.invalid\",\"password\":\"secret12\"}"))
                .path("token").asText();
        byte[] avatarBytes = ImageFixtures.png();
        MockMultipartFile avatar = new MockMultipartFile("avatar", "avatar.png", "image/png", avatarBytes);
        MvcResult update = mvc.perform(multipart(org.springframework.http.HttpMethod.PUT, "/api/auth/update")
                        .file(avatar).param("name", "新名字").param("department", "電機系")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("新名字")).andReturn();
        String path = body(update).path("avatar").asText();
        assertThat(path).startsWith("/uploads/");
        mvc.perform(get(path)).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().bytes(avatarBytes));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.department").value("電機系"))
                .andExpect(jsonPath("$.avatar").value(path));
    }

    @Test
    void duplicateIdentityAndExpiredResetTokenAreRejected() throws Exception {
        registeredAndVerified("duplicate@example.invalid", "456789012");
        assertThat(postJson("/api/auth/register", """
                {"email":"duplicate@example.invalid","password":"secret12","name":"另一人","studentId":"567890123"}
                """).getResponse().getStatus()).isEqualTo(400);
        assertThat(postJson("/api/auth/register", """
                {"email":"other@example.invalid","password":"secret12","name":"另一人","studentId":"456789012"}
                """).getResponse().getStatus()).isEqualTo(400);
        mvc.perform(get("/api/auth/users/999999")).andExpect(status().isNotFound());
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        postJson("/api/auth/forgot-password", "{\"email\":\"duplicate@example.invalid\"}");
        Member user = users.findByEmail("duplicate@example.invalid").orElseThrow();
        user.setResetPasswordExpires(java.time.Instant.now().minusSeconds(1));
        users.saveAndFlush(user);
        var link = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(mail).sendPasswordReset(eq("duplicate@example.invalid"), link.capture());
        String raw = link.getValue().substring(link.getValue().indexOf("#reset-password=") + 16);
        assertThat(postJson("/api/auth/reset-password", "{\"token\":\"" + raw
                + "\",\"newPassword\":\"newsecret12\"}").getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    void replacingAvatarDoesNotDeleteImageStillReferencedByAnotherUser() throws Exception {
        registeredAndVerified("owner@example.invalid", "111111111");
        String ownerToken = body(postJson("/api/auth/login",
                "{\"email\":\"owner@example.invalid\",\"password\":\"secret12\"}"))
                .path("token").asText();
        byte[] sharedImage = ImageFixtures.png();
        String sharedPath = body(mvc.perform(multipart(org.springframework.http.HttpMethod.PUT, "/api/auth/update")
                        .file(new MockMultipartFile("avatar", "shared.png", "image/png", sharedImage))
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk()).andReturn()).path("avatar").asText();

        MvcResult registration = postJson("/api/auth/register", json.writeValueAsString(java.util.Map.of(
                "email", "borrower@example.invalid", "password", "secret12", "name", "借用者",
                "studentId", "222222222", "avatar", sharedPath)));
        assertThat(registration.getResponse().getStatus()).isEqualTo(201);
        var link = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(mail).sendVerification(eq("borrower@example.invalid"), link.capture());
        String raw = link.getValue().substring(link.getValue().indexOf("#verify-email=") + 14);
        assertThat(postJson("/api/auth/verify-email", "{\"token\":\"" + raw + "\"}").getResponse().getStatus())
                .isEqualTo(200);
        String borrowerToken = body(postJson("/api/auth/login",
                "{\"email\":\"borrower@example.invalid\",\"password\":\"secret12\"}"))
                .path("token").asText();
        mvc.perform(multipart(org.springframework.http.HttpMethod.PUT, "/api/auth/update")
                        .file(new MockMultipartFile("avatar", "new.png", "image/png", ImageFixtures.png()))
                        .header("Authorization", "Bearer " + borrowerToken))
                .andExpect(status().isOk());
        mvc.perform(get(sharedPath)).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .bytes(sharedImage));
    }
}
