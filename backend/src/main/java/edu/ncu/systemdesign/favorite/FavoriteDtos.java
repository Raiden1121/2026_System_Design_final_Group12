package edu.ncu.systemdesign.favorite;

import java.time.Instant;

public final class FavoriteDtos {
    private FavoriteDtos() {}

    public record FavoriteView(int id, int userId, int productId, Instant createdAt) {
        static FavoriteView from(Favorite favorite) {
            return new FavoriteView(favorite.getId(), favorite.getUser().getId(),
                    favorite.getProduct().getId(), favorite.getCreatedAt());
        }
    }

    public record Added(String message, FavoriteView favorite) {}
    public record Message(String message) {}
    public record Check(boolean isFavorited) {}
}
