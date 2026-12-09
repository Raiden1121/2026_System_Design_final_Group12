package edu.ncu.systemdesign.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.common.AppException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class NotificationService {
    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy/M/d");
    private final NotificationRepository notifications;
    private final ObjectMapper json;

    public NotificationService(NotificationRepository notifications, ObjectMapper json) {
        this.notifications = notifications;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public List<NotificationDtos.NotificationView> list(int userId) {
        Instant now = Instant.now();
        return notifications.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(notice -> new NotificationDtos.NotificationView(notice.getId(),
                        notice.getUser().getId(), notice.getType(), notice.getTitle(), notice.getContent(),
                        notice.isRead(), notice.getData(), notice.getCreatedAt(), relativeTime(notice.getCreatedAt(), now)))
                .toList();
    }

    @Transactional
    public NotificationDtos.Success markRead(int userId, int id) {
        Notification notice = owned(userId, id);
        notice.setRead(true);
        return new NotificationDtos.Success(true);
    }

    @Transactional
    public NotificationDtos.Success markAllRead(int userId) {
        notifications.markAllRead(userId);
        return new NotificationDtos.Success(true);
    }

    @Transactional
    public NotificationDtos.Success delete(int userId, int id) {
        notifications.delete(owned(userId, id));
        return new NotificationDtos.Success(true);
    }

    @Transactional
    public NotificationDtos.Success deleteAllRead(int userId) {
        notifications.deleteByUserIdAndReadTrue(userId);
        return new NotificationDtos.Success(true);
    }

    @Transactional
    public void create(Member recipient, String type, String title, String content, Map<String, ?> data) {
        Notification notice = new Notification();
        notice.setUser(recipient);
        notice.setType(type);
        notice.setTitle(title);
        notice.setContent(content);
        try {
            notice.setData(json.writeValueAsString(data));
        } catch (JsonProcessingException error) {
            throw new IllegalStateException(error);
        }
        notifications.save(notice);
    }

    @Transactional
    public void markPurchaseRequestsProcessed(int sellerId, Set<Integer> transactionIds) {
        for (Notification notice : notifications.findByUserIdAndTypeAndReadFalse(sellerId, "purchase_request")) {
            try {
                int id = json.readTree(notice.getData()).path("transactionId").asInt(-1);
                if (transactionIds.contains(id)) notice.setRead(true);
            } catch (JsonProcessingException | IllegalArgumentException error) {
                // An unrelated malformed notice must not roll back a valid purchase.
            }
        }
    }

    private Notification owned(int userId, int id) {
        return notifications.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Notification not found"));
    }

    private static String relativeTime(Instant created, Instant now) {
        long minutes = Math.max(0, Duration.between(created, now).toMinutes());
        if (minutes < 1) return "剛剛";
        if (minutes < 60) return minutes + "分鐘前";
        long hours = minutes / 60;
        if (hours < 24) return hours + "小時前";
        long days = hours / 24;
        if (days == 1) return "昨天";
        if (days < 7) return days + "天前";
        return DATE.format(created.atZone(TAIPEI));
    }
}
