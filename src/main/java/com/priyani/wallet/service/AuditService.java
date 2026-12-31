package com.priyani.wallet.service;

import com.priyani.wallet.model.AuditEvent;
import com.priyani.wallet.repo.AuditEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Writes security events to the audit table and the application log. Never pass passwords or tokens in `detail`. */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final AuditEventRepository events;

    public AuditService(AuditEventRepository events) {
        this.events = events;
    }

    // REQUIRES_NEW: the audit row is committed even if the surrounding request fails or rolls back.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(Long userId, String action, String detail, String ip) {
        String clean = detail == null ? null : detail.replaceAll("[\\r\\n]+", " "); // no log injection via newlines
        if (clean != null && clean.length() > 500) {
            clean = clean.substring(0, 500);
        }
        events.save(new AuditEvent(userId, action, clean, ip));
        log.info("audit action={} userId={} ip={} detail={}", action, userId, ip, clean);
    }
}
