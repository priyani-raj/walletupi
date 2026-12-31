package com.priyani.wallet.web;

import com.priyani.wallet.security.LoginRateLimiter;
import com.priyani.wallet.service.ApiException;
import com.priyani.wallet.service.AuditService;
import com.priyani.wallet.service.AuthService;
import com.priyani.wallet.service.RateLimitException;
import com.priyani.wallet.web.Dtos.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;
    private final LoginRateLimiter limiter;
    private final AuditService audit;

    public AuthController(AuthService auth, LoginRateLimiter limiter, AuditService audit) {
        this.auth = auth;
        this.limiter = limiter;
        this.audit = audit;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest http) {
        String ip = http.getRemoteAddr();

        long wait = limiter.retryAfterSeconds(ip, req.email());
        if (wait > 0) {
            audit.record(null, "LOGIN_BLOCKED", "email=" + req.email(), ip);
            throw new RateLimitException(wait);
        }

        AuthService.Session session;
        try {
            session = auth.login(req.email(), req.password());
        } catch (ApiException e) {
            if (e.getStatus() == HttpStatus.UNAUTHORIZED) {
                limiter.recordFailure(ip, req.email());
                audit.record(null, "LOGIN_FAILED", "email=" + req.email(), ip);
            }
            throw e;
        }

        limiter.recordSuccess(req.email());
        audit.record(session.user().getId(), "LOGIN_SUCCESS", null, ip);
        return new LoginResponse(session.token(), "Bearer", session.expiresInSeconds(),
                UserResponse.from(session.user()));
    }
}
