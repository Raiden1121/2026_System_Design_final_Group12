package edu.ncu.systemdesign.carbon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class GeminiHttpClientTest {
    @Test
    void sendsRestrictedGenerationRequestToConfiguredEndpoint() throws Exception {
        AtomicReference<String> key = new AtomicReference<>();
        AtomicReference<JsonNode> request = new AtomicReference<>();
        ObjectMapper json = new ObjectMapper();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/generate", exchange -> {
            key.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
            request.set(json.readTree(exchange.getRequestBody()));
            byte[] body = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"123\"}]}}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/generate";
            GeminiHttpClient client = new GeminiHttpClient("test-key", endpoint);
            assertThat(client.enabled()).isTrue();
            assertThat(client.generate("選擇係數", true)).isEqualTo("123");
            assertThat(key.get()).isEqualTo("test-key");
            assertThat(request.get().path("contents").get(0).path("parts").get(0).path("text").asText())
                    .isEqualTo("選擇係數");
            assertThat(request.get().path("generationConfig").path("responseMimeType").asText())
                    .isEqualTo("application/json");
        } finally {
            server.stop(0);
        }
    }
}
