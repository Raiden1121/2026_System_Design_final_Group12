package edu.ncu.systemdesign.carbon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class CarbonEstimator {
    private static final Logger log = LoggerFactory.getLogger(CarbonEstimator.class);
    private record Rule(List<String> keywords, List<String> components) {}

    private static final List<Rule> RULES = List.of(
            new Rule(List.of("腳踏車", "自行車", "單車", "bike", "bicycle"),
                    List.of("自行車外胎", "鋼", "鋁", "橡膠")),
            new Rule(List.of("書", "課本", "教材", "book"), List.of("書")),
            new Rule(List.of("電風扇", "風扇", "fan"), List.of("鋼", "塑膠", "馬達")));

    private final EmissionFactors factors;
    private final GeminiClient gemini;
    private final ObjectMapper json;

    public CarbonEstimator(EmissionFactors factors, GeminiClient gemini, ObjectMapper json) {
        this.factors = factors;
        this.gemini = gemini;
        this.json = json;
    }

    public double estimate(String title, String description, String category) {
        if (!gemini.enabled()) return 0;
        try {
            List<EmissionCategory> categories = factors.categories();
            String categoryList = formatCategories(categories);
            String product = productText(title, description, category);
            String singlePrompt = "You are an expert in environmental science and carbon footprint analysis. "
                    + "Estimate the carbon emissions saved when someone buys this secondhand item instead of a new one.\n"
                    + product + "\nAvailable categories:\n" + categoryList
                    + "\nChoose the single most appropriate cc_id from the list. "
                    + "Output ONLY the integer ID, or 0 if nothing matches closely.";
            int id = parseId(gemini.generate(singlePrompt, false));
            if (id != 0) {
                Double coefficient = factors.coefficient(id);
                return coefficient == null ? 0 : coefficient;
            }

            List<EmissionCategory> candidates = componentCandidates(categories, title, description, category);
            if (candidates.isEmpty()) return 0;
            String compositePrompt = "Estimate secondhand product carbon savings using ONLY the allowed "
                    + "component categories.\n" + product + "\nAllowed categories:\n"
                    + formatCategories(candidates) + "\nInfer 1 to 4 major components. Assign each a positive "
                    + "weight between 0 and 1; weights should sum to 1. If no reasonable estimate exists, "
                    + "return {\"components\":[]}. Output ONLY JSON: "
                    + "{\"components\":[{\"cc_id\":123,\"weight\":0.5}]}";
            return weightedEstimate(gemini.generate(compositePrompt, true), candidates);
        } catch (Exception error) {
            log.warn("Carbon reduction estimate unavailable", error);
            return 0;
        }
    }

    private double weightedEstimate(String response, List<EmissionCategory> candidates) {
        try {
            JsonNode components = json.readTree(response).path("components");
            if (!components.isArray()) return 0;
            Set<Integer> allowed = candidates.stream().map(EmissionCategory::ccId).collect(Collectors.toSet());
            double totalWeight = 0;
            double weighted = 0;
            for (JsonNode component : components) {
                JsonNode idNode = component.path("cc_id");
                JsonNode weightNode = component.path("weight");
                if (!idNode.isNumber() || !idNode.canConvertToInt()
                        || idNode.doubleValue() != Math.rint(idNode.doubleValue())) continue;
                int id = idNode.asInt();
                double weight;
                try { weight = Double.parseDouble(weightNode.asText()); }
                catch (NumberFormatException error) { continue; }
                if (!allowed.contains(id) || !Double.isFinite(weight) || weight <= 0) continue;
                totalWeight += weight;
                Double coefficient = factors.coefficient(id);
                if (coefficient != null) weighted += coefficient * weight;
            }
            return totalWeight > 0 ? weighted / totalWeight : 0;
        } catch (Exception error) {
            return 0;
        }
    }

    private static List<EmissionCategory> componentCandidates(List<EmissionCategory> categories,
            String title, String description, String category) {
        String product = normalize(title, category, description);
        Rule rule = RULES.stream().filter(candidate -> candidate.keywords().stream()
                .anyMatch(product::contains)).findFirst().orElse(null);
        if (rule == null) return List.of();
        return categories.stream().filter(item -> {
            String text = normalize(item.name(), item.level1(), item.level2());
            return rule.components().stream().anyMatch(text::contains);
        }).limit(30).toList();
    }

    private static String normalize(String... parts) {
        return String.join(" ", java.util.Arrays.stream(parts).filter(part -> part != null && !part.isBlank())
                .toList()).toLowerCase(Locale.ROOT);
    }

    private static String productText(String title, String description, String category) {
        return "Title: \"" + title + "\"\nCategory: \"" + category + "\"\nDescription: \""
                + description + "\"";
    }

    private static String formatCategories(List<EmissionCategory> categories) {
        return categories.stream().map(item -> "ID: " + item.ccId() + ", Name: " + item.name()
                + ", Category: " + item.level1() + " > " + item.level2())
                .collect(Collectors.joining("\n"));
    }

    private static int parseId(String response) {
        try { return Integer.parseInt(response.trim()); }
        catch (Exception error) { return 0; }
    }
}
