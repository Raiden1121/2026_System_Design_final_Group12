package edu.ncu.systemdesign.chat;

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
@Table(name = "messages")
public class Message extends CreatedEntity {
    @Column(columnDefinition = "text")
    private String content;
    @Column(columnDefinition = "text")
    private String image;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id")
    private Item product;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sender_id", nullable = false)
    private Member sender;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "chat_id", nullable = false)
    private Chat chat;
    @Column(nullable = false)
    private boolean read;

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getImage() { return image; }
    public void setImage(String image) { this.image = image; }
    public Item getProduct() { return product; }
    public void setProduct(Item product) { this.product = product; }
    public Member getSender() { return sender; }
    public void setSender(Member sender) { this.sender = sender; }
    public Chat getChat() { return chat; }
    public void setChat(Chat chat) { this.chat = chat; }
    public boolean isRead() { return read; }
    public void setRead(boolean read) { this.read = read; }
}
