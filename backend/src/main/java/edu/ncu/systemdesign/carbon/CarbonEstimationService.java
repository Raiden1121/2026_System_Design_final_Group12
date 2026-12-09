package edu.ncu.systemdesign.carbon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ncu.systemdesign.product.Item;
import edu.ncu.systemdesign.product.ItemRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class CarbonEstimationService {
    private static final Logger LOG = LoggerFactory.getLogger(CarbonEstimationService.class);
    private static final String PROMPT = "Estimate the kilograms of CO2-equivalent emissions saved when this "
            + "secondhand item is reused instead of purchasing a new one. Use the title, category, description, "
            + "condition, and typical materials. Return only a JSON object with one numeric field named "
            + "carbonSaved. The value must be finite, non-negative, and expressed in kilograms. If evidence is "
            + "insufficient, return 0. Item: ";

    private final GeminiClient gemini;
    private final ItemRepository items;
    private final ObjectMapper json;
    private final ThreadPoolTaskExecutor executor;

    public CarbonEstimationService(GeminiClient gemini, ItemRepository items, ObjectMapper json,
            @Qualifier("carbonExecutor") ThreadPoolTaskExecutor executor) {
        this.gemini = gemini;
        this.items = items;
        this.json = json;
        this.executor = executor;
    }

    public void triggerEstimation(Item item) {
        EstimationInput input = EstimationInput.from(item);
        Runnable estimation = () -> {
            try {
                double carbonSaved = estimateCarbonSavings(input.title(), input.description(), input.category(),
                        input.condition());
                applyEstimationResult(input, carbonSaved);
            } catch (RuntimeException error) {
                LOG.warn("Carbon estimation failed for item {}", input.id(), error);
                markEstimationFailed(input);
            }
        };
        Runnable schedule = () -> {
            try {
                executor.execute(estimation);
            } catch (RuntimeException error) {
                LOG.warn("Carbon estimation could not be scheduled for item {}", input.id(), error);
                markEstimationFailed(input);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { schedule.run(); }
            });
        } else {
            schedule.run();
        }
    }

    public double estimateCarbonSavings(Item item) {
        return estimateCarbonSavings(item.getTitle(), item.getDescription(), item.getCategory(), item.getCondition());
    }

    double estimateCarbonSavings(String title, String description, String category) {
        return estimateCarbonSavings(title, description, category, "");
    }

    double estimateCarbonSavings(String title, String description, String category, String condition) {
        if (!gemini.enabled()) throw new IllegalStateException("Gemini API key is not configured");
        String prompt = PROMPT + "{\"title\":\"" + cleanPromptValue(title) + "\",\"category\":\""
                + cleanPromptValue(category) + "\",\"description\":\"" + cleanPromptValue(description)
                + "\",\"condition\":\"" + cleanPromptValue(condition) + "\"}";
        String response = gemini.generate(prompt, true);
        try {
            JsonNode node = json.readTree(response);
            JsonNode value = node == null ? null : node.get("carbonSaved");
            if (node == null || !node.isObject() || value == null || !value.isNumber()) {
                throw new IllegalArgumentException("Gemini response must include a numeric carbonSaved value");
            }
            double carbonSaved = value.doubleValue();
            if (!Double.isFinite(carbonSaved) || carbonSaved < 0) {
                throw new IllegalArgumentException("Gemini carbonSaved value must be finite and non-negative");
            }
            return carbonSaved;
        } catch (RuntimeException error) {
            throw error;
        } catch (Exception error) {
            throw new IllegalArgumentException("Gemini response is not valid JSON", error);
        }
    }

    public void applyEstimationResult(Item item, double carbonSaved) {
        if (item == null || item.getId() == null) return;
        applyEstimationResult(EstimationInput.from(item), carbonSaved);
    }

    private void applyEstimationResult(EstimationInput input, double carbonSaved) {
        if (!Double.isFinite(carbonSaved) || carbonSaved < 0) {
            markEstimationFailed(input);
            return;
        }
        items.applyCarbonEstimation(input.id(), carbonSaved, input.title(), input.category(), input.description(),
                input.condition());
    }

    private void markEstimationFailed(EstimationInput input) {
        items.markCarbonEstimationFailed(input.id(), input.title(), input.category(), input.description(),
                input.condition());
    }

    private static String cleanPromptValue(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", " ").replace("\r", " ");
    }

    private record EstimationInput(int id, String title, String category, String description, String condition) {
        private static EstimationInput from(Item item) {
            return new EstimationInput(item.getId(), item.getTitle(), item.getCategory(), item.getDescription(),
                    item.getCondition());
        }
    }

    @Configuration
    static class ExecutorConfig {
        @Bean("carbonExecutor")
        ThreadPoolTaskExecutor carbonExecutor() {
            ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
            executor.setCorePoolSize(1);
            executor.setMaxPoolSize(2);
            executor.setQueueCapacity(100);
            executor.setThreadNamePrefix("carbon-estimate-");
            executor.initialize();
            return executor;
        }
    }
}
