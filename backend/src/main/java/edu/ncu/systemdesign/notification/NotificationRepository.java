package edu.ncu.systemdesign.notification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.time.Instant;

public interface NotificationRepository extends JpaRepository<Notification, Integer> {
    List<Notification> findByUserIdOrderByCreatedAtDesc(Integer userId);
    List<Notification> findByUserIdAndTypeAndReadFalse(Integer userId, String type);
    Optional<Notification> findByIdAndUserId(Integer id, Integer userId);

    @Modifying
    @Query("update Notification n set n.read = true where n.user.id = :userId and n.read = false")
    int markAllRead(@Param("userId") Integer userId);

    long deleteByUserIdAndReadTrue(Integer userId);

    @Modifying
    @Query("delete from Notification n where n.read = true and n.createdAt < :before")
    int deleteReadCreatedBefore(@Param("before") Instant before);
}
