package edu.ncu.systemdesign;

import com.sun.net.httpserver.HttpServer;
import edu.ncu.systemdesign.auth.User;
import edu.ncu.systemdesign.auth.UserRepository;
import edu.ncu.systemdesign.common.JwtService;
import edu.ncu.systemdesign.product.ProductRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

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
    private static final CountDownLatch DELAY_ENTERED = new CountDownLatch(1);
    private static final CountDownLatch DELAY_RELEASE = new CountDownLatch(1);
    private static final CountDownLatch FAILURE_REQUEST = new CountDownLatch(1);
    private static final HttpServer GEMINI = startGemini();

    private static EmbeddedPostgres startPostgres() {
        try { return EmbeddedPostgres.builder().start(); }
        catch (IOException error) { throw new IllegalStateException(error); }
    }

    private static HttpServer startGemini() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/generate", exchange -> {
                String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                boolean fail = request.contains("估算失敗");
                if (fail) FAILURE_REQUEST.countDown();
                if (request.contains("延遲估算")) {
                    DELAY_ENTERED.countDown();
                    try { DELAY_RELEASE.await(10, TimeUnit.SECONDS); }
                    catch (InterruptedException error) { Thread.currentThread().interrupt(); }
                }
                byte[] body = (fail ? "{\"error\":\"unavailable\"}"
                        : "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"159\"}]}}]}")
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
        registry.add("app.carbon.gemini-api-key", () -> "synthetic-test-key");
        registry.add("app.carbon.gemini-endpoint",
                () -> "http://127.0.0.1:" + GEMINI.getAddress().getPort() + "/generate");
    }

    @AfterAll
    static void close() throws IOException {
        GEMINI.stop(0);
        POSTGRES.close();
    }

    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @Autowired UserRepository users;
    @Autowired ProductRepository products;

    @Test
    void successfulAndFailedEstimatesDoNotDelayOrBreakProductCreation() throws Exception {
        User seller = new User();
        seller.setName("碳測試賣家");
        seller.setEmail("carbon-seller@example.invalid");
        seller.setStudentId("carbon-seller");
        seller.setPassword("unused");
        seller.setVerified(true);
        seller = users.saveAndFlush(seller);
        String bearer = "Bearer " + jwt.issue(seller.getId());

        int successfulId = jsonId(mvc.perform(multipart("/api/products")
                        .param("title", "二手天然氣設備").param("price", "100")
                        .param("description", "正常").param("category", "設備")
                        .header("Authorization", bearer))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.carbonSaved").value(0.0))
                .andReturn().getResponse().getContentAsString());
        awaitCarbon(successfulId, 0.5313);
        mvc.perform(get("/api/products/{id}", successfulId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.carbonSaved").value(0.5313));
        mvc.perform(get("/api/transactions/carbon-stats")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCarbonSaved").value(0.0));

        User buyer = new User();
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

        int failedId = jsonId(mvc.perform(multipart("/api/products")
                        .param("title", "估算失敗商品").param("price", "100")
                        .param("description", "正常").param("category", "設備")
                        .header("Authorization", bearer))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(FAILURE_REQUEST.await(2, TimeUnit.SECONDS)).isTrue();
        assertThat(products.findById(failedId).orElseThrow().getCarbonSaved()).isZero();
    }

    @Test
    void productCreationReturnsWhileGeminiIsStillWaiting() throws Exception {
        User seller = new User();
        seller.setName("延遲估算賣家");
        seller.setEmail("carbon-delay@example.invalid");
        seller.setStudentId("carbon-delay");
        seller.setPassword("unused");
        seller.setVerified(true);
        seller = users.saveAndFlush(seller);
        String bearer = "Bearer " + jwt.issue(seller.getId());

        var caller = Executors.newSingleThreadExecutor();
        try {
            var creation = caller.submit(() -> mvc.perform(multipart("/api/products")
                            .param("title", "延遲估算商品").param("price", "100")
                            .param("description", "正常").param("category", "設備")
                            .header("Authorization", bearer))
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
            try {
                int id = jsonId(creation.get(2, TimeUnit.SECONDS));
                assertThat(DELAY_ENTERED.await(2, TimeUnit.SECONDS)).isTrue();
                assertThat(products.findById(id).orElseThrow().getCarbonSaved()).isZero();
                DELAY_RELEASE.countDown();
                awaitCarbon(id, 0.5313);
            } finally {
                DELAY_RELEASE.countDown();
            }
        } finally {
            caller.shutdownNow();
        }
    }

    private int jsonId(String body) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper().readTree(body).path("id").asInt();
    }

    private void awaitCarbon(int id, double expected) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < deadline) {
            if (products.findById(id).orElseThrow().getCarbonSaved() == expected) return;
            Thread.sleep(25);
        }
        assertThat(products.findById(id).orElseThrow().getCarbonSaved()).isEqualTo(expected);
    }
}
