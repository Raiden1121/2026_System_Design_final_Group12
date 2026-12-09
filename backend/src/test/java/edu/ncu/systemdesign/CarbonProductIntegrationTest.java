package edu.ncu.systemdesign;

import com.sun.net.httpserver.HttpServer;
import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.auth.MemberRepository;
import edu.ncu.systemdesign.carbon.CarbonEstimationService;
import edu.ncu.systemdesign.common.JwtService;
import edu.ncu.systemdesign.product.Item;
import edu.ncu.systemdesign.product.ItemRepository;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.jdbc.core.JdbcTemplate;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import javax.imageio.ImageIO;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt-secret=testing-only-secret-with-32-characters")
@AutoConfigureMockMvc
class CarbonProductIntegrationTest {
    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final Path UPLOAD_DIR = createUploadDirectory();
    private static final CountDownLatch DELAY_ENTERED = new CountDownLatch(1);
    private static final CountDownLatch DELAY_RELEASE = new CountDownLatch(1);
    private static final CountDownLatch FAILURE_REQUEST = new CountDownLatch(1);
    private static final CountDownLatch EDIT_DELAY_ENTERED = new CountDownLatch(1);
    private static final CountDownLatch EDIT_DELAY_RELEASE = new CountDownLatch(1);
    private static final CountDownLatch EDIT_FAILURE_REQUEST = new CountDownLatch(1);
    private static final AtomicInteger GEMINI_REQUESTS = new AtomicInteger();
    private static final AtomicReference<String> LAST_GEMINI_REQUEST = new AtomicReference<>("");
    private static final HttpServer GEMINI = startGemini();

    private static EmbeddedPostgres startPostgres() {
        try { return EmbeddedPostgres.builder().start(); }
        catch (IOException error) { throw new IllegalStateException(error); }
    }

    private static Path createUploadDirectory() {
        try { return Files.createTempDirectory("systemdesign-carbon-uploads-"); }
        catch (IOException error) { throw new IllegalStateException(error); }
    }

