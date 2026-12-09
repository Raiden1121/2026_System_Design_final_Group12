package edu.ncu.systemdesign.rating;

import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.common.AppException;
import edu.ncu.systemdesign.transaction.Transaction;
import edu.ncu.systemdesign.transaction.TransactionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class RatingService {
    private final RatingRepository ratings;
    private final TransactionRepository transactions;

    public RatingService(RatingRepository ratings, TransactionRepository transactions) {
        this.ratings = ratings;
        this.transactions = transactions;
    }

    @Transactional
    public RatingDtos.RatingView submit(int raterId, RatingDtos.Request request) {
        if (request == null || request.transactionId() == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "請提供交易 ID");
        }
        if (request.score() == null || request.score() < 1 || request.score() > 5) {
            throw new AppException(HttpStatus.BAD_REQUEST, "評分必須在 1-5 之間");
        }
        Transaction transaction = transactions.findLockedById(request.transactionId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "找不到交易記錄"));
        if (!participant(transaction, raterId)) {
            throw new AppException(HttpStatus.FORBIDDEN, "無權評價此交易");
        }
        if (!"confirmed".equals(transaction.getStatus())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "交易尚未確認，無法評價");
        }
        if (ratings.findByTransactionIdAndRaterId(transaction.getId(), raterId).isPresent()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "您已評價過此交易");
        }
        Member rater = transaction.getBuyer().getId().equals(raterId)
                ? transaction.getBuyer() : transaction.getSeller();
        Member rated = rater == transaction.getBuyer() ? transaction.getSeller() : transaction.getBuyer();
        Rating rating = new Rating();
        rating.setTransaction(transaction);
        rating.setRater(rater);
        rating.setRatedUser(rated);
        rating.setScore(request.score());
        rating.setComment(request.comment() == null || request.comment().isBlank()
                ? null : request.comment().trim());
        ratings.saveAndFlush(rating);
        if (ratings.countByTransactionId(transaction.getId()) == 2) {
            transaction.setStatus("completed");
            transactions.saveAndFlush(transaction);
        }
        return RatingDtos.RatingView.from(rating);
    }

    @Transactional(readOnly = true)
    public RatingDtos.UserRatingView userRating(int userId) {
        List<RatingDtos.PublicRatingView> found = ratings.findByRatedUserIdOrderByCreatedAtDesc(userId)
                .stream().map(RatingDtos.PublicRatingView::from).toList();
        double average = found.isEmpty() ? 0 : Math.round(found.stream()
                .mapToInt(RatingDtos.PublicRatingView::score).average().orElse(0) * 10) / 10.0;
        return new RatingDtos.UserRatingView(average, found.size(), found);
    }

    @Transactional(readOnly = true)
    public RatingDtos.StatusView status(int userId, int transactionId) {
        Transaction transaction = transactions.findById(transactionId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "找不到交易記錄"));
        if (!participant(transaction, userId)) {
            throw new AppException(HttpStatus.FORBIDDEN, "無權查看此交易的評價");
        }
        RatingDtos.RatingView rating = ratings.findByTransactionIdAndRaterId(transactionId, userId)
                .map(RatingDtos.RatingView::from).orElse(null);
        return new RatingDtos.StatusView(rating != null, rating);
    }

    private static boolean participant(Transaction transaction, int userId) {
        return transaction.getBuyer().getId().equals(userId)
                || transaction.getSeller().getId().equals(userId);
    }
}
