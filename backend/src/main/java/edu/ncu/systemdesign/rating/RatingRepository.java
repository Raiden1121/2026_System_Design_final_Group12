package edu.ncu.systemdesign.rating;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RatingRepository extends JpaRepository<Rating, Integer> {
    List<Rating> findByRatedUserIdOrderByCreatedAtDesc(Integer userId);
    Optional<Rating> findByTransactionIdAndRaterId(Integer transactionId, Integer raterId);
}
