package edu.ncu.systemdesign;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.auth.MemberRepository;
import edu.ncu.systemdesign.chat.ChatRepository;
import edu.ncu.systemdesign.chat.MessageRepository;
import edu.ncu.systemdesign.common.JwtService;
import edu.ncu.systemdesign.notification.NotificationRepository;
import edu.ncu.systemdesign.product.Item;
import edu.ncu.systemdesign.product.ItemRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt-secret=testing-only-secret-with-32-characters")
@AutoConfigureMockMvc
class ChatApiTest {
    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final Path UPLOADS = tempUploads();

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
        try { return Files.createTempDirectory("chat-api-uploads-"); }
        catch (IOException error) { throw new IllegalStateException(error); }
    }

    @AfterAll static void close() throws IOException { POSTGRES.close(); }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JwtService jwt;
    @Autowired MemberRepository users;
    @Autowired ItemRepository products;
    @Autowired ChatRepository chats;
    @Autowired MessageRepository messages;
    @Autowired NotificationRepository notifications;

    @BeforeEach void clearData() {
        notifications.deleteAll();
        messages.deleteAll();
        chats.deleteAll();
        products.deleteAll();
        users.deleteAll();
    }

    private Member user(String name) {
        Member user = new Member();
        user.setEmail(name + "@example.invalid");
        user.setStudentId(name);
        user.setName(name);
        user.setPassword("unused");
        user.setVerified(true);
        return users.saveAndFlush(user);
    }

    private Item product(Member seller) {
        Item product = new Item();
        product.setSeller(seller);
        product.setTitle("測試書籍");
        product.setPrice(120);
        product.setDescription("聊天分享用商品");
        product.setCategory("書籍");
        return products.saveAndFlush(product);
    }

    private String bearer(Member user) { return "Bearer " + jwt.issue(user.getId()); }

    private JsonNode body(org.springframework.test.web.servlet.MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    private int initiate(Member actor, Member target) throws Exception {
        JsonNode result = body(mvc.perform(post("/api/chat/initiate")
                        .header("Authorization", bearer(actor)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetUserId\":" + target.getId() + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.participants.length()").value(2))
                .andReturn());
        return result.path("id").asInt();
    }

    @Test
    void initiateReusesConversationAndRejectsInvalidTargets() throws Exception {
        Member buyer = user("buyer");
        Member seller = user("seller");
        mvc.perform(post("/api/chat/initiate").header("Authorization", bearer(buyer))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/chat/initiate").header("Authorization", bearer(buyer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetUserId\":" + buyer.getId() + "}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/chat/initiate").header("Authorization", bearer(buyer))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"targetUserId\":999999}"))
                .andExpect(status().isNotFound());
        int id = initiate(buyer, seller);
        mvc.perform(post("/api/chat/initiate").header("Authorization", bearer(seller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetUserId\":" + buyer.getId() + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        assertThat(chats.count()).isEqualTo(1);
        mvc.perform(get("/api/chat").header("Authorization", bearer(buyer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].partnerId").value(seller.getId()))
                .andExpect(jsonPath("$[0].unread").value(0));
    }

    @Test
    void textImageAndProductMessagesAppearWithUnreadAndOneNotice() throws Exception {
        Member buyer = user("buyer");
        Member seller = user("seller");
        Item product = product(seller);
        int chatId = initiate(buyer, seller);
        mvc.perform(multipart("/api/chat/{id}/messages", chatId)
                        .param("content", "  您好  ").header("Authorization", bearer(buyer)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.content").value("您好"))
                .andExpect(jsonPath("$.sender.name").value("buyer"));
        JsonNode image = body(mvc.perform(multipart("/api/chat/{id}/messages", chatId)
                        .file(new MockMultipartFile("image", "chat.png", "image/png", ImageFixtures.png()))
                        .header("Authorization", bearer(buyer)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.image").isNotEmpty())
                .andReturn());
        String imagePath = image.path("image").asText();
        mvc.perform(get(imagePath)).andExpect(status().isOk());
        mvc.perform(multipart("/api/chat/{id}/messages", chatId)
                        .param("productId", String.valueOf(product.getId()))
                        .header("Authorization", bearer(buyer)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.product.title").value("測試書籍"));
        mvc.perform(get("/api/chat/{id}/messages", chatId).header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].content").value("您好"));
        mvc.perform(get("/api/chat").header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].lastMsg").value("📦 分享了商品"))
                .andExpect(jsonPath("$[0].unread").value(3));
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(seller.getId())).hasSize(1);
        mvc.perform(put("/api/chat/{id}/read", chatId).header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        mvc.perform(get("/api/chat").header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].unread").value(0));
        assertThat(messages.findByChatIdOrderByCreatedAtAsc(chatId)).allMatch(message -> message.isRead());
    }

    @Test
    void nonparticipantCannotReadSendMarkReadOrDeleteAndDeleteRemovesMessages() throws Exception {
        Member buyer = user("buyer");
        Member seller = user("seller");
        Member stranger = user("stranger");
        int id = initiate(buyer, seller);
        mvc.perform(multipart("/api/chat/{id}/messages", id).param("content", "   ")
                        .header("Authorization", bearer(buyer))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/chat/{id}/messages", id).header("Authorization", bearer(stranger)))
                .andExpect(status().isForbidden());
        mvc.perform(multipart("/api/chat/{id}/messages", id).param("content", "偷送")
                        .header("Authorization", bearer(stranger))).andExpect(status().isForbidden());
        mvc.perform(put("/api/chat/{id}/read", id).header("Authorization", bearer(stranger)))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/chat/{id}", id).header("Authorization", bearer(stranger)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/chat").header("Authorization", bearer(stranger)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        mvc.perform(multipart("/api/chat/{id}/messages", id).param("content", "測試刪除")
                        .header("Authorization", bearer(buyer))).andExpect(status().isCreated());
        JsonNode uploaded = body(mvc.perform(multipart("/api/chat/{id}/messages", id)
                        .file(new MockMultipartFile("image", "delete.png", "image/png", ImageFixtures.png()))
                        .header("Authorization", bearer(buyer)))
                .andExpect(status().isCreated()).andReturn());
        Path imageFile = UPLOADS.resolve(uploaded.path("image").asText().substring("/uploads/".length()));
        assertThat(Files.exists(imageFile)).isTrue();
        mvc.perform(delete("/api/chat/{id}", id).header("Authorization", bearer(seller)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        assertThat(chats.count()).isZero();
        assertThat(messages.count()).isZero();
        assertThat(Files.exists(imageFile)).isFalse();
    }

    @Test
    void messageNoticePrioritizesSharedProductThenImageOverText() throws Exception {
        Member buyer = user("buyer");
        Member seller = user("seller");
        Item product = product(seller);
        int id = initiate(buyer, seller);
        mvc.perform(multipart("/api/chat/{id}/messages", id)
                        .param("content", "請看這個商品")
                        .param("productId", String.valueOf(product.getId()))
                        .header("Authorization", bearer(buyer))).andExpect(status().isCreated());
        var first = notifications.findByUserIdOrderByCreatedAtDesc(seller.getId()).get(0);
        assertThat(first.getContent()).contains("📦 分享了商品");
        first.setRead(true);
        notifications.saveAndFlush(first);
        mvc.perform(multipart("/api/chat/{id}/messages", id)
                        .file(new MockMultipartFile("image", "chat.png", "image/png", ImageFixtures.png()))
                        .param("content", "請看照片")
                        .header("Authorization", bearer(buyer))).andExpect(status().isCreated());
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(seller.getId()).get(0).getContent())
                .contains("📷 傳送了圖片");
    }
}
