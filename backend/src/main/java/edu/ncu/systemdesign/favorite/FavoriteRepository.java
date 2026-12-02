package edu.ncu.systemdesign.favorite;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FavoriteRepository extends JpaRepository<Favorite, Integer> {
    @EntityGraph(attributePaths = {"product", "product.seller"})
    List<Favorite> findByUserIdOrderByCreatedAtDesc(Integer userId);
    Optional<Favorite> findByUserIdAndProductId(Integer userId, Integer productId);
    long countByProductId(Integer productId);

    @Query("select f.product.id, count(f) from Favorite f where f.product.id in :ids group by f.product.id")
    List<Object[]> countForProducts(@Param("ids") List<Integer> ids);
}
