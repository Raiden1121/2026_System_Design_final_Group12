package edu.ncu.systemdesign.auth;

import edu.ncu.systemdesign.common.AppException;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

public class SmtpMailGateway implements MailGateway {
    private final JavaMailSender sender;
    private final String from;

    public SmtpMailGateway(JavaMailSender sender, String from) {
        this.sender = sender;
        this.from = from;
    }

    @Override
    public void sendVerification(String email, String link) {
        send(email, "【中央二手拍】信箱驗證", "請開啟以下連結完成信箱驗證：\n" + link);
    }

    @Override
    public void sendPasswordReset(String email, String link) {
        send(email, "【中央二手拍】密碼重設請求", "請在一小時內開啟以下連結重設密碼：\n" + link);
    }

    private void send(String to, String subject, String body) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(body);
        try {
            sender.send(message);
        } catch (MailException error) {
            throw new AppException(HttpStatus.SERVICE_UNAVAILABLE, "郵件服務暫時無法使用");
        }
    }
}
