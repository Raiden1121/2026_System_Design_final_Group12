package edu.ncu.systemdesign.transaction;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TransactionRepository extends JpaRepository<Transaction, Integer> {
    List<Transaction> findByProductIdAndStatus(Integer productId, String status);
}
