package edu.ncu.systemdesign;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.auth.MemberRepository;
import edu.ncu.systemdesign.common.JwtService;
import edu.ncu.systemdesign.common.AppException;
import edu.ncu.systemdesign.notification.NotificationRepository;
import edu.ncu.systemdesign.product.Item;
import edu.ncu.systemdesign.product.ItemRepository;
import edu.ncu.systemdesign.rating.RatingRepository;
import edu.ncu.systemdesign.transaction.TransactionRepository;
import edu.ncu.systemdesign.transaction.TransactionService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt-secret=testing-only-secret-with-32-characters")
@AutoConfigureMockMvc
class TransactionRatingApiTest {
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

    @AfterAll static void close() throws IOException { POSTGRES.close(); }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JwtService jwt;
    @Autowired MemberRepository users;
    @Autowired ItemRepository products;
    @Autowired TransactionRepository transactions;
    @Autowired TransactionService transactionService;
    @Autowired RatingRepository ratings;
    @Autowired NotificationRepository notifications;

    @BeforeEach
    void clearData() {
        notifications.deleteAll();
        ratings.deleteAll();
        transactions.deleteAll();
        products.deleteAll();
        users.deleteAll();
    }

    private Member user(String name) {
        Member user = new Member();
        user.setEmail(name + "@example.invalid");
        user.setStudentId(name);
        user.setName(name);
        user.setPassword("unused");
        user.setVerified(true);
        return users.saveAndFlush(user);
    }

    private Item product(Member seller) {
        Item product = new Item();
        product.setSeller(seller);
        product.setTitle("測試課本");
        product.setPrice(200);
        product.setDescription("測試商品");
        product.setCategory("書籍");
        product.setCarbonSaved(2.5);
        return products.saveAndFlush(product);
    }

    private String bearer(Member user) { return "Bearer " + jwt.issue(user.getId()); }

