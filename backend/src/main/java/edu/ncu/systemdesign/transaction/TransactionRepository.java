package edu.ncu.systemdesign.transaction;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.time.Instant;

public interface TransactionRepository extends JpaRepository<Transaction, Integer> {
    List<Transaction> findByProductIdAndStatus(Integer productId, String status);
    boolean existsByProductIdAndStatusIn(Integer productId, List<String> statuses);
    List<Transaction> findByProductIdAndBuyerIdAndStatusInOrderByCreatedAtDesc(
            Integer productId, Integer buyerId, List<String> statuses);

    @Query("select t.product.id from Transaction t where t.id = :id")
    Optional<Integer> findProductIdById(@Param("id") Integer id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Transaction t join fetch t.product join fetch t.buyer join fetch t.seller where t.id = :id")
    Optional<Transaction> findLockedById(@Param("id") Integer id);

    @Query("select coalesce(sum(p.carbonSaved), 0) from Product p where exists "
            + "(select t.id from Transaction t where t.product = p and t.status in ('confirmed', 'completed'))")
    Double sumConfirmedProductCarbon();

    @Modifying
    @Query("delete from Transaction t where t.status = 'cancelled' and t.updatedAt < :before")
    int deleteOldCancelled(@Param("before") Instant before);
}