    private static HttpServer startGemini() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/generate", exchange -> {
                String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                GEMINI_REQUESTS.incrementAndGet();
                LAST_GEMINI_REQUEST.set(request);
                boolean fail = request.contains("估算失敗");
                if (fail) {
                    FAILURE_REQUEST.countDown();
                    EDIT_FAILURE_REQUEST.countDown();
                }
                if (request.contains("延遲估算")) {
                    DELAY_ENTERED.countDown();
                    try { DELAY_RELEASE.await(10, TimeUnit.SECONDS); }
                    catch (InterruptedException error) { Thread.currentThread().interrupt(); }
                }
                if (request.contains("延遲編輯估算")) {
                    EDIT_DELAY_ENTERED.countDown();
                    try { EDIT_DELAY_RELEASE.await(10, TimeUnit.SECONDS); }
                    catch (InterruptedException error) { Thread.currentThread().interrupt(); }
                }
                String estimate = "{\"carbonSaved\":0.5313}";
                String escapedEstimate = estimate.replace("\\", "\\\\").replace("\"", "\\\"");
                byte[] body = (fail ? "{\"error\":\"unavailable\"}"
                        : "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\""
                                + escapedEstimate + "\"}]}}]}")
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(fail ? 503 : 200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException error) { throw new IllegalStateException(error); }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("app.upload-dir", UPLOAD_DIR::toString);
        registry.add("app.carbon.gemini-api-key", () -> "synthetic-test-key");
        registry.add("app.carbon.gemini-endpoint",
                () -> "http://127.0.0.1:" + GEMINI.getAddress().getPort() + "/generate");
    }

    @AfterAll
    static void close() throws IOException {
        GEMINI.stop(0);
        POSTGRES.close();
        try (var files = Files.walk(UPLOAD_DIR)) {
            files.sorted(Comparator.reverseOrder()).forEach(path -> {
                try { Files.deleteIfExists(path); }
                catch (IOException error) { throw new IllegalStateException(error); }
            });
        }
    }

    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @Autowired MemberRepository users;
    @Autowired ItemRepository products;
    @Autowired CarbonEstimationService carbon;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void clearData() throws IOException {
        GEMINI_REQUESTS.set(0);
        LAST_GEMINI_REQUEST.set("");
        jdbc.update("delete from ratings");
        jdbc.update("delete from transactions");
        jdbc.update("delete from favorites");
        jdbc.update("delete from reports");
        jdbc.update("delete from notifications");
        jdbc.update("delete from products");
        jdbc.update("delete from users");
        try (var files = Files.list(UPLOAD_DIR)) {
            for (Path file : files.toList()) Files.delete(file);
        }
    }

    @Test
    void successfulAndFailedEstimatesDoNotDelayOrBreakProductCreation() throws Exception {
        Member seller = new Member();
        seller.setName("碳測試賣家");
        seller.setEmail("carbon-seller@example.invalid");
        seller.setStudentId("carbon-seller");
        seller.setPassword("unused");
        seller.setVerified(true);
        seller = users.saveAndFlush(seller);
        String bearer = "Bearer " + jwt.issue(seller.getId());

        var successfulListing = multipart("/api/products");
        successfulListing.file(testImage());
        successfulListing.param("title", "二手天然氣設備").param("price", "100")
                .param("description", "正常").param("category", "設備").header("Authorization", bearer);
        int successfulId = jsonId(mvc.perform(successfulListing)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.carbonSaved").value(0.0))
                .andExpect(jsonPath("$.carbonEstimationStatus").value("waiting"))
                .andReturn().getResponse().getContentAsString());
        awaitCarbon(successfulId, 0.5313);
        mvc.perform(get("/api/products/{id}", successfulId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.carbonSaved").value(0.5313))
                .andExpect(jsonPath("$.carbonEstimationStatus").value("succeeded"));
        mvc.perform(get("/api/transactions/carbon-stats")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCarbonSaved").value(0.0));

        Member buyer = new Member();
        buyer.setName("碳測試買家");
        buyer.setEmail("carbon-buyer@example.invalid");
        buyer.setStudentId("carbon-buyer");
        buyer.setPassword("unused");
        buyer.setVerified(true);
        buyer = users.saveAndFlush(buyer);
        int transactionId = jsonId(mvc.perform(post("/api/transactions")
                        .header("Authorization", "Bearer " + jwt.issue(buyer.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + successfulId + "}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        mvc.perform(get("/api/transactions/carbon-stats")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCarbonSaved").value(0.0));
        mvc.perform(patch("/api/transactions/{id}/confirm", transactionId)
                        .header("Authorization", bearer))
                .andExpect(status().isOk());
        mvc.perform(get("/api/transactions/carbon-stats")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCarbonSaved").value(0.5313));

        var failedListing = multipart("/api/products");
        failedListing.file(testImage());
        failedListing.param("title", "估算失敗商品").param("price", "100")
                .param("description", "正常").param("category", "設備").header("Authorization", bearer);
        int failedId = jsonId(mvc.perform(failedListing)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(FAILURE_REQUEST.await(2, TimeUnit.SECONDS)).isTrue();
        awaitStatus(failedId, "failed");
        assertThat(products.findById(failedId).orElseThrow().getCarbonSaved()).isZero();
        assertThat(products.findById(failedId).orElseThrow().getStatus()).isEqualTo("active");
    }

    @Test
    void productCreationReturnsWhileGeminiIsStillWaiting() throws Exception {
        Member seller = new Member();
        seller.setName("延遲估算賣家");
        seller.setEmail("carbon-delay@example.invalid");
        seller.setStudentId("carbon-delay");
        seller.setPassword("unused");
        seller.setVerified(true);
        seller = users.saveAndFlush(seller);
        String bearer = "Bearer " + jwt.issue(seller.getId());
        MockMultipartFile image = testImage();

        var caller = Executors.newSingleThreadExecutor();
        try {
            var creation = caller.submit(() -> {
                var listing = multipart("/api/products");
                listing.file(image);
                listing.param("title", "延遲估算商品").param("price", "100")
                        .param("description", "正常").param("category", "設備")
                        .header("Authorization", bearer);
                return mvc.perform(listing).andExpect(status().isCreated())
                        .andExpect(jsonPath("$.carbonEstimationStatus").value("waiting"))
                        .andReturn().getResponse().getContentAsString();
            });
            try {
                int id = jsonId(creation.get(2, TimeUnit.SECONDS));
                assertThat(DELAY_ENTERED.await(2, TimeUnit.SECONDS)).isTrue();
                assertThat(products.findById(id).orElseThrow().getCarbonSaved()).isZero();

                Member buyer = new Member();
                buyer.setName("延遲估算買家");
                buyer.setEmail("carbon-delay-buyer@example.invalid");
                buyer.setStudentId("carbon-delay-buyer");
                buyer.setPassword("unused");
                buyer.setVerified(true);
                buyer = users.saveAndFlush(buyer);
                int transactionId = jsonId(mvc.perform(post("/api/transactions")
                                .header("Authorization", "Bearer " + jwt.issue(buyer.getId()))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"productId\":" + id + "}"))
                        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
                mvc.perform(patch("/api/transactions/{id}/confirm", transactionId)
                                .header("Authorization", bearer)).andExpect(status().isOk());
                assertThat(products.findById(id).orElseThrow().getStatus()).isEqualTo("sold");
                assertThat(products.findById(id).orElseThrow().getCarbonEstimationStatus()).isEqualTo("waiting");

                DELAY_RELEASE.countDown();
                awaitCarbon(id, 0.5313);
                assertThat(products.findById(id).orElseThrow().getStatus()).isEqualTo("sold");
            } finally {
                DELAY_RELEASE.countDown();
            }
        } finally {
            caller.shutdownNow();
        }
    }

    @Test
    void editingCarbonInputsRecalculatesAndUnrelatedEditsDoNot() throws Exception {
        Member seller = seller("carbon-edit");
        String bearer = "Bearer " + jwt.issue(seller.getId());
        int id = createListing(seller, "舊商品名稱", "一般商品說明", "設備", "全新");
        awaitCarbon(id, 0.5313);
        int originalRequestCount = GEMINI_REQUESTS.get();

        mvc.perform(multipart(HttpMethod.PUT, "/api/products/{id}", id)
                        .param("title", "舊商品名稱")
                        .header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.carbonSaved").value(0.5313))
                .andExpect(jsonPath("$.carbonEstimationStatus").value("succeeded"));
        assertThat(GEMINI_REQUESTS.get()).isEqualTo(originalRequestCount);

        MvcResult edit = mvc.perform(multipart(HttpMethod.PUT, "/api/products/{id}", id)
                        .param("title", "延遲編輯估算的新名稱")
                        .param("condition", "九成新")
                        .header("Authorization", bearer))
                .andExpect(status().isOk()).andReturn();
        try {
            assertThat(EDIT_DELAY_ENTERED.await(2, TimeUnit.SECONDS)).isTrue();
            com.fasterxml.jackson.databind.JsonNode response = new com.fasterxml.jackson.databind.ObjectMapper()
                    .readTree(edit.getResponse().getContentAsString());
            assertThat(response.path("carbonSaved").asDouble()).isZero();
            assertThat(response.path("carbonEstimationStatus").asText()).isEqualTo("waiting");
            assertThat(GEMINI_REQUESTS.get()).isEqualTo(originalRequestCount + 1);
            assertThat(LAST_GEMINI_REQUEST.get()).contains("延遲編輯估算的新名稱")
                    .contains("九成新");
        } finally {
            EDIT_DELAY_RELEASE.countDown();
        }
        awaitCarbon(id, 0.5313);

        mvc.perform(multipart(HttpMethod.PUT, "/api/products/{id}", id)
                        .param("price", "350")
                        .header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.carbonSaved").value(0.5313))
                .andExpect(jsonPath("$.carbonEstimationStatus").value("succeeded"));
        assertThat(GEMINI_REQUESTS.get()).isEqualTo(originalRequestCount + 1);

        mvc.perform(multipart(HttpMethod.PUT, "/api/products/{id}", id)
                        .param("description", "估算失敗")
                        .header("Authorization", bearer))
                .andExpect(status().isOk());
        assertThat(EDIT_FAILURE_REQUEST.await(2, TimeUnit.SECONDS)).isTrue();
        awaitStatus(id, "failed");
        assertThat(products.findById(id).orElseThrow().getCarbonSaved()).isZero();
        assertThat(products.findById(id).orElseThrow().getStatus()).isEqualTo("active");
    }

    @Test
    void delayedResultForOldProductInputsCannotOverwriteNewerEdit() throws Exception {
        Member seller = seller("carbon-stale");
        int id = createListing(seller, "原始名稱", "原始說明", "設備", "全新");
        awaitCarbon(id, 0.5313);

        Item oldSnapshot = products.findById(id).orElseThrow();
        jdbc.update("update products set title = ?, carbon_saved = 0, carbon_estimation_status = 'waiting' where id = ?",
                "更新後名稱", id);

        carbon.applyEstimationResult(oldSnapshot, 9.99);

        var persisted = jdbc.queryForMap("select title, carbon_saved, carbon_estimation_status from products where id = ?", id);
        assertThat(persisted.get("title")).isEqualTo("更新後名稱");
        assertThat(((Number) persisted.get("carbon_saved")).doubleValue()).isZero();
        assertThat(persisted.get("carbon_estimation_status")).isEqualTo("waiting");
    }

    private Member seller(String studentId) {
        Member seller = new Member();
        seller.setName("碳重算賣家");
        seller.setEmail(studentId + "@example.invalid");
        seller.setStudentId(studentId);
        seller.setPassword("unused");
        seller.setVerified(true);
        return users.saveAndFlush(seller);
    }

    private int createListing(Member seller, String title, String description, String category, String condition)
            throws Exception {
        var listing = multipart("/api/products");
        listing.file(testImage());
        listing.param("title", title).param("price", "350")
                .param("description", description).param("category", category)
                .param("condition", condition).header("Authorization", "Bearer " + jwt.issue(seller.getId()));
        return jsonId(mvc.perform(listing).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
    }

    private int jsonId(String body) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper().readTree(body).path("id").asInt();
    }

    private MockMultipartFile testImage() throws IOException {
        BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return new MockMultipartFile("images", "item.png", "image/png", output.toByteArray());
    }

    private void awaitCarbon(int id, double expected) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < deadline) {
            Item item = products.findById(id).orElseThrow();
            if ("succeeded".equals(item.getCarbonEstimationStatus())) {
                assertThat(item.getCarbonSaved()).isEqualTo(expected);
                return;
            }
            Thread.sleep(25);
        }
        Item item = products.findById(id).orElseThrow();
        assertThat(item.getCarbonEstimationStatus()).isEqualTo("succeeded");
        assertThat(item.getCarbonSaved()).isEqualTo(expected);
    }

    private void awaitStatus(int id, String expected) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < deadline) {
            if (expected.equals(products.findById(id).orElseThrow().getCarbonEstimationStatus())) return;
            Thread.sleep(25);
        }
        assertThat(products.findById(id).orElseThrow().getCarbonEstimationStatus()).isEqualTo(expected);
    }
}
