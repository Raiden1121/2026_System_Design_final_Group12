package edu.ncu.systemdesign.rating;

import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.common.persistence.CreatedEntity;
import edu.ncu.systemdesign.transaction.Transaction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "ratings", uniqueConstraints = @UniqueConstraint(columnNames = {"transaction_id", "rater_id"}))
public class Rating extends CreatedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transaction_id", nullable = false)
    private Transaction transaction;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "rater_id", nullable = false)
    private Member rater;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "rated_user_id", nullable = false)
    private Member ratedUser;
    @Column(nullable = false)
    private int score;
    @Column(columnDefinition = "text")
    private String comment;

    public Transaction getTransaction() { return transaction; }
    public void setTransaction(Transaction transaction) { this.transaction = transaction; }
    public Member getRater() { return rater; }
    public void setRater(Member rater) { this.rater = rater; }
    public Member getRatedUser() { return ratedUser; }
    public void setRatedUser(Member ratedUser) { this.ratedUser = ratedUser; }
    public int getScore() { return score; }
    public void setScore(int score) { this.score = score; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
}
