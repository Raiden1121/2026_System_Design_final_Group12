package edu.ncu.systemdesign;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.auth.MemberRepository;
import edu.ncu.systemdesign.common.JwtService;
import edu.ncu.systemdesign.favorite.FavoriteRepository;
import edu.ncu.systemdesign.notification.NotificationRepository;
import edu.ncu.systemdesign.product.Item;
import edu.ncu.systemdesign.product.ItemRepository;
import edu.ncu.systemdesign.report.ReportRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt-secret=testing-only-secret-with-32-characters")
@AutoConfigureMockMvc
class FavoriteReportApiTest {
    private static final EmbeddedPostgres POSTGRES = startPostgres();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
    }

    private static EmbeddedPostgres startPostgres() {
        try { return EmbeddedPostgres.builder().start(); }
        catch (IOException error) { throw new IllegalStateException(error); }
    }

    @AfterAll
    static void close() throws IOException { POSTGRES.close(); }

    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @Autowired ObjectMapper json;
    @Autowired MemberRepository users;
    @Autowired ItemRepository products;
    @Autowired FavoriteRepository favorites;
    @Autowired ReportRepository reports;
    @Autowired NotificationRepository notifications;

    @BeforeEach
    void clearData() {
        notifications.deleteAll();
        reports.deleteAll();
        favorites.deleteAll();
        products.deleteAll();
        users.deleteAll();
    }

    private Member user(String email) {
        Member user = new Member();
        user.setEmail(email);
        user.setName(email.startsWith("seller") ? "賣家" : "買家");
        user.setStudentId(email);
        user.setDepartment("資訊系");
        user.setPassword("unused");
        user.setVerified(true);
        return users.saveAndFlush(user);
    }

    private Item product(Member seller) {
        Item product = new Item();
        product.setSeller(seller);
        product.setTitle("二手書");
        product.setPrice(100);
        product.setDescription("測試用");
        product.setCategory("教科書/筆記");
        return products.saveAndFlush(product);
    }

    private String bearer(Member user) { return "Bearer " + jwt.issue(user.getId()); }

    @Test
    void favoriteRoutesUseDatabaseAndRejectDuplicateOrOwnProduct() throws Exception {
        Member seller = user("seller@example.invalid");
        Member buyer = user("buyer@example.invalid");
        int productId = product(seller).getId();
        mvc.perform(get("/api/favorites").header("Authorization", bearer(buyer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(post("/api/favorites/{id}", productId).header("Authorization", bearer(seller)))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/favorites/{id}", productId).header("Authorization", bearer(buyer)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.favorite.userId").value(buyer.getId()))
                .andExpect(jsonPath("$.favorite.productId").value(productId));
        mvc.perform(post("/api/favorites/{id}", productId).header("Authorization", bearer(buyer)))
                .andExpect(status().isBadRequest());
        assertThat(favorites.count()).isEqualTo(1);
        mvc.perform(get("/api/favorites/check/{id}", productId).header("Authorization", bearer(buyer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.isFavorited").value(true));
        mvc.perform(get("/api/favorites").header("Authorization", bearer(buyer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].seller.name").value("賣家"))
                .andExpect(jsonPath("$[0].id").value(productId));
        mvc.perform(get("/api/products")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].favoritesCount").value(1));
        mvc.perform(delete("/api/favorites/{id}", productId).header("Authorization", bearer(buyer)))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/favorites/{id}", productId).header("Authorization", bearer(buyer)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/favorites/check/{id}", productId).header("Authorization", bearer(buyer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.isFavorited").value(false));
    }

    @Test
    void unavailableProductsCannotBeFavorited() throws Exception {
        Member seller = user("seller@example.invalid");
        Member buyer = user("buyer@example.invalid");
        Item deleted = product(seller);
        deleted.setDeleted(true);
        products.saveAndFlush(deleted);
        mvc.perform(post("/api/favorites/{id}", deleted.getId()).header("Authorization", bearer(buyer)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("商品不存在"));
        mvc.perform(post("/api/favorites/{id}", 999999).header("Authorization", bearer(buyer)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("商品不存在"));
    }

    @Test
    void deletedFavoriteRemainsRemovableWithoutExposingProductDetail() throws Exception {
        Member seller = user("seller@example.invalid");
        Member buyer = user("buyer@example.invalid");
        int productId = product(seller).getId();
        mvc.perform(post("/api/favorites/{id}", productId).header("Authorization", bearer(buyer)))
                .andExpect(status().isCreated());
        mvc.perform(delete("/api/products/{id}", productId).header("Authorization", bearer(seller)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/products/{id}", productId)).andExpect(status().isNotFound());
        mvc.perform(get("/api/favorites").header("Authorization", bearer(buyer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(productId))
                .andExpect(jsonPath("$[0].deleted").value(true));
        mvc.perform(delete("/api/favorites/{id}", productId).header("Authorization", bearer(buyer)))
                .andExpect(status().isOk());
    }

    @Test
    void reportingOtherUsersProductPersistsReportAndSellerNotification() throws Exception {
        Member seller = user("seller@example.invalid");
        Member buyer = user("buyer@example.invalid");
        int productId = product(seller).getId();
        String payload = json.writeValueAsString(java.util.Map.of("productId", productId, "reason", "內容不符"));
        mvc.perform(post("/api/reports").header("Authorization", bearer(seller))
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/reports").header("Authorization", bearer(buyer))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"productId\":" + productId + "}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/reports").header("Authorization", bearer(buyer))
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.report.userId").value(buyer.getId()))
                .andExpect(jsonPath("$.report.productId").value(productId))
                .andExpect(jsonPath("$.report.reason").value("內容不符"));
        assertThat(reports.count()).isEqualTo(1);
        var notice = notifications.findByUserIdOrderByCreatedAtDesc(seller.getId()).get(0);
        assertThat(notice.getType()).isEqualTo("report");
        assertThat(notice.getContent()).contains("二手書").contains("內容不符");
        JsonNode data = json.readTree(notice.getData());
        assertThat(data.path("productId").asInt()).isEqualTo(productId);
        assertThat(data.path("reason").asText()).isEqualTo("內容不符");
    }
}
