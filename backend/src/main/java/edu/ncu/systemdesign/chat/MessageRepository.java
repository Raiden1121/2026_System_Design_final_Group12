package edu.ncu.systemdesign.chat;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.time.Instant;

public interface MessageRepository extends JpaRepository<Message, Integer> {
    List<Message> findByChatIdOrderByCreatedAtAsc(Integer chatId);
    @Query("select m.image from Message m where m.chat.id = :chatId and m.image is not null")
    List<String> findImagePathsByChatId(@Param("chatId") Integer chatId);

    @Query("select m.image from Message m where m.createdAt < :before and m.image is not null")
    List<String> findImagePathsCreatedBefore(@Param("before") Instant before);

    @Modifying
    @Query("delete from Message m where m.createdAt < :before")
    int deleteCreatedBefore(@Param("before") Instant before);
    java.util.Optional<Message> findTopByChatIdOrderByCreatedAtDescIdDesc(Integer chatId);
    long countByChatIdAndReadFalseAndSenderIdNot(Integer chatId, Integer senderId);

    @Modifying
    @Query("update Message m set m.read = true where m.chat.id = :chatId and m.sender.id <> :readerId and m.read = false")
    int markRead(@Param("chatId") Integer chatId, @Param("readerId") Integer readerId);

    @Modifying
    @Query("delete from Message m where m.chat.id = :chatId")
    int deleteForChat(@Param("chatId") Integer chatId);
}
