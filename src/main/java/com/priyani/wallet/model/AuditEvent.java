package com.priyani.wallet.model;

import jakarta.persistence.*;
import java.time.Instant;

/** An append-only record of a security-relevant action (login, deposit, transfer...). */
@Entity
@Table(name = "audit_events")
public class AuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "user_id")
    private Long userId; // null when the actor is unknown (e.g. a failed login for an unknown email)

    @Column(nullable = false, length = 40)
    private String action;

    @Column(length = 500)
    private String detail;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    protected AuditEvent() {}

    public AuditEvent(Long userId, String action, String detail, String ipAddress) {
        this.userId = userId;
        this.action = action;
        this.detail = detail;
        this.ipAddress = ipAddress;
    }

    public Long getId() { return id; }
    public Instant getCreatedAt() { return createdAt; }
    public Long getUserId() { return userId; }
    public String getAction() { return action; }
    public String getDetail() { return detail; }
    public String getIpAddress() { return ipAddress; }
}