    private int request(Member buyer, Item product) throws Exception {
        String body = mvc.perform(post("/api/transactions").header("Authorization", bearer(buyer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("pending"))
                .andExpect(jsonPath("$.product.title").value("測試課本"))
                .andExpect(jsonPath("$.buyer.name").value(buyer.getName()))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).path("id").asInt();
    }

    @Test
    void purchaseConfirmAndBothRatingsCompleteOneDatabaseTransaction() throws Exception {
        Member seller = user("seller");
        Member buyer = user("buyer");
        Item product = product(seller);
        mvc.perform(get("/api/transactions/carbon-stats"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalCarbonSaved").value(0.0));
        int id = request(buyer, product);

        String noticeBody = mvc.perform(get("/api/notifications").header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].type").value("purchase_request"))
                .andExpect(jsonPath("$[0].read").value(false))
                .andExpect(jsonPath("$[0].time").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        JsonNode purchaseData = json.readTree(json.readTree(noticeBody).get(0).path("data").asText());
        assertThat(purchaseData.path("transactionId").asInt()).isEqualTo(id);
        assertThat(purchaseData.path("productId").asInt()).isEqualTo(product.getId());

        mvc.perform(patch("/api/transactions/{id}/confirm", id).header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("confirmed"))
                .andExpect(jsonPath("$.buyer.name").value("buyer"))
                .andExpect(jsonPath("$.seller.name").value("seller"))
                .andExpect(jsonPath("$.product.carbonSaved").value(2.5));
        assertThat(products.findById(product.getId()).orElseThrow().getStatus()).isEqualTo("sold");
        mvc.perform(get("/api/transactions/carbon-stats"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalCarbonSaved").value(2.5));
        mvc.perform(get("/api/notifications").header("Authorization", bearer(buyer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].type").value("rate_prompt"));
        mvc.perform(get("/api/notifications").header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].type").value("rate_prompt"));

        mvc.perform(get("/api/transactions/{id}", id).header("Authorization", bearer(buyer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ratings.length()").value(0))
                .andExpect(jsonPath("$.product.seller.name").value("seller"));
        mvc.perform(post("/api/ratings").header("Authorization", bearer(buyer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transactionId\":" + id + ",\"score\":5,\"comment\":\"好賣家\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.ratedUserId").value(seller.getId()));
        mvc.perform(get("/api/transactions/{id}", id).header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("confirmed"))
                .andExpect(jsonPath("$.ratings.length()").value(1));
        mvc.perform(get("/api/ratings/transaction/{id}/status", id).header("Authorization", bearer(buyer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hasRated").value(true))
                .andExpect(jsonPath("$.rating.score").value(5));
        mvc.perform(get("/api/ratings/user/{id}", seller.getId()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.averageScore").value(5.0))
                .andExpect(jsonPath("$.totalRatings").value(1))
                .andExpect(jsonPath("$.ratings[0].rater.name").value("buyer"))
                .andExpect(jsonPath("$.ratings[0].transaction.product.title").value("測試課本"));

        mvc.perform(post("/api/ratings").header("Authorization", bearer(seller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transactionId\":" + id + ",\"score\":4}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.ratedUserId").value(buyer.getId()));
        mvc.perform(get("/api/transactions/{id}", id).header("Authorization", bearer(buyer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("completed"))
                .andExpect(jsonPath("$.ratings.length()").value(2));
        assertThat(ratings.count()).isEqualTo(2);
    }

    @Test
    void confirmingOneOfTwoRequestsCannotSellTheSameProductTwice() throws Exception {
        Member seller = user("seller");
        Member first = user("first");
        Member second = user("second");
        Item product = product(seller);
        int firstId = request(first, product);
        int secondId = request(second, product);
        mvc.perform(patch("/api/transactions/{id}/confirm", firstId).header("Authorization", bearer(seller)))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/transactions/{id}/confirm", secondId).header("Authorization", bearer(seller)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/transactions/{id}", secondId).header("Authorization", bearer(second)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("cancelled"));
        mvc.perform(get("/api/notifications").header("Authorization", bearer(second)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].type").value("purchase_cancelled"));
        mvc.perform(get("/api/transactions/carbon-stats"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalCarbonSaved").value(2.5));
    }

    @Test
    void confirmedProductCannotBeRelistedForAnotherSale() throws Exception {
        Member seller = user("seller");
        Member first = user("first");
        Member second = user("second");
        Item product = product(seller);
        int firstId = request(first, product);
        int secondId = request(second, product);
        mvc.perform(patch("/api/transactions/{id}/confirm", firstId)
                .header("Authorization", bearer(seller))).andExpect(status().isOk());

        mvc.perform(multipart(HttpMethod.PUT, "/api/products/{id}", product.getId())
                        .param("status", "active")
                        .header("Authorization", bearer(seller)))
                .andExpect(status().isBadRequest());
        assertThat(products.findById(product.getId()).orElseThrow().getStatus()).isEqualTo("sold");
        mvc.perform(post("/api/transactions").header("Authorization", bearer(second))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + "}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/transactions/{id}/confirm", secondId)
                .header("Authorization", bearer(seller))).andExpect(status().isBadRequest());
    }

    @Test
    void concurrentConfirmationsSerializeOnTheProductRow() throws Exception {
        Member seller = user("seller");
        Item product = product(seller);
        int firstId = request(user("first"), product);
        int secondId = request(user("second"), product);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> {
                start.await();
                try { transactionService.confirm(seller.getId(), firstId); return "confirmed"; }
                catch (AppException error) { return "rejected:" + error.getStatus().value(); }
            });
            var second = pool.submit(() -> {
                start.await();
                try { transactionService.confirm(seller.getId(), secondId); return "confirmed"; }
                catch (AppException error) { return "rejected:" + error.getStatus().value(); }
            });
            start.countDown();
            assertThat(java.util.List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("confirmed", "rejected:400");
        } finally {
            pool.shutdownNow();
        }
        assertThat(transactions.findByProductIdAndStatus(product.getId(), "confirmed")).hasSize(1);
        assertThat(transactions.findByProductIdAndStatus(product.getId(), "cancelled")).hasSize(1);
    }

    @Test
    void requestsAndRatingsRejectDuplicatesInvalidScoresAndUnauthorizedUsers() throws Exception {
        Member seller = user("seller");
        Member buyer = user("buyer");
        Member stranger = user("stranger");
        Item product = product(seller);
        mvc.perform(post("/api/transactions").header("Authorization", bearer(seller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + "}"))
                .andExpect(status().isBadRequest());
        int id = request(buyer, product);
        mvc.perform(post("/api/transactions").header("Authorization", bearer(buyer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + "}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/transactions/product/{id}/status", product.getId())
                        .header("Authorization", bearer(buyer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hasPendingRequest").value(true))
                .andExpect(jsonPath("$.transaction.id").value(id));
        mvc.perform(get("/api/transactions/product/{id}/status", product.getId())
                        .header("Authorization", bearer(stranger)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hasPendingRequest").value(false));
        mvc.perform(patch("/api/transactions/{id}/confirm", id).header("Authorization", bearer(stranger)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/transactions/{id}", id).header("Authorization", bearer(stranger)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/ratings").header("Authorization", bearer(buyer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transactionId\":" + id + ",\"score\":4}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/transactions/{id}/confirm", id).header("Authorization", bearer(seller)))
                .andExpect(status().isOk());
        mvc.perform(post("/api/transactions").header("Authorization", bearer(stranger))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + "}"))
                .andExpect(status().isBadRequest());
        for (int score : new int[] {0, 6}) {
            mvc.perform(post("/api/ratings").header("Authorization", bearer(buyer))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"transactionId\":" + id + ",\"score\":" + score + "}"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/ratings").header("Authorization", bearer(stranger))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transactionId\":" + id + ",\"score\":3}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/ratings/transaction/{id}/status", id)
                        .header("Authorization", bearer(stranger))).andExpect(status().isForbidden());
        mvc.perform(post("/api/ratings").header("Authorization", bearer(buyer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transactionId\":" + id + ",\"score\":5}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/ratings").header("Authorization", bearer(buyer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transactionId\":" + id + ",\"score\":2}"))
                .andExpect(status().isBadRequest());
        assertThat(transactions.findById(id).orElseThrow().getStatus()).isEqualTo("confirmed");
        assertThat(ratings.count()).isEqualTo(1);
    }

    @Test
    void buyerAndSellerCanCancelPendingRequestsWithoutChangingProductAvailability() throws Exception {
        Member seller = user("seller");
        Member buyer = user("buyer");
        Member stranger = user("stranger");
        Item product = product(seller);
        int buyerCancelled = request(buyer, product);
        mvc.perform(patch("/api/transactions/{id}/cancel", buyerCancelled)
                        .header("Authorization", bearer(stranger))).andExpect(status().isForbidden());
        mvc.perform(patch("/api/transactions/{id}/cancel", buyerCancelled)
                        .header("Authorization", bearer(buyer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("cancelled"));
        mvc.perform(patch("/api/transactions/{id}/confirm", buyerCancelled)
                        .header("Authorization", bearer(seller))).andExpect(status().isBadRequest());
        int sellerCancelled = request(buyer, product);
        mvc.perform(patch("/api/transactions/{id}/cancel", sellerCancelled)
                        .header("Authorization", bearer(seller))).andExpect(status().isOk());
        mvc.perform(get("/api/notifications").header("Authorization", bearer(buyer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].type").value("purchase_cancelled"));
        assertThat(products.findById(product.getId()).orElseThrow().getStatus()).isEqualTo("active");
    }

    @Test
    void notificationRoutesApplyOwnershipAndReadDeleteOperations() throws Exception {
        Member seller = user("seller");
        Member buyer = user("buyer");
        Item product = product(seller);
        int transactionId = request(buyer, product);
        String body = mvc.perform(get("/api/notifications").header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        int noticeId = json.readTree(body).get(0).path("id").asInt();
        mvc.perform(put("/api/notifications/{id}/read", noticeId)
                        .header("Authorization", bearer(buyer))).andExpect(status().isNotFound());
        mvc.perform(delete("/api/notifications/{id}", noticeId)
                        .header("Authorization", bearer(buyer))).andExpect(status().isNotFound());
        mvc.perform(put("/api/notifications/{id}/read", noticeId)
                        .header("Authorization", bearer(seller))).andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        mvc.perform(get("/api/notifications").header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].read").value(true));
        mvc.perform(delete("/api/notifications/read/all").header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(seller.getId())).isEmpty();
        mvc.perform(patch("/api/transactions/{id}/confirm", transactionId)
                        .header("Authorization", bearer(seller))).andExpect(status().isOk());
        mvc.perform(put("/api/notifications/read-all").header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        mvc.perform(get("/api/notifications").header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].read").value(true));
        int nextId = notifications.findByUserIdOrderByCreatedAtDesc(seller.getId()).get(0).getId();
        mvc.perform(delete("/api/notifications/{id}", nextId)
                        .header("Authorization", bearer(seller))).andExpect(status().isOk());
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(seller.getId())).isEmpty();
    }
}
