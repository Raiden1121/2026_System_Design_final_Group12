package edu.ncu.systemdesign.favorite;

import edu.ncu.systemdesign.common.CurrentUser;
import edu.ncu.systemdesign.product.ProductDtos;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/favorites")
public class FavoriteController {
    private final FavoriteService favorites;
    private final CurrentUser currentUser;

    public FavoriteController(FavoriteService favorites, CurrentUser currentUser) {
        this.favorites = favorites;
        this.currentUser = currentUser;
    }

    @GetMapping
    List<ProductDtos.ProductView> list() { return favorites.list(currentUser.id()); }

    @GetMapping("/check/{productId}")
    FavoriteDtos.Check check(@PathVariable int productId) {
        return favorites.check(currentUser.id(), productId);
    }

    @PostMapping("/{productId}")
    ResponseEntity<FavoriteDtos.Added> add(@PathVariable int productId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(favorites.add(currentUser.id(), productId));
    }

    @DeleteMapping("/{productId}")
    FavoriteDtos.Message remove(@PathVariable int productId) {
        return favorites.remove(currentUser.id(), productId);
    }
}
