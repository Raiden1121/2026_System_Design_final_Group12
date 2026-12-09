package edu.ncu.systemdesign.favorite;

import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.common.persistence.CreatedEntity;
import edu.ncu.systemdesign.product.Item;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "favorites", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "product_id"}))
public class Favorite extends CreatedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private Member user;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Item product;

    public Member getUser() { return user; }
    public void setUser(Member user) { this.user = user; }
    public Item getProduct() { return product; }
    public void setProduct(Item product) { this.product = product; }
}
