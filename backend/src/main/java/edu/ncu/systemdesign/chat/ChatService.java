package edu.ncu.systemdesign.chat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.auth.MemberRepository;
import edu.ncu.systemdesign.common.AppException;
import edu.ncu.systemdesign.common.UploadStorage;
import edu.ncu.systemdesign.notification.Notification;
import edu.ncu.systemdesign.notification.NotificationRepository;
import edu.ncu.systemdesign.notification.NotificationService;
import edu.ncu.systemdesign.product.Item;
import edu.ncu.systemdesign.product.ItemRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Service
public class ChatService {
    private static final Logger LOG = LoggerFactory.getLogger(ChatService.class);
    private final ChatRepository chats;
    private final MessageRepository messages;
    private final MemberRepository users;
    private final ItemRepository products;
    private final NotificationRepository notices;
    private final NotificationService notifications;
    private final UploadStorage uploads;
    private final ObjectMapper json;

    public ChatService(ChatRepository chats, MessageRepository messages, MemberRepository users,
            ItemRepository products, NotificationRepository notices, NotificationService notifications,
            UploadStorage uploads, ObjectMapper json) {
        this.chats = chats;
        this.messages = messages;
        this.users = users;
        this.products = products;
        this.notices = notices;
        this.notifications = notifications;
        this.uploads = uploads;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public List<ChatDtos.Summary> list(int userId) {
        return chats.findForUser(userId).stream().map(chat -> {
            Member partner = chat.getParticipants().stream().filter(user -> !user.getId().equals(userId))
                    .findFirst().orElse(null);
            Message last = messages.findTopByChatIdOrderByCreatedAtDescIdDesc(chat.getId()).orElse(null);
            String preview = last == null ? "" : listPreview(last);
            return new ChatDtos.Summary(chat.getId(), partner == null ? 0 : partner.getId(),
                    partner == null ? "Unknown" : partner.getName(), partner == null ? null : partner.getAvatar(),
                    partner == null ? null : partner.getDepartment(), preview,
                    last == null ? chat.getCreatedAt() : last.getCreatedAt(),
                    messages.countByChatIdAndReadFalseAndSenderIdNot(chat.getId(), userId));
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<ChatDtos.MessageView> messages(int userId, int chatId) {
        requireParticipant(userId, chatId);
        return messages.findByChatIdOrderByCreatedAtAsc(chatId).stream().map(ChatDtos.MessageView::from).toList();
    }

    @Transactional
    public ChatDtos.Initiation initiate(int userId, ChatDtos.InitiateRequest request) {
        if (request == null || request.targetUserId() == null || request.targetUserId() <= 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "請提供對話對象 ID");
        }
        int targetId = request.targetUserId();
        if (targetId == userId) throw new AppException(HttpStatus.BAD_REQUEST, "不能與自己開始對話");

        // Lock both users in stable order so simultaneous initiations cannot create duplicate chats.
        Member lower = users.findLockedById(Math.min(userId, targetId))
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "找不到用戶"));
        Member higher = users.findLockedById(Math.max(userId, targetId))
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "找不到用戶"));
        Member actor = lower.getId().equals(userId) ? lower : higher;
        Member target = lower.getId().equals(targetId) ? lower : higher;
        Chat existing = chats.findBetween(userId, targetId).orElse(null);
        if (existing != null) return new ChatDtos.Initiation(view(existing), false);

