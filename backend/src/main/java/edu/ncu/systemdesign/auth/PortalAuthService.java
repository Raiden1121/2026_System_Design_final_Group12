package edu.ncu.systemdesign.auth;

import edu.ncu.systemdesign.common.AppException;
import edu.ncu.systemdesign.common.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PortalAuthService {
    private final MemberRepository users;
    private final PasswordEncoder passwords;
    private final JwtService jwt;

    public PortalAuthService(MemberRepository users, PasswordEncoder passwords, JwtService jwt) {
        this.users = users;
        this.passwords = passwords;
        this.jwt = jwt;
    }

    @Transactional
    public String login(PortalOAuthClient.Profile profile) {
        if (AuthService.blank(profile.studentId()) || AuthService.blank(profile.chineseName())) {
            throw new AppException(HttpStatus.BAD_GATEWAY, "Portal 用戶資料不完整");
        }
        String studentId = profile.studentId().trim();
        String email = AuthService.blank(profile.email())
                ? studentId + "@cc.ncu.edu.tw" : AuthService.normalizeEmail(profile.email());
        Member user = users.findByStudentId(studentId).orElse(null);
        if (user != null && !user.getEmail().equalsIgnoreCase(email)) {
            throw new AppException(HttpStatus.CONFLICT, "Portal 身分與既有帳號不符");
        }
        if (user == null) {
            if (users.findByEmail(email).isPresent()) {
                throw new AppException(HttpStatus.CONFLICT, "Portal 身分與既有帳號不符");
            }
            user = new Member();
            user.setStudentId(studentId);
            user.setEmail(email);
            user.setPassword(passwords.encode(AuthService.randomToken()));
            user.setAvatar("👤");
        } else if (!user.isVerified()) {
            // A matching pending registration may have been created by someone who knows
            // the student's public identity. Never activate its chosen password.
            user.setPassword(passwords.encode(AuthService.randomToken()));
            user.setResetPasswordToken(null);
            user.setResetPasswordExpires(null);
        }
        user.setName(profile.chineseName());
        user.setVerified(true);
        user.setVerificationToken(null);
        users.saveAndFlush(user);
        return jwt.issue(user.getId());
    }
}
