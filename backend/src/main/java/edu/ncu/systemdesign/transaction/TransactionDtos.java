package edu.ncu.systemdesign.transaction;

import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.product.ProductDtos;
import edu.ncu.systemdesign.rating.RatingDtos;

import java.time.Instant;
import java.util.List;

public final class TransactionDtos {
    private TransactionDtos() {}

    public record Request(Integer productId) {}
    public record UserView(int id, String name, String avatar) {
        static UserView from(Member user) {
            return new UserView(user.getId(), user.getName(), user.getAvatar());
        }
    }
    public record TransactionView(int id, int productId, int buyerId, int sellerId,
            String status, Instant createdAt, Instant updatedAt, ProductDtos.ProductView product,
            UserView buyer, UserView seller, List<RatingDtos.RatingView> ratings) {}
    public record StatusView(boolean hasPendingRequest, TransactionView transaction) {}
    public record CarbonStats(double totalCarbonSaved) {}
}
