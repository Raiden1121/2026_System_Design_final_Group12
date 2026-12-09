package edu.ncu.systemdesign.auth;

import edu.ncu.systemdesign.common.AppException;
import edu.ncu.systemdesign.common.JwtService;
import edu.ncu.systemdesign.common.UploadStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;

@Service
public class AuthService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String RESET_SENT = "如果信箱存在，密碼重設連結已寄出。";
    private final MemberRepository users;
    private final PasswordEncoder passwords;
    private final JwtService jwt;
    private final MailGateway mail;
    private final UploadStorage uploads;
    private final String frontendUrl;

    public AuthService(MemberRepository users, PasswordEncoder passwords, JwtService jwt,
            MailGateway mail, UploadStorage uploads, @Value("${app.frontend-url}") String frontendUrl) {
        this.users = users;
        this.passwords = passwords;
        this.jwt = jwt;
        this.mail = mail;
        this.uploads = uploads;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
    }

    @Transactional
    public AuthDtos.Message register(AuthDtos.Register request) {
        if (blank(request.email()) || blank(request.password()) || blank(request.name())
                || blank(request.studentId())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Missing required fields");
        }
        String email = normalizeEmail(request.email());
        String studentId = request.studentId().trim();
        if (users.findByEmail(email).isPresent()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Email already registered");
        }
        if (users.findByStudentId(studentId).isPresent()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Student ID already registered");
        }
        mail.ensureReady();
        String rawToken = randomToken();
        Member user = new Member();
        user.setEmail(email);
        user.setPassword(passwords.encode(request.password()));
        user.setName(request.name().trim());
        user.setStudentId(studentId);
        user.setDepartment(request.department());
        user.setPhone(request.phone());
        user.setGender(request.gender());
        user.setAvatar(request.avatar());
        user.setVerified(false);
        user.setVerificationToken(hash(rawToken));
        users.saveAndFlush(user);
        mail.sendVerification(email, frontendUrl + "/#verify-email=" + rawToken);
        return new AuthDtos.Message("註冊成功！請至您的信箱收取驗證信，完成開通即可登入。");
    }

    @Transactional(readOnly = true)
    public AuthDtos.LoginResult login(AuthDtos.Credentials request) {
        if (blank(request.email()) || blank(request.password())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "請提供帳號與密碼");
        }
        Member user = users.findByEmail(normalizeEmail(request.email()))
                .or(() -> users.findByStudentId(request.email().trim()))
                .orElseThrow(() -> new AppException(HttpStatus.BAD_REQUEST, "User not found"));
        if (!passwords.matches(request.password(), user.getPassword())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Invalid password");
        }
        if (!user.isVerified()) {
            throw new AppException(HttpStatus.FORBIDDEN, "請先至您的信箱收取驗證信，完成註冊驗證才能登入");
        }
        return new AuthDtos.LoginResult(jwt.issue(user.getId()), AuthDtos.UserView.from(user));
    }

    @Transactional
    public AuthDtos.Message verify(AuthDtos.Token request) {
        if (blank(request.token())) throw new AppException(HttpStatus.BAD_REQUEST, "無效的驗證連結");
        Member user = users.findByVerificationTokenAndVerifiedFalse(hash(request.token()))
                .orElseThrow(() -> new AppException(HttpStatus.BAD_REQUEST, "驗證連結無效或帳號已驗證"));
        user.setVerified(true);
        user.setVerificationToken(null);
        return new AuthDtos.Message("信箱驗證成功，您現在可以登入了！");
    }

    @Transactional
    public AuthDtos.Message forgot(AuthDtos.Email request) {
        if (blank(request.email())) throw new AppException(HttpStatus.BAD_REQUEST, "請提供電子郵件");
        mail.ensureReady();
        users.findByEmail(normalizeEmail(request.email())).ifPresent(user -> {
            String rawToken = randomToken();
            user.setResetPasswordToken(hash(rawToken));
            user.setResetPasswordExpires(Instant.now().plusSeconds(3600));
            users.saveAndFlush(user);
            mail.sendPasswordReset(user.getEmail(), frontendUrl + "/#reset-password=" + rawToken);
        });
        return new AuthDtos.Message(RESET_SENT);
    }

    @Transactional
    public AuthDtos.Message reset(AuthDtos.Reset request) {
        if (blank(request.token()) || blank(request.newPassword())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "請提供必要的資訊");
        }
        if (request.newPassword().length() < 6) {
            throw new AppException(HttpStatus.BAD_REQUEST, "密碼長度必須至少為 6 個字元");
        }
        Member user = users.findByResetPasswordTokenAndResetPasswordExpiresAfter(hash(request.token()), Instant.now())
                .orElseThrow(() -> new AppException(HttpStatus.BAD_REQUEST, "重設連結無效或已過期"));
        user.setPassword(passwords.encode(request.newPassword()));
        user.setResetPasswordToken(null);
        user.setResetPasswordExpires(null);
        return new AuthDtos.Message("密碼重設成功，請使用新密碼登入");
    }

    @Transactional(readOnly = true)
    public AuthDtos.UserView me(int id) {
        return AuthDtos.UserView.from(users.findById(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "User not found")));
    }

    @Transactional(readOnly = true)
    public AuthDtos.PublicUserView publicUser(int id) {
        return AuthDtos.PublicUserView.from(users.findById(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "User not found")));
    }

    @Transactional
    public AuthDtos.UserView update(int id, String name, String department, String phone,
            String gender, MultipartFile avatar) {
        Member user = users.findById(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "User not found"));
        if (name != null) {
            if (name.isBlank()) throw new AppException(HttpStatus.BAD_REQUEST, "姓名不可為空");
            user.setName(name.trim());
        }
        if (department != null) user.setDepartment(department);
        if (phone != null) user.setPhone(phone);
        if (gender != null) user.setGender(gender);
        if (avatar != null) {
            String newPath = uploads.save(avatar);
            user.setAvatar(newPath);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) uploads.delete(newPath);
                }
            });
        }
        users.saveAndFlush(user);
        return AuthDtos.UserView.from(user);
    }

    public static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    public static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    public static boolean blank(String value) { return value == null || value.isBlank(); }
    public static String normalizeEmail(String email) { return email.trim().toLowerCase(java.util.Locale.ROOT); }
}
