package edu.ncu.systemdesign.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Integer> {
    @EntityGraph(attributePaths = "seller")
    List<Product> findByDeletedFalseAndStatusOrderByReservedAscCreatedAtDesc(String status);

    @EntityGraph(attributePaths = "seller")
    List<Product> findBySellerIdAndDeletedFalseAndStatusNotOrderByReservedAscCreatedAtDesc(
            Integer sellerId, String status);

    @EntityGraph(attributePaths = "seller")
    List<Product> findBySellerIdAndDeletedFalseOrderByCreatedAtDesc(Integer sellerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p join fetch p.seller where p.id = :id")
    Optional<Product> findLockedById(@Param("id") Integer id);

    @Modifying
    @Query("update Product p set p.deleted = true where p.seller.id = :sellerId and p.status = 'sold' and p.deleted = false")
    int softDeleteSoldBySellerId(@Param("sellerId") Integer sellerId);
}
