package edu.ncu.systemdesign.carbon;

import edu.ncu.systemdesign.product.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class CarbonEstimationScheduler {
    private static final Logger log = LoggerFactory.getLogger(CarbonEstimationScheduler.class);

    private final CarbonEstimator estimator;
    private final GeminiClient gemini;
    private final ProductRepository products;
    private final ThreadPoolTaskExecutor executor;

    public CarbonEstimationScheduler(CarbonEstimator estimator, GeminiClient gemini,
            ProductRepository products, @Qualifier("carbonExecutor") ThreadPoolTaskExecutor executor) {
        this.estimator = estimator;
        this.gemini = gemini;
        this.products = products;
        this.executor = executor;
    }

    public void scheduleAfterCommit(int productId, String title, String description, String category) {
        if (!gemini.enabled()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                try {
                    executor.execute(() -> estimateAndSave(productId, title, description, category));
                } catch (RuntimeException error) {
                    log.warn("Carbon estimation could not be scheduled for product {}", productId, error);
                }
            }
        });
    }

    private void estimateAndSave(int productId, String title, String description, String category) {
        try {
            double saved = estimator.estimate(title, description, category);
            if (Double.isFinite(saved) && saved > 0) {
                products.updateCarbonSavedIfUnset(productId, saved);
            }
        } catch (RuntimeException error) {
            log.warn("Carbon estimation failed for product {}", productId, error);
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
