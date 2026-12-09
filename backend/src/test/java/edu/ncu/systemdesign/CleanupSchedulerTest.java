package edu.ncu.systemdesign;

import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.auth.MemberRepository;
import edu.ncu.systemdesign.chat.Chat;
import edu.ncu.systemdesign.chat.ChatRepository;
import edu.ncu.systemdesign.chat.Message;
import edu.ncu.systemdesign.chat.MessageRepository;
import edu.ncu.systemdesign.common.CleanupScheduler;
import edu.ncu.systemdesign.common.UploadStorage;
import edu.ncu.systemdesign.notification.Notification;
import edu.ncu.systemdesign.notification.NotificationRepository;
import edu.ncu.systemdesign.product.Item;
import edu.ncu.systemdesign.product.ItemImage;
import edu.ncu.systemdesign.product.ItemImageRepository;
import edu.ncu.systemdesign.product.ItemRepository;
import edu.ncu.systemdesign.transaction.Transaction;
import edu.ncu.systemdesign.transaction.TransactionRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "app.jwt-secret=testing-only-secret-with-32-characters")
@Import(CleanupSchedulerTest.FixedClock.class)
class CleanupSchedulerTest {
    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final Path UPLOADS = tempUploads();
    private static final Instant NOW = Instant.parse("2026-12-02T19:00:00Z");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("app.upload-dir", UPLOADS::toString);
    }

    private static EmbeddedPostgres startPostgres() {
        try { return EmbeddedPostgres.builder().start(); }
        catch (IOException error) { throw new IllegalStateException(error); }
    }

    private static Path tempUploads() {
        try { return Files.createTempDirectory("cleanup-uploads-"); }
        catch (IOException error) { throw new IllegalStateException(error); }
    }

    @AfterAll static void close() throws IOException { POSTGRES.close(); }

    @TestConfiguration
    static class FixedClock {
        @Bean @Primary Clock cleanupTestClock() { return Clock.fixed(NOW, ZoneOffset.UTC); }
    }

    @Autowired CleanupScheduler scheduler;
    @Autowired JdbcTemplate jdbc;
    @Autowired UploadStorage uploads;
    @Autowired MemberRepository users;
    @Autowired ItemRepository products;
    @Autowired ItemImageRepository itemImages;
    @Autowired ChatRepository chats;
    @Autowired MessageRepository messages;
    @Autowired NotificationRepository notices;
    @Autowired TransactionRepository transactions;

    @Test
    void removesOnlyRowsAndFilesStrictlyOlderThanTheirCutoffs() throws Exception {
        Member seller = user("cleanup-seller");
        Member buyer = user("cleanup-buyer");
        Chat chat = new Chat();
        chat.getParticipants().addAll(Set.of(seller, buyer));
        chat = chats.saveAndFlush(chat);

        String oldMessagePath = file("old-message.png");
        String boundaryMessagePath = file("boundary-message.png");
        Message oldMessage = message(chat, seller, oldMessagePath);
        Message boundaryMessage = message(chat, buyer, boundaryMessagePath);
        Instant sevenDaysAgo = NOW.minusSeconds(7L * 24 * 60 * 60);
        timestamp("messages", oldMessage.getId(), "created_at", sevenDaysAgo.minusSeconds(1));
        timestamp("messages", boundaryMessage.getId(), "created_at", sevenDaysAgo);

        Notification oldRead = notice(buyer, true);
        Notification boundaryRead = notice(buyer, true);
        Notification oldUnread = notice(buyer, false);
        timestamp("notifications", oldRead.getId(), "created_at", sevenDaysAgo.minusSeconds(1));
        timestamp("notifications", boundaryRead.getId(), "created_at", sevenDaysAgo);
        timestamp("notifications", oldUnread.getId(), "created_at", sevenDaysAgo.minusSeconds(1));

        String oldProductPath = file("old-product.png");
        String boundaryProductPath = file("boundary-product.png");
        Item oldProduct = product(seller, oldProductPath, true);
        Item boundaryProduct = product(seller, boundaryProductPath, true);
        Item liveProduct = product(seller, file("live-product.png"), false);
        Item invalidProduct = product(seller, "/uploads/invalid-product.png", true);
        invalidProduct.setImages("null");
        products.saveAndFlush(invalidProduct);
        Transaction oldCancelled = transaction(oldProduct, buyer, seller, "cancelled");
        Transaction boundaryCancelled = transaction(boundaryProduct, buyer, seller, "cancelled");
        Transaction oldConfirmed = transaction(liveProduct, buyer, seller, "confirmed");
        Instant thirtyDaysAgo = NOW.minusSeconds(30L * 24 * 60 * 60);
        timestamp("transactions", oldCancelled.getId(), "updated_at", thirtyDaysAgo.minusSeconds(1));
        timestamp("transactions", boundaryCancelled.getId(), "updated_at", thirtyDaysAgo);
        timestamp("transactions", oldConfirmed.getId(), "updated_at", thirtyDaysAgo.minusSeconds(1));
        timestamp("products", oldProduct.getId(), "updated_at", thirtyDaysAgo.minusSeconds(1));
        timestamp("products", boundaryProduct.getId(), "updated_at", thirtyDaysAgo);
        timestamp("products", invalidProduct.getId(), "updated_at", thirtyDaysAgo.minusSeconds(1));

        scheduler.runCleanup();

        assertThat(messages.existsById(oldMessage.getId())).isFalse();
        assertThat(messages.existsById(boundaryMessage.getId())).isTrue();
        assertThat(Files.exists(uploads.root().resolve("old-message.png"))).isFalse();
        assertThat(Files.exists(uploads.root().resolve("boundary-message.png"))).isTrue();
        assertThat(notices.existsById(oldRead.getId())).isFalse();
        assertThat(notices.existsById(boundaryRead.getId())).isTrue();
        assertThat(notices.existsById(oldUnread.getId())).isTrue();
        assertThat(transactions.existsById(oldCancelled.getId())).isFalse();
        assertThat(transactions.existsById(boundaryCancelled.getId())).isTrue();
        assertThat(transactions.existsById(oldConfirmed.getId())).isTrue();
        assertThat(products.findById(oldProduct.getId()).orElseThrow().getImages()).isEqualTo("[]");
        assertThat(itemImages.findByItem_IdOrderByDisplayOrderAsc(oldProduct.getId())).isEmpty();
        assertThat(products.findById(boundaryProduct.getId()).orElseThrow().getImages())
                .contains(boundaryProductPath);
        assertThat(products.findById(liveProduct.getId()).orElseThrow().getImages()).contains("live-product.png");
        assertThat(products.findById(invalidProduct.getId()).orElseThrow().getImages()).isEqualTo("null");
        assertThat(Files.exists(uploads.root().resolve("old-product.png"))).isFalse();
        assertThat(Files.exists(uploads.root().resolve("boundary-product.png"))).isTrue();
    }

    @Test
    void scheduleUsesTaipeiThreeAm() throws Exception {
        Scheduled scheduled = CleanupScheduler.class.getMethod("runCleanup").getAnnotation(Scheduled.class);
        assertThat(scheduled).isNotNull();
        assertThat(scheduled.cron()).isEqualTo("0 0 3 * * *");
        assertThat(scheduled.zone()).isEqualTo("Asia/Taipei");
    }

    private Member user(String name) {
        Member user = new Member();
        user.setEmail(name + "@example.invalid");
        user.setName(name);
        user.setPassword("unused");
        user.setVerified(true);
        return users.saveAndFlush(user);
    }

    private String file(String name) throws IOException {
        Files.write(uploads.root().resolve(name), new byte[] {1, 2, 3});
        return "/uploads/" + name;
    }

    private Message message(Chat chat, Member sender, String path) {
        Message message = new Message();
        message.setChat(chat);
        message.setSender(sender);
        message.setImage(path);
        return messages.saveAndFlush(message);
    }

    private Notification notice(Member user, boolean read) {
        Notification notice = new Notification();
        notice.setUser(user);
        notice.setType("message");
        notice.setTitle("測試");
        notice.setContent("測試");
        notice.setRead(read);
        return notices.saveAndFlush(notice);
    }

    private Item product(Member seller, String path, boolean deleted) {
        Item product = new Item();
        product.setSeller(seller);
        product.setTitle("商品");
        product.setPrice(100);
        product.setDescription("測試");
        product.setCategory("書籍");
        product.setImages("[\"" + path + "\"]");
        product.setDeleted(deleted);
        ItemImage image = new ItemImage();
        image.storeImage(path, "image/png", 0);
        product.addImage(image);
        return products.saveAndFlush(product);
    }

    private Transaction transaction(Item product, Member buyer, Member seller, String status) {
        Transaction transaction = new Transaction();
        transaction.setProduct(product);
        transaction.setBuyer(buyer);
        transaction.setSeller(seller);
        transaction.setStatus(status);
        return transactions.saveAndFlush(transaction);
    }

    private void timestamp(String table, int id, String column, Instant instant) {
        jdbc.update("update " + table + " set " + column + " = ? where id = ?", Timestamp.from(instant), id);
    }
}
