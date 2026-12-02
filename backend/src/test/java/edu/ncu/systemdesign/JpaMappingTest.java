package edu.ncu.systemdesign;

import edu.ncu.systemdesign.auth.User;
import edu.ncu.systemdesign.auth.UserRepository;
import edu.ncu.systemdesign.chat.Chat;
import edu.ncu.systemdesign.chat.ChatRepository;
import edu.ncu.systemdesign.chat.Message;
import edu.ncu.systemdesign.chat.MessageRepository;
import edu.ncu.systemdesign.favorite.Favorite;
import edu.ncu.systemdesign.favorite.FavoriteRepository;
import edu.ncu.systemdesign.notification.Notification;
import edu.ncu.systemdesign.notification.NotificationRepository;
import edu.ncu.systemdesign.product.Product;
import edu.ncu.systemdesign.product.ProductRepository;
import edu.ncu.systemdesign.rating.Rating;
import edu.ncu.systemdesign.rating.RatingRepository;
import edu.ncu.systemdesign.report.Report;
import edu.ncu.systemdesign.report.ReportRepository;
import edu.ncu.systemdesign.transaction.Transaction;
import edu.ncu.systemdesign.transaction.TransactionRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "app.jwt-secret=testing-only-secret-with-32-characters")
class JpaMappingTest {
    private static final EmbeddedPostgres POSTGRES = startPostgres();

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
    }

    private static EmbeddedPostgres startPostgres() {
        try {
            return EmbeddedPostgres.builder().start();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterAll
    static void stopPostgres() throws IOException {
        POSTGRES.close();
    }

    @Autowired UserRepository users;
    @Autowired ProductRepository products;
    @Autowired ChatRepository chats;
    @Autowired MessageRepository messages;
    @Autowired NotificationRepository notifications;
    @Autowired FavoriteRepository favorites;
    @Autowired ReportRepository reports;
    @Autowired TransactionRepository transactions;
    @Autowired RatingRepository ratings;

    @Test
    @Transactional
    void persistsAllNineModelsAndTheirLinks() {
        User seller = new User();
        seller.setEmail("seller@example.invalid");
        seller.setPassword("!disabled!");
        seller.setName("Seller");
        seller = users.saveAndFlush(seller);

        User buyer = new User();
        buyer.setEmail("buyer@example.invalid");
        buyer.setPassword("!disabled!");
        buyer.setName("Buyer");
        buyer = users.saveAndFlush(buyer);

        Product product = new Product();
        product.setTitle("Book");
        product.setPrice(250);
        product.setDescription("Demo");
        product.setImages("[]");
        product.setCategory("Textbooks");
        product.setSeller(seller);
        product = products.saveAndFlush(product);

        Chat chat = new Chat();
        chat.getParticipants().add(seller);
        chat.getParticipants().add(buyer);
        chat.getDeletedBy().add(buyer);
        chat = chats.saveAndFlush(chat);

        Message message = new Message();
        message.setContent("Hello");
        message.setChat(chat);
        message.setSender(buyer);
        message.setProduct(product);
        message = messages.saveAndFlush(message);

        Notification notification = new Notification();
        notification.setUser(seller);
        notification.setType("message");
        notification.setTitle("New message");
        notification.setContent("Hello");
        notification.setData("{\"chatId\":" + chat.getId() + "}");
        notification = notifications.saveAndFlush(notification);

        Favorite favorite = new Favorite();
        favorite.setUser(buyer);
        favorite.setProduct(product);
        favorite = favorites.saveAndFlush(favorite);

        Report report = new Report();
        report.setUser(buyer);
        report.setProduct(product);
        report.setReason("Demo report");
        report = reports.saveAndFlush(report);

        Transaction transaction = new Transaction();
        transaction.setProduct(product);
        transaction.setBuyer(buyer);
        transaction.setSeller(seller);
        transaction = transactions.saveAndFlush(transaction);

        Rating rating = new Rating();
        rating.setTransaction(transaction);
        rating.setRater(buyer);
        rating.setRatedUser(seller);
        rating.setScore(5);
        rating = ratings.saveAndFlush(rating);

        assertThat(products.findById(product.getId()).orElseThrow().getSeller().getId()).isEqualTo(seller.getId());
        assertThat(chats.findById(chat.getId()).orElseThrow().getParticipants()).hasSize(2);
        assertThat(chats.findById(chat.getId()).orElseThrow().getDeletedBy()).contains(buyer);
        assertThat(messages.findById(message.getId()).orElseThrow().getProduct().getId()).isEqualTo(product.getId());
        assertThat(notifications.findById(notification.getId()).orElseThrow().getData()).contains("chatId");
        assertThat(favorites.findById(favorite.getId()).orElseThrow().getUser().getId()).isEqualTo(buyer.getId());
        assertThat(reports.findById(report.getId()).orElseThrow().getProduct().getId()).isEqualTo(product.getId());
        assertThat(transactions.findById(transaction.getId()).orElseThrow().getBuyer().getId()).isEqualTo(buyer.getId());
        assertThat(ratings.findById(rating.getId()).orElseThrow().getRatedUser().getId()).isEqualTo(seller.getId());
    }
}
