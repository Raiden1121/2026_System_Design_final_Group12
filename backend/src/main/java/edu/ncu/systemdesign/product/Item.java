package edu.ncu.systemdesign.product;

import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.common.persistence.UpdatedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "products")
public class Item extends UpdatedEntity {
    @Column(nullable = false, columnDefinition = "text")
    private String title;
    @Column(nullable = false)
    private int price;
    @Column(nullable = false, columnDefinition = "text")
    private String description;
    @Column(nullable = false, columnDefinition = "text")
    private String images = "[]";
    @Column(nullable = false, columnDefinition = "text")
    private String category;
    @Column(nullable = false, columnDefinition = "text")
    private String status = "active";
    @Column(nullable = false)
    private boolean reserved;
    @Column(nullable = false)
    private boolean deleted;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seller_id", nullable = false)
    private Member seller;
    @Column(columnDefinition = "text")
    private String location;
    @Column(nullable = false, columnDefinition = "text")
    private String condition = "全新";
    @Column(name = "delivery_method", nullable = false, columnDefinition = "text")
    private String deliveryMethod = "面交";
    @Column(nullable = false)
    private boolean negotiable;
    @Column(name = "carbon_saved", nullable = false)
    private double carbonSaved;
    @Column(name = "carbon_estimation_status", nullable = false, columnDefinition = "text")
    private String carbonEstimationStatus = "waiting";
    @OneToMany(mappedBy = "item", cascade = jakarta.persistence.CascadeType.ALL, orphanRemoval = true)
    @OrderBy("displayOrder ASC")
    private List<ItemImage> imageRecords = new ArrayList<>();

    public List<String> validateItemInfo() {
        List<String> errors = new ArrayList<>();
        if (title == null || title.isBlank()) errors.add("請提供商品名稱");
        if (price < 0) errors.add("商品價格無效");
        if (description == null || description.isBlank()) errors.add("請提供商品描述");
        if (category == null || category.isBlank()) errors.add("請提供商品分類");
        if (imageRecords.size() < 1 || imageRecords.size() > 5) errors.add("商品圖片數量須為 1 至 5 張");
        if (imageRecords.stream().anyMatch(image -> !image.validateImage())) errors.add("商品圖片資料無效");
        return List.copyOf(errors);
    }

    public boolean publish() {
        if (!"preparing".equals(status) || !validateItemInfo().isEmpty()) return false;
        status = "active";
        carbonEstimationStatus = "waiting";
        return true;
    }

    public boolean addImage(ItemImage image) {
        if (image == null || !image.validateImage()) return false;
        image.setItem(this);
        imageRecords.add(image);
        return true;
    }

    public void replaceImageRecords(List<ItemImage> replacement) {
        imageRecords.clear();
        replacement.forEach(this::addImage);
    }

    public ItemDetails getItemDetails() {
        return new ItemDetails(getId(), title, price, description, images, category, status, reserved, deleted,
                location, condition, deliveryMethod, negotiable, carbonSaved, carbonEstimationStatus,
                getCreatedAt(), getUpdatedAt());
    }

    public void updateCarbonSaved(double value) {
        if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Carbon value must be finite and non-negative");
        carbonSaved = value;
        carbonEstimationStatus = "succeeded";
    }

    public void startCarbonEstimation() {
        carbonSaved = 0;
        carbonEstimationStatus = "waiting";
    }

    public void markEstimationFailed() { carbonEstimationStatus = "failed"; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public int getPrice() { return price; }
    public void setPrice(int price) { this.price = price; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getImages() { return images; }
    public void setImages(String images) { this.images = images; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public boolean isReserved() { return reserved; }
    public void setReserved(boolean reserved) { this.reserved = reserved; }
    public boolean isDeleted() { return deleted; }
    public void setDeleted(boolean deleted) { this.deleted = deleted; }
    public Member getSeller() { return seller; }
    public void setSeller(Member seller) { this.seller = seller; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public String getCondition() { return condition; }
    public void setCondition(String condition) { this.condition = condition; }
    public String getDeliveryMethod() { return deliveryMethod; }
    public void setDeliveryMethod(String value) { this.deliveryMethod = value; }
    public boolean isNegotiable() { return negotiable; }
    public void setNegotiable(boolean negotiable) { this.negotiable = negotiable; }
    public double getCarbonSaved() { return carbonSaved; }
    public void setCarbonSaved(double value) { this.carbonSaved = value; }
    public String getCarbonEstimationStatus() { return carbonEstimationStatus; }
    public void setCarbonEstimationStatus(String value) { this.carbonEstimationStatus = value; }
    public List<ItemImage> getImageRecords() { return imageRecords; }

    public record ItemDetails(int id, String title, int price, String description, String images,
            String category, String status, boolean reserved, boolean deleted, String location,
            String condition, String deliveryMethod, boolean negotiable, double carbonSaved,
            String carbonEstimationStatus, Instant createdAt, Instant updatedAt) {}
}
