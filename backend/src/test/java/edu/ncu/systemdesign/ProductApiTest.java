package edu.ncu.systemdesign;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ncu.systemdesign.auth.User;
import edu.ncu.systemdesign.auth.UserRepository;
import edu.ncu.systemdesign.common.JwtService;
import edu.ncu.systemdesign.favorite.FavoriteRepository;
import edu.ncu.systemdesign.notification.NotificationRepository;
import edu.ncu.systemdesign.product.ProductRepository;
import edu.ncu.systemdesign.report.ReportRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt-secret=testing-only-secret-with-32-characters")
@AutoConfigureMockMvc
class ProductApiTest {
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
        try { return Files.createTempDirectory("systemdesign-product-uploads-"); }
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
    @Autowired JwtService jwt;
    @Autowired UserRepository users;
    @Autowired ProductRepository products;
    @Autowired FavoriteRepository favorites;
    @Autowired ReportRepository reports;
    @Autowired NotificationRepository notifications;

    @BeforeEach
    void clearData() throws IOException {
        notifications.deleteAll();
        reports.deleteAll();
        favorites.deleteAll();
        products.deleteAll();
        users.deleteAll();
        try (var paths = Files.list(UPLOAD_DIR)) {
            for (Path path : paths.toList()) Files.delete(path);
        }
    }

    private User user(String email, String name) {
        User user = new User();
        user.setEmail(email);
        user.setName(name);
        user.setStudentId(email);
        user.setDepartment("資訊工程學系");
        user.setPassword("unused-in-api-tests");
        user.setVerified(true);
        return users.saveAndFlush(user);
    }

    private String bearer(User user) { return "Bearer " + jwt.issue(user.getId()); }

