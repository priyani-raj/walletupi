package com.priyani.wallet.service;

import com.priyani.wallet.model.*;
import com.priyani.wallet.repo.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Service
public class WalletService {

    private final UserRepository users;
    private final WalletRepository wallets;
    private final TransactionRepository transactions;
    private final PasswordEncoder passwordEncoder;
    private final BigDecimal maxDeposit;
    private final BigDecimal maxTransfer;
    private final BigDecimal dailyTransferLimit;

    public WalletService(UserRepository users, WalletRepository wallets,
                         TransactionRepository transactions, PasswordEncoder passwordEncoder,
                         @Value("${app.limits.max-deposit}") BigDecimal maxDeposit,
                         @Value("${app.limits.max-transfer}") BigDecimal maxTransfer,
                         @Value("${app.limits.daily-transfer-limit}") BigDecimal dailyTransferLimit) {
        this.users = users;
        this.wallets = wallets;
        this.transactions = transactions;
        this.passwordEncoder = passwordEncoder;
        this.maxDeposit = maxDeposit;
        this.maxTransfer = maxTransfer;
        this.dailyTransferLimit = dailyTransferLimit;
    }

    @Transactional
    public User register(String name, String email, String rawPassword) {
        if (users.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "Email already registered");
        }
        User user = users.save(new User(name, email, passwordEncoder.encode(rawPassword)));
        wallets.save(new Wallet(user.getId()));
        return user;
    }

    @Transactional(readOnly = true)
    public Wallet getWallet(Long userId) {
        return wallets.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found: " + userId));
    }

    @Transactional
    public WalletTransaction deposit(Long userId, BigDecimal amount) {
        if (amount.compareTo(maxDeposit) > 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Deposit exceeds the maximum of " + maxDeposit.toPlainString());
        }
        Wallet wallet = lockWallet(userId);
        wallet.setBalance(wallet.getBalance().add(amount));
        return transactions.saveAndFlush(
                new WalletTransaction(null, userId, amount, TransactionType.DEPOSIT, null));
    }

    /**
     * Atomically moves money between two wallets.
     * - @Transactional: debit + credit + record all succeed or all roll back.
     * - Idempotency key: a retried request returns the original result, no double charge.
     * - Row locks taken in ascending user-id order, so two opposite transfers can't deadlock.
     */
    @Transactional
    public WalletTransaction transfer(Long fromUserId, Long toUserId,
                                      BigDecimal amount, String idempotencyKey) {
        if (fromUserId.equals(toUserId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Cannot transfer to the same user");
        }

        Optional<WalletTransaction> previous =
                transactions.findByFromUserIdAndIdempotencyKey(fromUserId, idempotencyKey);
        if (previous.isPresent()) {
            WalletTransaction original = previous.get();
            // A key may only be replayed with the same request; otherwise the client has a bug.
            boolean sameRequest = fromUserId.equals(original.getFromUserId())
                    && toUserId.equals(original.getToUserId())
                    && amount.compareTo(original.getAmount()) == 0;
            if (!sameRequest) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Idempotency-Key was already used with a different request");
            }
            return original;
        }

        if (amount.compareTo(maxTransfer) > 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Amount exceeds the per-transfer limit of " + maxTransfer.toPlainString());
        }

        Long firstId = Math.min(fromUserId, toUserId);
        Long secondId = Math.max(fromUserId, toUserId);
        Wallet first = lockWallet(firstId);
        Wallet second = lockWallet(secondId);
        Wallet from = fromUserId.equals(firstId) ? first : second;
        Wallet to = fromUserId.equals(firstId) ? second : first;

        if (from.getBalance().compareTo(amount) < 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "Insufficient balance");
        }

        // Rolling 24-hour cap. Checked after the sender's wallet row is locked, so two concurrent
        // transfers cannot both pass the check and together exceed the limit.
        BigDecimal sentRecently = transactions.sumTransfersSince(fromUserId, Instant.now().minus(Duration.ofHours(24)));
        if (sentRecently == null) {
            sentRecently = BigDecimal.ZERO;
        }
        if (sentRecently.add(amount).compareTo(dailyTransferLimit) > 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Daily transfer limit of " + dailyTransferLimit.toPlainString() + " exceeded");
        }

        from.setBalance(from.getBalance().subtract(amount));
        to.setBalance(to.getBalance().add(amount));

        // saveAndFlush so a duplicate idempotency key fails here and rolls everything back.
        return transactions.saveAndFlush(
                new WalletTransaction(fromUserId, toUserId, amount,
                        TransactionType.TRANSFER, idempotencyKey));
    }

    @Transactional(readOnly = true)
    public Page<WalletTransaction> history(Long userId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "page must be >= 0 and size must be between 1 and 100");
        }
        getWallet(userId); // 404 if the user doesn't exist
        return transactions.findHistory(userId, PageRequest.of(page, size));
    }

    private Wallet lockWallet(Long userId) {
        return wallets.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found: " + userId));
    }
}
