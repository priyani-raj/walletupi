package com.priyani.wallet;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.priyani.wallet.model.AuditEvent;
import com.priyani.wallet.repo.AuditEventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** HTTP-level tests: authentication, ownership, status codes, validation and JSON shape. */
@SpringBootTest
@AutoConfigureMockMvc
class WalletApiTest {

    private static final String PASSWORD = "password123";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AuditEventRepository audit;

    /** Bearer tokens of the users created in this test class, by user id. */
    private final Map<Long, String> tokens = new HashMap<>();

    // ---- helpers ---------------------------------------------------------------------------------

    private ResultActions postJson(String path, String body) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions postAs(long userId, String path, String body) throws Exception {
        return mvc.perform(post(path)
                .header("Authorization", "Bearer " + tokens.get(userId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions getAs(long userId, String path) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer " + tokens.get(userId)));
    }

    private ResultActions transfer(long as, String key, long from, long to, String amount) throws Exception {
        return mvc.perform(post("/api/transfers")
                .header("Authorization", "Bearer " + tokens.get(as))
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fromUserId\":" + from + ",\"toUserId\":" + to + ",\"amount\":" + amount + "}"));
    }

    private ResultActions login(String email, String password) throws Exception {
        return postJson("/api/auth/login", "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
    }

    /** Registers a fresh user, logs in, remembers the token, returns the user id. */
    private long newUser() throws Exception {
        String email = UUID.randomUUID() + "@test.com";
        String created = postJson("/api/users",
                "{\"name\":\"Test\",\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).get("id").asLong();

        String loggedIn = login(email, PASSWORD)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        tokens.put(id, json.readTree(loggedIn).get("token").asText());
        return id;
    }

    // ---- registration and login ------------------------------------------------------------------

    @Test
    void registerRejectsInvalidEmail() throws Exception {
        postJson("/api/users", "{\"name\":\"A\",\"email\":\"not-an-email\",\"password\":\"password123\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void registerRejectsShortPassword() throws Exception {
        postJson("/api/users", "{\"name\":\"A\",\"email\":\"" + UUID.randomUUID() + "@test.com\",\"password\":\"short\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("password")));
    }

    @Test
    void registerRejectsDuplicateEmail() throws Exception {
        String body = "{\"name\":\"A\",\"email\":\"" + UUID.randomUUID() + "@test.com\",\"password\":\"password123\"}";
        postJson("/api/users", body).andExpect(status().isCreated());
        postJson("/api/users", body).andExpect(status().isConflict());
    }

    @Test
    void registerResponseNeverContainsPassword() throws Exception {
        postJson("/api/users", "{\"name\":\"A\",\"email\":\"" + UUID.randomUUID() + "@test.com\",\"password\":\"password123\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void loginReturnsBearerTokenAndUser() throws Exception {
        String email = UUID.randomUUID() + "@test.com";
        postJson("/api/users", "{\"name\":\"Pri\",\"email\":\"" + email + "\",\"password\":\"password123\"}")
                .andExpect(status().isCreated());

        login(email, PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.user.name").value("Pri"))
                .andExpect(jsonPath("$.user.email").value(email));
    }

    @Test
    void loginWithWrongPasswordOrUnknownEmailReturns401() throws Exception {
        String email = UUID.randomUUID() + "@test.com";
        postJson("/api/users", "{\"name\":\"A\",\"email\":\"" + email + "\",\"password\":\"password123\"}");

        login(email, "wrong-password")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid email or password"));
        login(UUID.randomUUID() + "@test.com", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid email or password"));
    }

    // ---- authentication and ownership ------------------------------------------------------------

    @Test
    void protectedEndpointsRequireAToken() throws Exception {
        long id = newUser();
        mvc.perform(get("/api/users/" + id + "/wallet")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users/" + id + "/transactions")).andExpect(status().isUnauthorized());
        postJson("/api/users/" + id + "/deposit", "{\"amount\":10.00}").andExpect(status().isUnauthorized());
        postJson("/api/transfers", "{\"fromUserId\":1,\"toUserId\":2,\"amount\":1.00}")
                .andExpect(status().isUnauthorized());
    }

    @Test
    void garbageTokenIsRejected() throws Exception {
        long id = newUser();
        mvc.perform(get("/api/users/" + id + "/wallet").header("Authorization", "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void cannotUseAnotherUsersWallet() throws Exception {
        long a = newUser(), b = newUser();
        getAs(a, "/api/users/" + b + "/wallet").andExpect(status().isForbidden());
        getAs(a, "/api/users/" + b + "/transactions").andExpect(status().isForbidden());
        postAs(a, "/api/users/" + b + "/deposit", "{\"amount\":10.00}").andExpect(status().isForbidden());
    }

    @Test
    void cannotSendMoneyOutOfAnotherUsersWallet() throws Exception {
        long a = newUser(), b = newUser(), attacker = newUser();
        postAs(a, "/api/users/" + a + "/deposit", "{\"amount\":100.00}").andExpect(status().isCreated());

        transfer(attacker, UUID.randomUUID().toString(), a, b, "50.00").andExpect(status().isForbidden());

        getAs(a, "/api/users/" + a + "/wallet").andExpect(jsonPath("$.balance").value(100.0));
    }

    // ---- wallet behaviour ------------------------------------------------------------------------

    @Test
    void depositUpdatesBalance() throws Exception {
        long id = newUser();
        postAs(id, "/api/users/" + id + "/deposit", "{\"amount\":100.00}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("DEPOSIT"));
        getAs(id, "/api/users/" + id + "/wallet")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(100.0));
    }

    @Test
    void depositRejectsNonPositiveAmount() throws Exception {
        long id = newUser();
        postAs(id, "/api/users/" + id + "/deposit", "{\"amount\":0}").andExpect(status().isBadRequest());
        postAs(id, "/api/users/" + id + "/deposit", "{\"amount\":-5}").andExpect(status().isBadRequest());
    }

    @Test
    void transferRequiresIdempotencyKey() throws Exception {
        long a = newUser(), b = newUser();
        postAs(a, "/api/transfers", "{\"fromUserId\":" + a + ",\"toUserId\":" + b + ",\"amount\":1.00}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void transferWithInsufficientBalanceReturns422() throws Exception {
        long a = newUser(), b = newUser();
        transfer(a, UUID.randomUUID().toString(), a, b, "5.00").andExpect(status().isUnprocessableEntity());
    }

    @Test
    void transferToSelfIsRejected() throws Exception {
        long a = newUser();
        transfer(a, UUID.randomUUID().toString(), a, a, "1.00").andExpect(status().isBadRequest());
    }

    @Test
    void transferToUnknownUserReturns404() throws Exception {
        long a = newUser();
        postAs(a, "/api/users/" + a + "/deposit", "{\"amount\":10.00}");
        transfer(a, UUID.randomUUID().toString(), a, 999999L, "1.00").andExpect(status().isNotFound());
    }

    @Test
    void replayedTransferReturnsSameResultAndChargesOnce() throws Exception {
        long a = newUser(), b = newUser();
        postAs(a, "/api/users/" + a + "/deposit", "{\"amount\":100.00}");
        String key = UUID.randomUUID().toString();

        String first = transfer(a, key, a, b, "40.00").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String retry = transfer(a, key, a, b, "40.00").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        JsonNode firstJson = json.readTree(first), retryJson = json.readTree(retry);
        assertEquals(firstJson.get("id"), retryJson.get("id"));
        getAs(a, "/api/users/" + a + "/wallet").andExpect(jsonPath("$.balance").value(60.0));
        getAs(b, "/api/users/" + b + "/wallet").andExpect(jsonPath("$.balance").value(40.0));
    }

    @Test
    void reusingKeyWithDifferentAmountIsRejected() throws Exception {
        long a = newUser(), b = newUser();
        postAs(a, "/api/users/" + a + "/deposit", "{\"amount\":100.00}");
        String key = UUID.randomUUID().toString();

        transfer(a, key, a, b, "10.00").andExpect(status().isCreated());
        transfer(a, key, a, b, "99.00").andExpect(status().isUnprocessableEntity());

        getAs(a, "/api/users/" + a + "/wallet").andExpect(jsonPath("$.balance").value(90.0));
    }

    @Test
    void historyIsPaginatedNewestFirst() throws Exception {
        long id = newUser();
        for (int i = 1; i <= 3; i++) {
            postAs(id, "/api/users/" + id + "/deposit", "{\"amount\":" + i + ".00}");
        }

        getAs(id, "/api/users/" + id + "/transactions?page=0&size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].amount").value(3.0))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));

        getAs(id, "/api/users/" + id + "/transactions?page=1&size=2")
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].amount").value(1.0));
    }

    @Test
    void historyRejectsBadPaging() throws Exception {
        long id = newUser();
        getAs(id, "/api/users/" + id + "/transactions?size=0").andExpect(status().isBadRequest());
        getAs(id, "/api/users/" + id + "/transactions?size=101").andExpect(status().isBadRequest());
        getAs(id, "/api/users/" + id + "/transactions?page=-1").andExpect(status().isBadRequest());
    }

    @Test
    void eachLoginGetsAValidTokenForItsOwnUserOnly() throws Exception {
        long a = newUser(), b = newUser();
        assertNotEquals(tokens.get(a), tokens.get(b));
        getAs(a, "/api/users/" + a + "/wallet").andExpect(status().isOk());
        getAs(b, "/api/users/" + b + "/wallet").andExpect(status().isOk());
    }

    // ---- brute-force protection, audit log, headers, limits -------------------------------------

    @Test
    void repeatedWrongPasswordsLockLoginWith429AndRetryAfter() throws Exception {
        String email = UUID.randomUUID() + "@test.com";
        postJson("/api/users", "{\"name\":\"A\",\"email\":\"" + email + "\",\"password\":\"password123\"}")
                .andExpect(status().isCreated());

        for (int i = 0; i < 5; i++) {
            login(email, "wrong-password").andExpect(status().isUnauthorized());
        }
        login(email, "wrong-password")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Too many login attempts")));
        // Even the correct password is refused while locked.
        login(email, PASSWORD).andExpect(status().isTooManyRequests());

        assertTrue(audit.findAll().stream().anyMatch(e ->
                "LOGIN_BLOCKED".equals(e.getAction()) && e.getDetail().contains(email)));
        assertTrue(audit.findAll().stream().anyMatch(e ->
                "LOGIN_FAILED".equals(e.getAction()) && e.getDetail().contains(email)));
    }

    @Test
    void securityRelevantActionsAreAudited() throws Exception {
        long a = newUser(), b = newUser();
        postAs(a, "/api/users/" + a + "/deposit", "{\"amount\":10.00}").andExpect(status().isCreated());
        transfer(a, UUID.randomUUID().toString(), a, b, "50.00").andExpect(status().isUnprocessableEntity());

        List<String> actions = audit.findByUserIdOrderByIdDesc(a).stream().map(AuditEvent::getAction).toList();
        assertTrue(actions.containsAll(List.of("REGISTER", "LOGIN_SUCCESS", "DEPOSIT", "TRANSFER_REJECTED")),
                actions.toString());
    }

    @Test
    void sameIdempotencyKeyFromDifferentUsersIsIndependent() throws Exception {
        long a = newUser(), b = newUser(), c = newUser();
        postAs(a, "/api/users/" + a + "/deposit", "{\"amount\":100.00}");
        postAs(c, "/api/users/" + c + "/deposit", "{\"amount\":100.00}");
        String key = UUID.randomUUID().toString();

        transfer(a, key, a, b, "10.00").andExpect(status().isCreated());
        transfer(c, key, c, b, "10.00").andExpect(status().isCreated());

        getAs(b, "/api/users/" + b + "/wallet").andExpect(jsonPath("$.balance").value(20.0));
    }

    @Test
    void transferAboveTheLimitReturns422() throws Exception {
        long a = newUser(), b = newUser();
        postAs(a, "/api/users/" + a + "/deposit", "{\"amount\":100000.00}").andExpect(status().isCreated());
        transfer(a, UUID.randomUUID().toString(), a, b, "10000.01")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("per-transfer limit")));
    }

    @Test
    void responsesCarrySecurityHeaders() throws Exception {
        mvc.perform(get("/api/users/1/wallet"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().exists("Permissions-Policy"))
                .andExpect(header().string("Content-Security-Policy",
                        org.hamcrest.Matchers.containsString("frame-ancestors 'none'")));
    }
}
