package edu.ncu.systemdesign.carbon;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CarbonEstimatorTest {
    private static class FakeFactors implements EmissionFactors {
        List<EmissionCategory> rows = List.of();
        Map<Integer, Double> values = Map.of();
        int categoryReads;
        final List<Integer> coefficientReads = new ArrayList<>();
        @Override public List<EmissionCategory> categories() { categoryReads++; return rows; }
        @Override public Double coefficient(int id) { coefficientReads.add(id); return values.get(id); }
    }

    private static class FakeGemini implements GeminiClient {
        boolean enabled;
        String single = "0";
        String composite = "{\"components\":[]}";
        final List<Boolean> requestTypes = new ArrayList<>();
        final List<String> prompts = new ArrayList<>();
        @Override public boolean enabled() { return enabled; }
        @Override public String generate(String prompt, boolean json) {
            requestTypes.add(json);
            prompts.add(prompt);
            return json ? composite : single;
        }
    }

    private final FakeFactors factors = new FakeFactors();
    private final FakeGemini gemini = new FakeGemini();
    private final CarbonEstimator estimator = new CarbonEstimator(factors, gemini, new ObjectMapper());

    @Test
    void missingKeySkipsDatabaseAndGemini() {
        assertThat(estimator.estimate("課本", "完整", "書籍")).isZero();
        assertThat(factors.categoryReads).isZero();
        assertThat(gemini.requestTypes).isEmpty();
    }

    @Test
    void unmatchedCategoryReturnsZeroWithoutCompositeCandidates() {
        gemini.enabled = true;
        factors.rows = List.of(new EmissionCategory(11, "紙", "材料", "紙"));
        assertThat(estimator.estimate("計算機", "功能正常", "電子用品")).isZero();
        assertThat(gemini.requestTypes).containsExactly(false);
    }

    @Test
    void singleCategoryReadsItsCoefficient() {
        gemini.enabled = true;
        gemini.single = "11";
        factors.rows = List.of(new EmissionCategory(11, "書", "紙製品", "書"));
        factors.values = Map.of(11, 2.75);
        assertThat(estimator.estimate("二手課本", "九成新", "書籍")).isEqualTo(2.75);
        assertThat(factors.coefficientReads).containsExactly(11);
        assertThat(gemini.requestTypes).containsExactly(false);
    }

    @Test
    void compositeUsesAllowedComponentsAndNormalizesWeights() {
        gemini.enabled = true;
        factors.rows = List.of(new EmissionCategory(1, "鋼材", "材料", "鋼"),
                new EmissionCategory(2, "橡膠", "材料", "橡膠"),
                new EmissionCategory(3, "紙張", "材料", "紙"));
        factors.values = Map.of(1, 9.0, 2, 3.0);
        gemini.composite = "{\"components\":[{\"cc_id\":1,\"weight\":2},{\"cc_id\":2,\"weight\":1},"
                + "{\"cc_id\":3,\"weight\":100},{\"cc_id\":999,\"weight\":100}]}";
        assertThat(estimator.estimate("二手自行車", "可騎", "交通工具")).isEqualTo(7.0);
        assertThat(factors.coefficientReads).containsExactly(1, 2);
        assertThat(gemini.requestTypes).containsExactly(false, true);
        assertThat(gemini.prompts.get(1)).contains("ID: 1").contains("ID: 2").doesNotContain("ID: 3");
    }

    @Test
    void missingCoefficientAndMalformedCompositeReturnZero() {
        gemini.enabled = true;
        gemini.single = "11";
        factors.rows = List.of(new EmissionCategory(11, "書", "紙", "書"));
        assertThat(estimator.estimate("課本", "完整", "書籍")).isZero();
        gemini.single = "0";
        gemini.composite = "not json";
        assertThat(estimator.estimate("課本", "完整", "書籍")).isZero();
    }

    @Test
    void compositeAcceptsNumericStringWeightsLikeOriginalService() {
        gemini.enabled = true;
        factors.rows = List.of(new EmissionCategory(1, "鋼材", "材料", "鋼"),
                new EmissionCategory(2, "橡膠", "材料", "橡膠"));
        factors.values = Map.of(1, 9.0, 2, 3.0);
        gemini.composite = "{\"components\":[{\"cc_id\":1,\"weight\":\"2\"},"
                + "{\"cc_id\":2,\"weight\":1}]}";
        assertThat(estimator.estimate("自行車", "正常", "交通工具")).isEqualTo(7.0);
    }

    @Test
    void compositeRejectsFractionalCategoryId() {
        gemini.enabled = true;
        factors.rows = List.of(new EmissionCategory(1, "鋼材", "材料", "鋼"));
        factors.values = Map.of(1, 9.0);
        gemini.composite = "{\"components\":[{\"cc_id\":1.9,\"weight\":1}]}";
        assertThat(estimator.estimate("自行車", "正常", "交通工具")).isZero();
        assertThat(factors.coefficientReads).isEmpty();
    }
}
