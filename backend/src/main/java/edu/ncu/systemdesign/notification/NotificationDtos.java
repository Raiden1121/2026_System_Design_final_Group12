package edu.ncu.systemdesign.notification;

import java.time.Instant;

public final class NotificationDtos {
    private NotificationDtos() {}

    public record NotificationView(int id, int userId, String type, String title, String content,
            boolean read, String data, Instant createdAt, String time) {}
    public record Success(boolean success) {}
}
