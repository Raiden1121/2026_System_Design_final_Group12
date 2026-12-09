package edu.ncu.systemdesign.product;

import edu.ncu.systemdesign.auth.Member;

import java.time.Instant;

public final class ProductDtos {
    private ProductDtos() {}

    public record SellerView(String name, String department, String avatar) {
        static SellerView from(Member member) {
            Member.SellerSummary summary = member.getSellerSummary();
            return new SellerView(summary.name(), summary.department(), summary.avatar());
        }
    }

    public record ProductView(int id, String title, int price, String description, String images,
            String category, String status, boolean reserved, boolean deleted, int sellerId,
            String location, String condition, String deliveryMethod, boolean negotiable,
            double carbonSaved, Instant createdAt, Instant updatedAt, SellerView seller,
            long favoritesCount, String carbonEstimationStatus) {
        static ProductView from(Item item, long favoritesCount) {
            Item.ItemDetails details = item.getItemDetails();
            return new ProductView(details.id(), details.title(), details.price(), details.description(),
                    details.images(), details.category(), details.status(), details.reserved(), details.deleted(),
                    item.getSeller().getId(), details.location(), details.condition(), details.deliveryMethod(),
                    details.negotiable(), details.carbonSaved(), details.createdAt(), details.updatedAt(),
                    SellerView.from(item.getSeller()), favoritesCount, details.carbonEstimationStatus());
        }
    }

    public record Message(String message) {}
    public record DeleteSoldResult(String message, int count) {}
}
