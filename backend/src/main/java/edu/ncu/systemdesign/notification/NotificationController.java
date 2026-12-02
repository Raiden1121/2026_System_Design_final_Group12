package edu.ncu.systemdesign.notification;

import edu.ncu.systemdesign.common.CurrentUser;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationService notifications;
    private final CurrentUser currentUser;

    public NotificationController(NotificationService notifications, CurrentUser currentUser) {
        this.notifications = notifications;
        this.currentUser = currentUser;
    }

    @GetMapping
    List<NotificationDtos.NotificationView> list() { return notifications.list(currentUser.id()); }

    @PutMapping("/{id}/read")
    NotificationDtos.Success markRead(@PathVariable int id) {
        return notifications.markRead(currentUser.id(), id);
    }

    @PutMapping("/read-all")
    NotificationDtos.Success markAllRead() { return notifications.markAllRead(currentUser.id()); }

    @DeleteMapping("/{id}")
    NotificationDtos.Success delete(@PathVariable int id) {
        return notifications.delete(currentUser.id(), id);
    }

    @DeleteMapping("/read/all")
    NotificationDtos.Success deleteAllRead() { return notifications.deleteAllRead(currentUser.id()); }
}
