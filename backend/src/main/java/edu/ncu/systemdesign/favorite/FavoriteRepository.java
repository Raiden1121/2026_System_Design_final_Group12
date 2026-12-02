package edu.ncu.systemdesign.favorite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FavoriteRepository extends JpaRepository<Favorite, Integer> {
    List<Favorite> findByUserIdOrderByCreatedAtDesc(Integer userId);
    Optional<Favorite> findByUserIdAndProductId(Integer userId, Integer productId);
}
