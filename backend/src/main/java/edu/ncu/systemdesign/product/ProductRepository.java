package edu.ncu.systemdesign.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.time.Instant;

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

    @Query("select p.id, p.images from Product p where p.deleted = true and p.updatedAt < :before "
            + "and p.images <> '[]'")
    List<Object[]> findOldDeletedImageCandidates(@Param("before") Instant before);

    @Modifying
    @Query("update Product p set p.images = '[]' where p.id = :id and p.deleted = true "
            + "and p.updatedAt < :before and p.images = :images")
    int clearOldDeletedImages(@Param("id") Integer id, @Param("before") Instant before,
            @Param("images") String images);

    @Modifying
    @Transactional
    @Query("update Product p set p.carbonSaved = :carbon where p.id = :id and p.carbonSaved = 0")
    int updateCarbonSavedIfUnset(@Param("id") Integer id, @Param("carbon") double carbon);
}
