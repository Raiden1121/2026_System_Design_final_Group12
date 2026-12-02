package edu.ncu.systemdesign.carbon;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

@Component
public class GeminiHttpClient implements GeminiClient {
    private final String apiKey;
    private final String endpoint;
    private final RestClient http;

    public GeminiHttpClient(@Value("${app.carbon.gemini-api-key:}") String apiKey,
            @Value("${app.carbon.gemini-endpoint:https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent}")
                    String endpoint) {
        this.apiKey = apiKey;
        this.endpoint = endpoint;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(20000);
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public boolean enabled() { return apiKey != null && !apiKey.isBlank(); }

    @Override
    public String generate(String prompt, boolean json) {
        if (!enabled()) throw new IllegalStateException("Gemini API key is not configured");
        Map<String, Object> config = json
                ? Map.of("temperature", 0.1, "responseMimeType", "application/json")
                : Map.of("temperature", 0.1);
        JsonNode result = http.post().uri(endpoint).contentType(MediaType.APPLICATION_JSON)
                .header("x-goog-api-key", apiKey)
                .body(Map.of("contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                        "generationConfig", config))
                .retrieve().body(JsonNode.class);
        if (result == null || result.path("candidates").isEmpty()) {
            throw new IllegalStateException("Gemini returned no candidate");
        }
        String text = result.path("candidates").get(0).path("content").path("parts").get(0)
                .path("text").asText(null);
        if (text == null) throw new IllegalStateException("Gemini returned no text");
        return text.trim();
    }
}
