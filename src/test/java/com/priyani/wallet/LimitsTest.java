package com.priyani.wallet;

import com.priyani.wallet.service.ApiException;
import com.priyani.wallet.service.WalletService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Money limits, with small limits configured for the test: deposit 1000, per transfer 100, per 24h 150. */
@SpringBootTest(properties = {
        "app.limits.max-deposit=1000.00",
        "app.limits.max-transfer=100.00",
        "app.limits.daily-transfer-limit=150.00"
})
class LimitsTest {

    @Autowired WalletService service;

    private Long newUser() {
        return service.register("User", UUID.randomUUID() + "@test.com", "password123").getId();
    }

    private static BigDecimal bd(String v) { return new BigDecimal(v); }

    private void transfer(Long from, Long to, String amount) {
        service.transfer(from, to, bd(amount), UUID.randomUUID().toString());
    }

    private void assertRejected(String messagePart, Runnable action) {
        ApiException e = assertThrows(ApiException.class, action::run);
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, e.getStatus());
        assertTrue(e.getMessage().contains(messagePart), e.getMessage());
    }

    @Test
    void depositAboveTheMaximumIsRejected() {
        Long a = newUser();
        assertRejected("maximum", () -> service.deposit(a, bd("1000.01")));
        service.deposit(a, bd("1000.00")); // exactly the maximum is fine
        assertEquals(0, bd("1000.00").compareTo(service.getWallet(a).getBalance()));
    }

    @Test
    void transferAboveThePerTransferLimitIsRejectedAndNothingMoves() {
        Long a = newUser(), b = newUser();
        service.deposit(a, bd("1000.00"));
        assertRejected("per-transfer limit", () -> transfer(a, b, "100.01"));
        transfer(a, b, "100.00"); // exactly the limit is fine
        assertEquals(0, bd("900.00").compareTo(service.getWallet(a).getBalance()));
        assertEquals(0, bd("100.00").compareTo(service.getWallet(b).getBalance()));
    }

    @Test
    void dailyLimitCountsTransfersFromTheLast24Hours() {
        Long a = newUser(), b = newUser();
        service.deposit(a, bd("1000.00"));
        transfer(a, b, "100.00");
        transfer(a, b, "50.00"); // 150 sent: exactly the daily limit
        assertRejected("Daily transfer limit", () -> transfer(a, b, "0.01"));
        assertEquals(0, bd("850.00").compareTo(service.getWallet(a).getBalance()));
    }

    @Test
    void rejectedTransfersDoNotUseUpTheDailyLimit() {
        Long a = newUser(), b = newUser();
        service.deposit(a, bd("1000.00"));
        assertRejected("per-transfer limit", () -> transfer(a, b, "500.00"));
        transfer(a, b, "100.00");
        transfer(a, b, "50.00");
        assertEquals(0, bd("850.00").compareTo(service.getWallet(a).getBalance()));
    }

    @Test
    void anotherUsersTransfersDoNotCountTowardsMyLimit() {
        Long a = newUser(), b = newUser(), c = newUser();
        service.deposit(a, bd("500.00"));
        service.deposit(c, bd("500.00"));
        transfer(a, b, "100.00");
        transfer(a, b, "50.00");
        transfer(c, b, "100.00"); // c has sent nothing today, so this is fine even though a is at the limit
        assertEquals(0, bd("250.00").compareTo(service.getWallet(b).getBalance()));
    }
}
