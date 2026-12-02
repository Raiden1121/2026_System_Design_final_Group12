package edu.ncu.systemdesign.auth;

import edu.ncu.systemdesign.common.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;
    private final CurrentUser currentUser;

    public AuthController(AuthService auth, CurrentUser currentUser) {
        this.auth = auth;
        this.currentUser = currentUser;
    }

    @PostMapping("/register")
    ResponseEntity<AuthDtos.Message> register(@RequestBody AuthDtos.Register body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(auth.register(body));
    }

    @PostMapping("/login")
    AuthDtos.LoginResult login(@RequestBody AuthDtos.Credentials body) { return auth.login(body); }

    @PostMapping("/forgot-password")
    AuthDtos.Message forgot(@RequestBody AuthDtos.Email body) { return auth.forgot(body); }

    @PostMapping("/reset-password")
    AuthDtos.Message reset(@RequestBody AuthDtos.Reset body) { return auth.reset(body); }

    @PostMapping("/verify-email")
    AuthDtos.Message verify(@RequestBody AuthDtos.Token body) { return auth.verify(body); }

    @GetMapping("/me")
    AuthDtos.UserView me() { return auth.me(currentUser.id()); }

    @PutMapping(value = "/update", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    AuthDtos.UserView update(@RequestParam(required = false) String name,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) String gender,
            @RequestPart(required = false) MultipartFile avatar) {
        return auth.update(currentUser.id(), name, department, phone, gender, avatar);
    }

    @GetMapping("/users/{id}")
    AuthDtos.PublicUserView publicUser(@PathVariable int id) { return auth.publicUser(id); }
}
