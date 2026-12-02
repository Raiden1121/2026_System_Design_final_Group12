package edu.ncu.systemdesign.transaction;

import edu.ncu.systemdesign.common.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {
    private final TransactionService transactions;
    private final CurrentUser currentUser;

    public TransactionController(TransactionService transactions, CurrentUser currentUser) {
        this.transactions = transactions;
        this.currentUser = currentUser;
    }

    @GetMapping("/carbon-stats")
    TransactionDtos.CarbonStats carbonStats() { return transactions.carbonStats(); }

    @GetMapping("/product/{productId}/status")
    TransactionDtos.StatusView productStatus(@PathVariable int productId) {
        return transactions.productStatus(currentUser.id(), productId);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TransactionDtos.TransactionView> create(@RequestBody TransactionDtos.Request request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(transactions.create(currentUser.id(), request));
    }

    @PatchMapping("/{transactionId}/confirm")
    TransactionDtos.TransactionView confirm(@PathVariable int transactionId) {
        return transactions.confirm(currentUser.id(), transactionId);
    }

    @PatchMapping("/{transactionId}/cancel")
    TransactionDtos.TransactionView cancel(@PathVariable int transactionId) {
        return transactions.cancel(currentUser.id(), transactionId);
    }

    @GetMapping("/{transactionId}")
    TransactionDtos.TransactionView get(@PathVariable int transactionId) {
        return transactions.get(currentUser.id(), transactionId);
    }
}
