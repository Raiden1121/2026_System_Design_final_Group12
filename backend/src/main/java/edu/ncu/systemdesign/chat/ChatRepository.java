package edu.ncu.systemdesign.chat;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ChatRepository extends JpaRepository<Chat, Integer> {
    @Query("select distinct c from Chat c join c.participants p where p.id = :userId order by c.updatedAt desc")
    List<Chat> findForUser(@Param("userId") Integer userId);

    @Query("select distinct c from Chat c join c.participants first join c.participants second "
            + "where first.id = :firstId and second.id = :secondId")
    Optional<Chat> findBetween(@Param("firstId") Integer firstId, @Param("secondId") Integer secondId);

    @Modifying
    @Query("update Chat c set c.updatedAt = current_timestamp where c.id = :id")
    int touch(@Param("id") Integer id);
}
