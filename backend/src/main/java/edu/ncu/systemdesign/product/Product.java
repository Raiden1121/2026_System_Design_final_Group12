package edu.ncu.systemdesign.product;

import edu.ncu.systemdesign.auth.User;
import edu.ncu.systemdesign.common.persistence.UpdatedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "products")
public class Product extends UpdatedEntity {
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
    private User seller;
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
    public User getSeller() { return seller; }
    public void setSeller(User seller) { this.seller = seller; }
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
}
