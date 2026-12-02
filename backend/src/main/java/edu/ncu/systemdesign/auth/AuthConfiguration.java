package edu.ncu.systemdesign.auth;

import edu.ncu.systemdesign.common.AppException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class AuthConfiguration {
    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(10); }

    @Bean
    MailGateway mailGateway(@Value("${app.smtp.host:}") String host,
            @Value("${app.smtp.port:587}") int port,
            @Value("${app.smtp.username:}") String username,
            @Value("${app.smtp.password:}") String password,
            @Value("${app.smtp.from:}") String from,
            @Value("${app.smtp.starttls:true}") boolean starttls) {
        if (host.isBlank()) {
            return new MailGateway() {
                @Override public void ensureReady() {
                    throw new AppException(HttpStatus.SERVICE_UNAVAILABLE, "郵件服務尚未設定");
                }
                @Override public void sendVerification(String email, String link) { ensureReady(); }
                @Override public void sendPasswordReset(String email, String link) { ensureReady(); }
            };
        }
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(host);
        sender.setPort(port);
        sender.setUsername(username);
        sender.setPassword(password);
        var properties = sender.getJavaMailProperties();
        properties.put("mail.smtp.auth", Boolean.toString(!username.isBlank() && !password.isBlank()));
        properties.put("mail.smtp.starttls.enable", Boolean.toString(starttls));
        properties.put("mail.smtp.connectiontimeout", "5000");
        properties.put("mail.smtp.timeout", "5000");
        properties.put("mail.smtp.writetimeout", "5000");
        return new SmtpMailGateway(sender, from.isBlank() ? username : from);
    }
}
