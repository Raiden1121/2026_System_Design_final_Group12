package edu.ncu.systemdesign.chat;

import edu.ncu.systemdesign.common.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/chat")
public class ChatController {
    private final ChatService chats;
    private final CurrentUser currentUser;

    public ChatController(ChatService chats, CurrentUser currentUser) {
        this.chats = chats;
        this.currentUser = currentUser;
    }

    @GetMapping
    List<ChatDtos.Summary> list() { return chats.list(currentUser.id()); }

    @GetMapping("/{chatId}/messages")
    List<ChatDtos.MessageView> messages(@PathVariable int chatId) {
        return chats.messages(currentUser.id(), chatId);
    }

    @PostMapping(value = "/initiate", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ChatDtos.ChatView> initiate(@RequestBody ChatDtos.InitiateRequest request) {
        ChatDtos.Initiation result = chats.initiate(currentUser.id(), request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.chat());
    }

    @PostMapping(value = "/{chatId}/messages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<ChatDtos.MessageView> send(@PathVariable int chatId,
            @RequestParam(required = false) String content,
            @RequestParam(required = false) MultipartFile image,
            @RequestParam(required = false) Integer productId) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(chats.send(currentUser.id(), chatId, content, image, productId));
    }

    @PutMapping("/{chatId}/read")
    ChatDtos.Success markRead(@PathVariable int chatId) {
        return chats.markRead(currentUser.id(), chatId);
    }

    @DeleteMapping("/{chatId}")
    ChatDtos.Success delete(@PathVariable int chatId) {
        return chats.delete(currentUser.id(), chatId);
    }
}
