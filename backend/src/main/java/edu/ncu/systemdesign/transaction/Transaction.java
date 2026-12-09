package edu.ncu.systemdesign.transaction;

import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.common.persistence.UpdatedEntity;
import edu.ncu.systemdesign.product.Item;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "transactions")
public class Transaction extends UpdatedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Item product;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "buyer_id", nullable = false)
    private Member buyer;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seller_id", nullable = false)
    private Member seller;
    @Column(nullable = false, columnDefinition = "text")
    private String status = "pending";

    public Item getProduct() { return product; }
    public void setProduct(Item product) { this.product = product; }
    public Member getBuyer() { return buyer; }
    public void setBuyer(Member buyer) { this.buyer = buyer; }
    public Member getSeller() { return seller; }
    public void setSeller(Member seller) { this.seller = seller; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
