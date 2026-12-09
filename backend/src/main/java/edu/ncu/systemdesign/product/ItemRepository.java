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

public interface ItemRepository extends JpaRepository<Item, Integer> {
    @EntityGraph(attributePaths = "seller")
    List<Item> findByDeletedFalseAndStatusOrderByReservedAscCreatedAtDesc(String status);

    @EntityGraph(attributePaths = "seller")
    List<Item> findBySellerIdAndDeletedFalseAndStatusNotOrderByReservedAscCreatedAtDesc(
            Integer sellerId, String status);

    @EntityGraph(attributePaths = "seller")
    List<Item> findBySellerIdAndDeletedFalseOrderByCreatedAtDesc(Integer sellerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Item p join fetch p.seller where p.id = :id")
    Optional<Item> findLockedById(@Param("id") Integer id);

    @Modifying
    @Query("update Item p set p.deleted = true where p.seller.id = :sellerId and p.status = 'sold' and p.deleted = false")
    int softDeleteSoldBySellerId(@Param("sellerId") Integer sellerId);

    @Query("select p.id, p.images from Item p where p.deleted = true and p.updatedAt < :before "
            + "and p.images <> '[]'")
    List<Object[]> findOldDeletedImageCandidates(@Param("before") Instant before);

    @Modifying
    @Query("update Item p set p.images = '[]' where p.id = :id and p.deleted = true "
            + "and p.updatedAt < :before and p.images = :images")
    int clearOldDeletedImages(@Param("id") Integer id, @Param("before") Instant before,
            @Param("images") String images);

    @Modifying
    @Transactional
    @Query("update Item p set p.carbonSaved = :carbon, p.carbonEstimationStatus = 'succeeded' "
            + "where p.id = :id and p.carbonEstimationStatus = 'waiting' "
            + "and p.title = :title and p.category = :category and p.description = :description "
            + "and p.condition = :condition")
    int applyCarbonEstimation(@Param("id") Integer id, @Param("carbon") double carbon,
            @Param("title") String title, @Param("category") String category,
            @Param("description") String description, @Param("condition") String condition);

    @Modifying
    @Transactional
    @Query("update Item p set p.carbonEstimationStatus = 'failed' "
            + "where p.id = :id and p.carbonEstimationStatus = 'waiting' "
            + "and p.title = :title and p.category = :category and p.description = :description "
            + "and p.condition = :condition")
    int markCarbonEstimationFailed(@Param("id") Integer id, @Param("title") String title,
            @Param("category") String category, @Param("description") String description,
            @Param("condition") String condition);
}
