package edu.ncu.systemdesign.product;

import edu.ncu.systemdesign.auth.User;

import java.time.Instant;

public final class ProductDtos {
    private ProductDtos() {}

    public record SellerView(String name, String department, String avatar) {
        static SellerView from(User user) {
            return new SellerView(user.getName(), user.getDepartment(), user.getAvatar());
        }
    }

    public record ProductView(int id, String title, int price, String description, String images,
            String category, String status, boolean reserved, boolean deleted, int sellerId,
            String location, String condition, String deliveryMethod, boolean negotiable,
            double carbonSaved, Instant createdAt, Instant updatedAt, SellerView seller,
            long favoritesCount) {
        static ProductView from(Product product, long favoritesCount) {
            return new ProductView(product.getId(), product.getTitle(), product.getPrice(),
                    product.getDescription(), product.getImages(), product.getCategory(),
                    product.getStatus(), product.isReserved(), product.isDeleted(),
                    product.getSeller().getId(), product.getLocation(), product.getCondition(),
                    product.getDeliveryMethod(), product.isNegotiable(), product.getCarbonSaved(),
                    product.getCreatedAt(), product.getUpdatedAt(), SellerView.from(product.getSeller()),
                    favoritesCount);
        }
    }

    public record Message(String message) {}
    public record DeleteSoldResult(String message, int count) {}
}
