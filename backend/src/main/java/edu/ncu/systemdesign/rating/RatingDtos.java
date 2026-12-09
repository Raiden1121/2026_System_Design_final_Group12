package edu.ncu.systemdesign.rating;

import edu.ncu.systemdesign.auth.Member;

import java.time.Instant;
import java.util.List;

public final class RatingDtos {
    private RatingDtos() {}

    public record Request(Integer transactionId, Integer score, String comment) {}
    public record RatingView(int id, int transactionId, int raterId, int ratedUserId,
            int score, String comment, Instant createdAt) {
        public static RatingView from(Rating rating) {
            return new RatingView(rating.getId(), rating.getTransaction().getId(),
                    rating.getRater().getId(), rating.getRatedUser().getId(),
                    rating.getScore(), rating.getComment(), rating.getCreatedAt());
        }
    }
    public record UserView(int id, String name, String avatar) {
        static UserView from(Member user) {
            return new UserView(user.getId(), user.getName(), user.getAvatar());
        }
    }
    public record ProductView(int id, String title) {}
    public record TransactionView(int id, ProductView product) {}
    public record PublicRatingView(int id, int transactionId, int raterId, int ratedUserId,
            int score, String comment, Instant createdAt, UserView rater, TransactionView transaction) {
        static PublicRatingView from(Rating rating) {
            var transaction = rating.getTransaction();
            var product = transaction.getProduct();
            return new PublicRatingView(rating.getId(), transaction.getId(), rating.getRater().getId(),
                    rating.getRatedUser().getId(), rating.getScore(), rating.getComment(),
                    rating.getCreatedAt(), UserView.from(rating.getRater()),
                    new TransactionView(transaction.getId(), new ProductView(product.getId(), product.getTitle())));
        }
    }
    public record UserRatingView(double averageScore, int totalRatings, List<PublicRatingView> ratings) {}
    public record StatusView(boolean hasRated, RatingView rating) {}
}
