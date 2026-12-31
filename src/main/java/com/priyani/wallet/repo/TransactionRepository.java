package com.priyani.wallet.repo;

import com.priyani.wallet.model.WalletTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

public interface TransactionRepository extends JpaRepository<WalletTransaction, Long> {

    // Keys are scoped to the sender, so one user's key can never match another user's transfer.
    Optional<WalletTransaction> findByFromUserIdAndIdempotencyKey(Long fromUserId, String idempotencyKey);

    /** Total sent in transfers since the given moment (null when there are none). */
    @Query("select sum(t.amount) from WalletTransaction t "
         + "where t.fromUserId = :userId and t.type = com.priyani.wallet.model.TransactionType.TRANSFER "
         + "and t.createdAt >= :since")
    BigDecimal sumTransfersSince(@Param("userId") Long userId, @Param("since") Instant since);

    @Query(value = "select t from WalletTransaction t "
                 + "where t.fromUserId = :userId or t.toUserId = :userId "
                 + "order by t.createdAt desc, t.id desc",
           countQuery = "select count(t) from WalletTransaction t "
                      + "where t.fromUserId = :userId or t.toUserId = :userId")
    Page<WalletTransaction> findHistory(@Param("userId") Long userId, Pageable pageable);
}
