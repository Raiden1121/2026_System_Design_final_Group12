package edu.ncu.systemdesign.rating;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.List;
import java.util.Optional;

public interface RatingRepository extends JpaRepository<Rating, Integer> {
    @EntityGraph(attributePaths = {"rater", "transaction", "transaction.product"})
    List<Rating> findByRatedUserIdOrderByCreatedAtDesc(Integer userId);
    Optional<Rating> findByTransactionIdAndRaterId(Integer transactionId, Integer raterId);
    List<Rating> findByTransactionIdOrderByCreatedAtAsc(Integer transactionId);
    long countByTransactionId(Integer transactionId);
}
