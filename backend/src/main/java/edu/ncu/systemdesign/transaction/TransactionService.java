package edu.ncu.systemdesign.transaction;

import edu.ncu.systemdesign.auth.User;
import edu.ncu.systemdesign.auth.UserRepository;
import edu.ncu.systemdesign.common.AppException;
import edu.ncu.systemdesign.notification.NotificationService;
import edu.ncu.systemdesign.product.Product;
import edu.ncu.systemdesign.product.ProductRepository;
import edu.ncu.systemdesign.product.ProductService;
import edu.ncu.systemdesign.rating.RatingDtos;
import edu.ncu.systemdesign.rating.RatingRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class TransactionService {
    private final TransactionRepository transactions;
    private final ProductRepository products;
    private final ProductService productService;
    private final UserRepository users;
    private final RatingRepository ratings;
    private final NotificationService notifications;

    public TransactionService(TransactionRepository transactions, ProductRepository products,
            ProductService productService, UserRepository users, RatingRepository ratings,
            NotificationService notifications) {
        this.transactions = transactions;
        this.products = products;
        this.productService = productService;
        this.users = users;
        this.ratings = ratings;
        this.notifications = notifications;
    }

    @Transactional
    public TransactionDtos.TransactionView create(int buyerId, TransactionDtos.Request request) {
        if (request == null || request.productId() == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "請提供商品 ID");
        }
        Product product = products.findLockedById(request.productId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "找不到商品"));
        if (product.isDeleted() || !"active".equals(product.getStatus())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "商品已售出或下架");
        }
        if (transactions.existsByProductIdAndStatusIn(product.getId(), List.of("confirmed", "completed"))) {
            throw new AppException(HttpStatus.BAD_REQUEST, "商品已有成交記錄");
        }
        if (product.getSeller().getId().equals(buyerId)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "不能購買自己的商品");
        }
        if (!transactions.findByProductIdAndBuyerIdAndStatusInOrderByCreatedAtDesc(
                product.getId(), buyerId, List.of("pending")).isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "您已對此商品發送購買請求");
        }
        User buyer = users.findById(buyerId)
                .orElseThrow(() -> new AppException(HttpStatus.UNAUTHORIZED, "需要登入"));
        Transaction transaction = new Transaction();
        transaction.setProduct(product);
        transaction.setBuyer(buyer);
        transaction.setSeller(product.getSeller());
        transactions.saveAndFlush(transaction);
        notifications.create(product.getSeller(), "purchase_request", "購買請求",
                buyer.getName() + " 想購買您的商品「" + product.getTitle() + "」",
                Map.of("transactionId", transaction.getId(), "productId", product.getId()));
        return view(transaction, List.of());
    }

    @Transactional
    public TransactionDtos.TransactionView confirm(int sellerId, int id) {
        int productId = transactions.findProductIdById(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "找不到交易記錄"));
        Product product = products.findLockedById(productId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "找不到商品"));
        Transaction transaction = locked(id);
        if (!transaction.getSeller().getId().equals(sellerId)) {
            throw new AppException(HttpStatus.FORBIDDEN, "無權確認此交易");
        }
        if (!"pending".equals(transaction.getStatus())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "此交易已處理");
        }
        if (product.isDeleted() || !"active".equals(product.getStatus())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "商品已售出或下架");
        }
        if (transactions.existsByProductIdAndStatusIn(productId, List.of("confirmed", "completed"))) {
            throw new AppException(HttpStatus.BAD_REQUEST, "商品已有成交記錄");
        }

        transaction.setStatus("confirmed");
        product.setStatus("sold");
        products.saveAndFlush(product);
        transactions.saveAndFlush(transaction);

        Set<Integer> processedIds = new HashSet<>();
        processedIds.add(id);
        for (Transaction competing : transactions.findByProductIdAndStatus(productId, "pending")) {
            competing.setStatus("cancelled");
            processedIds.add(competing.getId());
            notifications.create(competing.getBuyer(), "purchase_cancelled", "購買請求已取消",
                    "商品「" + product.getTitle() + "」已售出，您的購買請求已取消",
                    Map.of("productId", productId));
        }
        notifications.markPurchaseRequestsProcessed(sellerId, processedIds);
        notifications.create(transaction.getBuyer(), "rate_prompt", "交易完成",
                "您購買「" + product.getTitle() + "」的交易已確認，請評價賣家",
                Map.of("transactionId", id, "carbonSaved", product.getCarbonSaved()));
        notifications.create(transaction.getSeller(), "rate_prompt", "交易完成",
                "您出售「" + product.getTitle() + "」的交易已確認，請評價買家",
                Map.of("transactionId", id, "carbonSaved", product.getCarbonSaved()));
        return view(transaction, List.of());
    }

    @Transactional
    public TransactionDtos.TransactionView cancel(int userId, int id) {
        Transaction transaction = locked(id);
        if (!participant(transaction, userId)) {
            throw new AppException(HttpStatus.FORBIDDEN, "無權取消此交易");
        }
        if (!"pending".equals(transaction.getStatus())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "此交易已處理，無法取消");
        }
        transaction.setStatus("cancelled");
        transactions.saveAndFlush(transaction);
        notifications.markPurchaseRequestsProcessed(transaction.getSeller().getId(), Set.of(id));
        if (transaction.getSeller().getId().equals(userId)) {
            notifications.create(transaction.getBuyer(), "purchase_cancelled", "購買請求已取消",
                    "賣家已取消您對「" + transaction.getProduct().getTitle() + "」的購買請求",
                    Map.of("productId", transaction.getProduct().getId()));
        }
        return view(transaction, List.of());
    }

    @Transactional(readOnly = true)
    public TransactionDtos.TransactionView get(int userId, int id) {
        Transaction transaction = transactions.findById(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "找不到交易記錄"));
        if (!participant(transaction, userId)) {
            throw new AppException(HttpStatus.FORBIDDEN, "無權查看此交易");
        }
        List<RatingDtos.RatingView> found = ratings.findByTransactionIdOrderByCreatedAtAsc(id)
                .stream().map(RatingDtos.RatingView::from).toList();
        return view(transaction, found);
    }

    @Transactional(readOnly = true)
    public TransactionDtos.StatusView productStatus(int userId, int productId) {
        List<Transaction> found = transactions.findByProductIdAndBuyerIdAndStatusInOrderByCreatedAtDesc(
                productId, userId, List.of("pending", "confirmed"));
        return found.isEmpty() ? new TransactionDtos.StatusView(false, null)
                : new TransactionDtos.StatusView(true, view(found.get(0), List.of()));
    }

    @Transactional(readOnly = true)
    public TransactionDtos.CarbonStats carbonStats() {
        return new TransactionDtos.CarbonStats(transactions.sumConfirmedProductCarbon());
    }

    private Transaction locked(int id) {
        return transactions.findLockedById(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "找不到交易記錄"));
    }

    private static boolean participant(Transaction transaction, int userId) {
        return transaction.getBuyer().getId().equals(userId)
                || transaction.getSeller().getId().equals(userId);
    }

    private TransactionDtos.TransactionView view(Transaction transaction, List<RatingDtos.RatingView> found) {
        return new TransactionDtos.TransactionView(transaction.getId(), transaction.getProduct().getId(),
                transaction.getBuyer().getId(), transaction.getSeller().getId(), transaction.getStatus(),
                transaction.getCreatedAt(), transaction.getUpdatedAt(), productService.view(transaction.getProduct()),
                TransactionDtos.UserView.from(transaction.getBuyer()),
                TransactionDtos.UserView.from(transaction.getSeller()), found);
    }
}
