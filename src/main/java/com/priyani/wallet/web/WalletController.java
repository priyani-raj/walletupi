package com.priyani.wallet.web;

import com.priyani.wallet.model.WalletTransaction;
import com.priyani.wallet.service.ApiException;
import com.priyani.wallet.service.AuditService;
import com.priyani.wallet.service.WalletService;
import com.priyani.wallet.web.Dtos.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class WalletController {

    private final WalletService service;
    private final AuditService audit;

    public WalletController(WalletService service, AuditService audit) {
        this.service = service;
        this.audit = audit;
    }

    /** Users may only act on their own wallet: the id in the URL/body must match the token's subject. */
    private static void requireSelf(Jwt jwt, Long userId) {
        if (!String.valueOf(userId).equals(jwt.getSubject())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You can only access your own wallet");
        }
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse register(@Valid @RequestBody RegisterRequest req, HttpServletRequest http) {
        var user = service.register(req.name(), req.email(), req.password());
        audit.record(user.getId(), "REGISTER", null, http.getRemoteAddr());
        return UserResponse.from(user);
    }

    @GetMapping("/users/{id}/wallet")
    public WalletResponse wallet(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        requireSelf(jwt, id);
        return WalletResponse.from(service.getWallet(id));
    }

    @PostMapping("/users/{id}/deposit")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionResponse deposit(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                       @Valid @RequestBody AmountRequest req, HttpServletRequest http) {
        requireSelf(jwt, id);
        WalletTransaction tx = service.deposit(id, req.amount());
        audit.record(id, "DEPOSIT", "amount=" + req.amount().toPlainString() + " txId=" + tx.getId(),
                http.getRemoteAddr());
        return TransactionResponse.from(tx);
    }

    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionResponse transfer(@AuthenticationPrincipal Jwt jwt,
                                        @RequestHeader("Idempotency-Key") String idempotencyKey,
                                        @Valid @RequestBody TransferRequest req,
                                        HttpServletRequest http) {
        requireSelf(jwt, req.fromUserId()); // you can only send money out of your own wallet
        String ip = http.getRemoteAddr();
        try {
            WalletTransaction tx = service.transfer(req.fromUserId(), req.toUserId(), req.amount(), idempotencyKey);
            audit.record(req.fromUserId(), "TRANSFER",
                    "to=" + req.toUserId() + " amount=" + req.amount().toPlainString() + " txId=" + tx.getId(), ip);
            return TransactionResponse.from(tx);
        } catch (ApiException e) {
            if (e.getStatus() == HttpStatus.UNPROCESSABLE_ENTITY) { // insufficient balance, limits, key reuse
                audit.record(req.fromUserId(), "TRANSFER_REJECTED", e.getMessage(), ip);
            }
            throw e;
        }
    }

    @GetMapping("/users/{id}/transactions")
    public PageResponse<TransactionResponse> history(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        requireSelf(jwt, id);
        return PageResponse.from(service.history(id, page, size), TransactionResponse::from);
    }
}