        Chat chat = new Chat();
        chat.getParticipants().add(actor);
        chat.getParticipants().add(target);
        return new ChatDtos.Initiation(view(chats.saveAndFlush(chat)), true);
    }

    @Transactional
    public ChatDtos.MessageView send(int userId, int chatId, String content, MultipartFile image, Integer productId) {
        Chat chat = requireParticipant(userId, chatId);
        String trimmed = content == null || content.isBlank() ? null : content.trim();
        boolean hasImage = image != null && !image.isEmpty();
        if (trimmed == null && !hasImage && productId == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "請提供訊息、圖片或商品");
        }
        Item product = null;
        if (productId != null) {
            product = products.findById(productId)
                    .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "找不到商品"));
            if (product.isDeleted()) throw new AppException(HttpStatus.NOT_FOUND, "找不到商品");
        }
        Member sender = chat.getParticipants().stream().filter(user -> user.getId().equals(userId))
                .findFirst().orElseThrow();
        Member recipient = chat.getParticipants().stream().filter(user -> !user.getId().equals(userId))
                .findFirst().orElse(null);

        String imagePath = hasImage ? uploads.save(image) : null;
        if (imagePath != null) afterRollbackDelete(imagePath);
        Message message = new Message();
        message.setChat(chat);
        message.setSender(sender);
        message.setContent(trimmed);
        message.setImage(imagePath);
        message.setProduct(product);
        messages.saveAndFlush(message);
        chats.touch(chatId);

        if (recipient != null && !hasUnreadMessageNotice(recipient.getId(), chatId)) {
            notifications.create(recipient, "message", "新訊息",
                    sender.getName() + ": " + preview(trimmed, imagePath, product), Map.of("chatId", chatId));
        }
        return ChatDtos.MessageView.from(message);
    }

    @Transactional
    public ChatDtos.Success markRead(int userId, int chatId) {
        requireParticipant(userId, chatId);
        messages.markRead(chatId, userId);
        return new ChatDtos.Success(true, null);
    }

    @Transactional
    public ChatDtos.Success delete(int userId, int chatId) {
        Chat chat = requireParticipant(userId, chatId);
        List<String> images = messages.findImagePathsByChatId(chatId);
        messages.deleteForChat(chatId);
        chats.delete(chat);
        afterCommitDelete(images);
        return new ChatDtos.Success(true, "Chat deleted successfully");
    }

    private Chat requireParticipant(int userId, int chatId) {
        Chat chat = chats.findById(chatId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "找不到對話"));
        if (chat.getParticipants().stream().noneMatch(user -> user.getId().equals(userId))) {
            throw new AppException(HttpStatus.FORBIDDEN, "無權存取此對話");
        }
        return chat;
    }

    private boolean hasUnreadMessageNotice(int userId, int chatId) {
        for (Notification notice : notices.findByUserIdAndTypeAndReadFalse(userId, "message")) {
            try {
                if (json.readTree(notice.getData()).path("chatId").asInt(-1) == chatId) return true;
            } catch (JsonProcessingException | IllegalArgumentException error) {
                LOG.warn("Skipping malformed chat notification {}", notice.getId());
            }
        }
        return false;
    }

    private static String preview(String content, String image, Item product) {
        if (product != null) return "📦 分享了商品";
        if (image != null) return "📷 傳送了圖片";
        if (content != null && !content.isBlank()) return content.length() > 30 ? content.substring(0, 30) : content;
        return "";
    }

    private static String listPreview(Message message) {
        if (message.getContent() != null && !message.getContent().isBlank()) return message.getContent();
        if (message.getImage() != null) return "📷 傳送了圖片";
        if (message.getProduct() != null) return "📦 分享了商品";
        return "";
    }

    private void afterRollbackDelete(String path) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) deleteFile(path);
            }
        });
    }

    private void afterCommitDelete(List<String> paths) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { paths.forEach(ChatService.this::deleteFile); }
        });
    }

    private void deleteFile(String path) {
        try { uploads.delete(path); }
        catch (RuntimeException error) { LOG.warn("Could not remove chat image {}", path, error); }
    }

    private static ChatDtos.ChatView view(Chat chat) {
        return new ChatDtos.ChatView(chat.getId(), chat.getParticipants().stream()
                .sorted(Comparator.comparing(Member::getId)).map(ChatDtos.UserView::from).toList(),
                chat.getCreatedAt(), chat.getUpdatedAt());
    }
}
