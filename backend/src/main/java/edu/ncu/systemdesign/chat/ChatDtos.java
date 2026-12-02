package edu.ncu.systemdesign.chat;

import edu.ncu.systemdesign.auth.User;
import edu.ncu.systemdesign.product.Product;

import java.time.Instant;
import java.util.List;

public final class ChatDtos {
    private ChatDtos() {}

    public record InitiateRequest(Integer targetUserId) {}
    public record UserView(int id, String name, String avatar) {
        static UserView from(User user) {
            return new UserView(user.getId(), user.getName(), user.getAvatar());
        }
    }
    public record ChatView(int id, List<UserView> participants, Instant createdAt, Instant updatedAt) {}
    public record Initiation(ChatView chat, boolean created) {}
    public record Summary(int id, int partnerId, String name, String avatar, String department,
            String lastMsg, Instant time, long unread) {}
    public record ProductView(int id, String title, int price, String images, String status) {
        static ProductView from(Product product) {
            return new ProductView(product.getId(), product.getTitle(), product.getPrice(),
                    product.getImages(), product.getStatus());
        }
    }
    public record MessageView(int id, String content, String image, Integer productId, int senderId,
            int chatId, boolean read, Instant createdAt, UserView sender, ProductView product) {
        static MessageView from(Message message) {
            return new MessageView(message.getId(), message.getContent(), message.getImage(),
                    message.getProduct() == null ? null : message.getProduct().getId(),
                    message.getSender().getId(), message.getChat().getId(), message.isRead(),
                    message.getCreatedAt(), UserView.from(message.getSender()),
                    message.getProduct() == null ? null : ProductView.from(message.getProduct()));
        }
    }
    public record Success(boolean success, String message) {}
}
