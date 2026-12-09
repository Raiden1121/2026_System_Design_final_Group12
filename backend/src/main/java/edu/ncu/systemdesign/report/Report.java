package edu.ncu.systemdesign.report;

import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.common.persistence.CreatedEntity;
import edu.ncu.systemdesign.product.Item;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "reports")
public class Report extends CreatedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private Member user;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Item product;
    @Column(nullable = false, columnDefinition = "text")
    private String reason;

    public Member getUser() { return user; }
    public void setUser(Member user) { this.user = user; }
    public Item getProduct() { return product; }
    public void setProduct(Item product) { this.product = product; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
}