    private JsonNode body(MvcResult result) throws IOException {
        return json.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode create(User seller, String title, MockMultipartFile... images) throws Exception {
        var request = multipart("/api/products");
        request.param("title", title).param("price", "250")
                .param("description", "完好的二手課本").param("category", "教科書/筆記")
                .param("condition", "九成新").param("deliveryMethod", "面交")
                .param("location", "校園").param("negotiable", "true")
                .header("Authorization", bearer(seller));
        for (MockMultipartFile image : images) request.file(image);
        return body(mvc.perform(request).andExpect(status().isCreated()).andReturn());
    }

    @Test
    void productsComeFromDatabaseWithSellerShapeAndPublicImages() throws Exception {
        User seller = user("seller@example.invalid", "賣家");
        User other = user("other@example.invalid", "其他賣家");
        JsonNode first = create(seller, "資料庫課本", new MockMultipartFile(
                "images", "book.heic", "image/heic", new byte[] {1, 2, 3}));
        JsonNode second = create(other, "另一件商品");
        int id = first.path("id").asInt();
        assertThat(first.path("sellerId").asInt()).isEqualTo(seller.getId());
        assertThat(first.path("images").isTextual()).isTrue();
        String image = json.readTree(first.path("images").asText()).get(0).asText();
        assertThat(image).startsWith("/uploads/").endsWith(".heic");
        mvc.perform(get(image)).andExpect(status().isOk()).andExpect(content().bytes(new byte[] {1, 2, 3}));
        mvc.perform(get("/api/products/{id}", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.seller.name").value("賣家"))
                .andExpect(jsonPath("$.seller.department").value("資訊工程學系"))
                .andExpect(jsonPath("$.images").isString());
        mvc.perform(get("/api/products")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(second.path("id").asInt()))
                .andExpect(jsonPath("$[0].favoritesCount").value(0))
                .andExpect(jsonPath("$[1].id").value(id));
        mvc.perform(get("/api/products").param("sellerId", seller.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(id));
        mvc.perform(get("/api/products").param("excludeUserId", seller.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(second.path("id").asInt()));
        mvc.perform(get("/api/products/my").header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(id));
    }

    @Test
    void onlySellerCanEditReserveAndSoftDelete() throws Exception {
        User seller = user("seller@example.invalid", "賣家");
        User buyer = user("buyer@example.invalid", "買家");
        int id = create(seller, "舊標題").path("id").asInt();
        mvc.perform(multipart(HttpMethod.PUT, "/api/products/{id}", id)
                        .param("title", "越權修改").header("Authorization", bearer(buyer)))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/products/{id}/reserve", id).header("Authorization", bearer(buyer)))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/products/{id}", id).header("Authorization", bearer(buyer)))
                .andExpect(status().isForbidden());
        mvc.perform(multipart(HttpMethod.PUT, "/api/products/{id}", id)
                        .param("title", "新標題").param("price", "300")
                        .header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("新標題"))
                .andExpect(jsonPath("$.price").value(300));
        mvc.perform(patch("/api/products/{id}/reserve", id).header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reserved").value(true));
        mvc.perform(delete("/api/products/{id}", id).header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.message").value("Product deleted"));
        mvc.perform(get("/api/products/{id}", id)).andExpect(status().isNotFound());
        mvc.perform(get("/api/products")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        assertThat(products.findById(id).orElseThrow().isDeleted()).isTrue();
    }

    @Test
    void soldCleanupOnlyAffectsOwnSoldProducts() throws Exception {
        User seller = user("seller@example.invalid", "賣家");
        User other = user("other@example.invalid", "其他賣家");
        int soldId = create(seller, "已售").path("id").asInt();
        int activeId = create(seller, "仍在賣").path("id").asInt();
        int otherId = create(other, "別人的已售").path("id").asInt();
        for (int id : new int[] {soldId, otherId}) {
            User owner = id == soldId ? seller : other;
            mvc.perform(multipart(HttpMethod.PUT, "/api/products/{id}", id).param("status", "sold")
                            .header("Authorization", bearer(owner))).andExpect(status().isOk());
        }
        mvc.perform(get("/api/products/my").header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/products").param("sellerId", seller.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(activeId));
        mvc.perform(delete("/api/products/sold/all").header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.count").value(1));
        assertThat(products.findById(soldId).orElseThrow().isDeleted()).isTrue();
        assertThat(products.findById(activeId).orElseThrow().isDeleted()).isFalse();
        assertThat(products.findById(otherId).orElseThrow().isDeleted()).isFalse();
    }

    @Test
    void imageOrderRetainsOwnedOldImagesAndCleansFailedUploads() throws Exception {
        User seller = user("seller@example.invalid", "賣家");
        JsonNode created = create(seller, "有圖商品",
                new MockMultipartFile("images", "a.png", "image/png", new byte[] {1}),
                new MockMultipartFile("images", "b.heif", "image/heif", new byte[] {2}));
        int id = created.path("id").asInt();
        JsonNode oldImages = json.readTree(created.path("images").asText());
        String retained = oldImages.get(1).asText();
        String order = json.writeValueAsString(new String[] {"new-token-0", retained});
        MvcResult update = mvc.perform(multipart(HttpMethod.PUT, "/api/products/{id}", id)
                        .file(new MockMultipartFile("images", "c.webp", "image/webp", new byte[] {3}))
                        .param("existingImages", json.writeValueAsString(new String[] {retained}))
                        .param("imageOrder", order).header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andReturn();
        JsonNode finalImages = json.readTree(body(update).path("images").asText());
        assertThat(finalImages).hasSize(2);
        assertThat(finalImages.get(0).asText()).endsWith(".webp");
        assertThat(finalImages.get(1).asText()).isEqualTo(retained);
        mvc.perform(get(finalImages.get(0).asText())).andExpect(status().isOk())
                .andExpect(content().bytes(new byte[] {3}));

        long before;
        try (var files = Files.list(UPLOAD_DIR)) { before = files.count(); }
        mvc.perform(multipart(HttpMethod.PUT, "/api/products/{id}", id)
                        .file(new MockMultipartFile("images", "good.png", "image/png", new byte[] {4}))
                        .file(new MockMultipartFile("images", "bad.txt", "text/plain", new byte[] {5}))
                        .param("imageOrder", "[\"new-token-0\",\"new-token-1\"]")
                        .header("Authorization", bearer(seller)))
                .andExpect(status().isUnsupportedMediaType());
        try (var files = Files.list(UPLOAD_DIR)) { assertThat(files.count()).isEqualTo(before); }
        assertThat(products.findById(id).orElseThrow().getImages()).isEqualTo(body(update).path("images").asText());

        mvc.perform(multipart(HttpMethod.PUT, "/api/products/{id}", id)
                        .file(new MockMultipartFile("images", "too-big.png", "image/png", new byte[10 * 1024 * 1024 + 1]))
                        .header("Authorization", bearer(seller)))
                .andExpect(status().isPayloadTooLarge());
    }

    @Test
    void moreThanFiveImagesAndUnownedImagePathsAreRejected() throws Exception {
        User seller = user("seller@example.invalid", "賣家");
        var request = multipart("/api/products");
        request.param("title", "太多圖").param("price", "100")
                .param("description", "說明").param("category", "其他")
                .header("Authorization", bearer(seller));
        for (int i = 0; i < 6; i++) {
            request.file(new MockMultipartFile("images", i + ".png", "image/png", new byte[] {1}));
        }
        mvc.perform(request).andExpect(status().isBadRequest());
        assertThat(products.count()).isZero();
        int id = create(seller, "正常商品").path("id").asInt();
        mvc.perform(multipart(HttpMethod.PUT, "/api/products/{id}", id)
                        .param("existingImages", "[\"/uploads/another-user.png\"]")
                        .header("Authorization", bearer(seller)))
                .andExpect(status().isBadRequest());
    }
}
