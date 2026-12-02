package edu.ncu.systemdesign.report;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ncu.systemdesign.auth.User;
import edu.ncu.systemdesign.auth.UserRepository;
import edu.ncu.systemdesign.common.AppException;
import edu.ncu.systemdesign.notification.Notification;
import edu.ncu.systemdesign.notification.NotificationRepository;
import edu.ncu.systemdesign.product.Product;
import edu.ncu.systemdesign.product.ProductRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
public class ReportService {
    private final ReportRepository reports;
    private final NotificationRepository notifications;
    private final ProductRepository products;
    private final UserRepository users;
    private final ObjectMapper json;

    public ReportService(ReportRepository reports, NotificationRepository notifications,
            ProductRepository products, UserRepository users, ObjectMapper json) {
        this.reports = reports;
        this.notifications = notifications;
        this.products = products;
        this.users = users;
        this.json = json;
    }

    @Transactional
    public ReportDtos.Created create(int userId, ReportDtos.Request request) {
        if (request.productId() == null || request.reason() == null || request.reason().isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "請提供商品ID和檢舉原因");
        }
        Product product = products.findById(request.productId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "商品不存在"));
        if (product.isDeleted()) throw new AppException(HttpStatus.NOT_FOUND, "商品不存在");
        if (product.getSeller().getId().equals(userId)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "無法檢舉自己的商品");
        }
        User user = users.findById(userId)
                .orElseThrow(() -> new AppException(HttpStatus.UNAUTHORIZED, "需要登入"));
        Report report = new Report();
        report.setUser(user);
        report.setProduct(product);
        report.setReason(request.reason().trim());
        reports.saveAndFlush(report);

        Notification notice = new Notification();
        notice.setUser(product.getSeller());
        notice.setType("report");
        notice.setTitle("商品被檢舉");
        notice.setContent("您的商品「" + product.getTitle() + "」被檢舉，原因：" + report.getReason());
        try {
            notice.setData(json.writeValueAsString(Map.of("productId", product.getId(),
                    "reason", report.getReason())));
        } catch (JsonProcessingException error) {
            throw new IllegalStateException(error);
        }
        notifications.saveAndFlush(notice);
        return new ReportDtos.Created("檢舉已送出，我們會盡快處理", ReportDtos.ReportView.from(report));
    }
}
