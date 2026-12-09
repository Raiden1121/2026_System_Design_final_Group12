package edu.ncu.systemdesign.carbon;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CarbonEstimationServiceTest {
    @Test
    void readsCarbonSavingsKilogramsDirectlyFromGeminiJson() {
        FakeGemini gemini = new FakeGemini(true, "{\"carbonSaved\":0.5313}");
        CarbonEstimationService service = service(gemini);

        assertThat(service.estimateCarbonSavings("二手課本", "保存良好", "教科書")).isEqualTo(0.5313);
        assertThat(gemini.requestCount).isEqualTo(1);
        assertThat(gemini.requestedJson).isTrue();
    }

    @Test
    void rejectsMissingStringNegativeAndNonFiniteCarbonValues() {
        for (String response : new String[] {"{}", "{\"carbonSaved\":\"1.2\"}",
                "{\"carbonSaved\":-0.1}", "{\"carbonSaved\":1e9999}", "not-json"}) {
            FakeGemini gemini = new FakeGemini(true, response);
            CarbonEstimationService service = service(gemini);
            assertThatThrownBy(() -> service.estimateCarbonSavings("商品", "說明", "分類"))
                    .isInstanceOf(RuntimeException.class);
        }
    }

    @Test
    void missingGeminiKeyFailsWithoutMakingARequest() {
        FakeGemini gemini = new FakeGemini(false, "{\"carbonSaved\":0.5}");
        CarbonEstimationService service = service(gemini);

        assertThatThrownBy(() -> service.estimateCarbonSavings("商品", "說明", "分類"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(gemini.requestCount).isZero();
    }

    private static CarbonEstimationService service(FakeGemini gemini) {
        return new CarbonEstimationService(gemini, null, new ObjectMapper(), null);
    }

    private static class FakeGemini implements GeminiClient {
        private final boolean enabled;
        private final String response;
        private int requestCount;
        private boolean requestedJson;

        FakeGemini(boolean enabled, String response) {
            this.enabled = enabled;
            this.response = response;
        }

        @Override public boolean enabled() { return enabled; }
        @Override public String generate(String prompt, boolean json) {
            requestCount++;
            requestedJson = json;
            return response;
        }
    }
}
