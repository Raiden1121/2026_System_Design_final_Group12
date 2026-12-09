package edu.ncu.systemdesign.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ncu.systemdesign.chat.MessageRepository;
import edu.ncu.systemdesign.notification.NotificationRepository;
import edu.ncu.systemdesign.product.ItemImageRepository;
import edu.ncu.systemdesign.product.ItemRepository;
import edu.ncu.systemdesign.transaction.TransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Component
public class CleanupScheduler {
    private static final Logger LOG = LoggerFactory.getLogger(CleanupScheduler.class);
    private final Clock clock;
    private final MessageRepository messages;
    private final NotificationRepository notifications;
    private final TransactionRepository transactions;
    private final ItemRepository products;
    private final ItemImageRepository itemImages;
    private final UploadStorage uploads;
    private final ObjectMapper json;

    public CleanupScheduler(Clock clock, MessageRepository messages, NotificationRepository notifications,
            TransactionRepository transactions, ItemRepository products, ItemImageRepository itemImages,
            UploadStorage uploads,
            ObjectMapper json) {
        this.clock = clock;
        this.messages = messages;
        this.notifications = notifications;
        this.transactions = transactions;
        this.products = products;
        this.itemImages = itemImages;
        this.uploads = uploads;
        this.json = json;
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Taipei")
    @Transactional
    public void runCleanup() {
        Instant now = clock.instant();
        Instant sevenDaysAgo = now.minus(Duration.ofDays(7));
        Instant thirtyDaysAgo = now.minus(Duration.ofDays(30));
        List<String> paths = new ArrayList<>(messages.findImagePathsCreatedBefore(sevenDaysAgo));
        int deletedMessages = messages.deleteCreatedBefore(sevenDaysAgo);
        int deletedNotifications = notifications.deleteReadCreatedBefore(sevenDaysAgo);
        int deletedTransactions = transactions.deleteOldCancelled(thirtyDaysAgo);
        int wipedProducts = 0;

        for (Object[] candidate : products.findOldDeletedImageCandidates(thirtyDaysAgo)) {
            int id = (Integer) candidate[0];
            String rawImages = (String) candidate[1];
            try {
                List<String> imagePaths = json.readValue(rawImages, new TypeReference<List<String>>() {});
                if (imagePaths == null || imagePaths.stream().anyMatch(path -> path == null || path.isBlank())) {
                    throw new IllegalArgumentException("Invalid product image list");
                }
                if (products.clearOldDeletedImages(id, thirtyDaysAgo, rawImages) == 1) {
                    itemImages.deleteByItemId(id);
                    paths.addAll(imagePaths);
                    wipedProducts++;
                }
            } catch (JsonProcessingException | IllegalArgumentException error) {
                LOG.warn("Skipping invalid image list for product {}", id, error);
            }
        }

        List<String> committedPaths = List.copyOf(paths);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { committedPaths.forEach(CleanupScheduler.this::deleteFile); }
        });
        LOG.info("Cleanup: messages={}, read notifications={}, cancelled transactions={}, product images cleared={}",
                deletedMessages, deletedNotifications, deletedTransactions, wipedProducts);
    }

    private void deleteFile(String path) {
        try { uploads.delete(path); }
        catch (RuntimeException error) { LOG.warn("Could not remove expired upload {}", path, error); }
    }
}
