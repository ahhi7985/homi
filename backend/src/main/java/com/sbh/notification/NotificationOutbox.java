package com.sbh.notification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Hàng đợi Transactional Outbox gửi cảnh báo ra kênh ngoài (SMS/Email/Push)
 * đặc biệt bắt buộc cho sự cố khẩn cấp EMERGENCY như chập điện, cháy nổ (MR-03).
 */
@Entity
@Table(name = "notification_outbox")
public class NotificationOutbox {

    @Id
    private UUID id;

    @Column(name = "recipient_user_id", nullable = false)
    private UUID recipientUserId;

    @Column(name = "channel", nullable = false, length = 20)
    private String channel;

    @Column(name = "priority", nullable = false, length = 16)
    private String priority;

    @Column(name = "subject", nullable = false, length = 200)
    private String subject;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload_json", nullable = false, columnDefinition = "jsonb")
    private String payloadJson;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "worker_claim_id", length = 64)
    private String workerClaimId;

    @Column(name = "locked_at")
    private OffsetDateTime lockedAt;

    @Column(name = "lease_expires_at")
    private OffsetDateTime leaseExpiresAt;

    @Column(name = "attempt_count", nullable = false)
    private short attemptCount;

    @Column(name = "max_attempts", nullable = false)
    private short maxAttempts;

    @Column(name = "next_attempt_at", nullable = false)
    private OffsetDateTime nextAttemptAt;

    @Column(name = "last_error", columnDefinition = "text")
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected NotificationOutbox() {
    }

    public NotificationOutbox(
            UUID id,
            UUID recipientUserId,
            String channel,
            String priority,
            String subject,
            String payloadJson) {
        OffsetDateTime now = OffsetDateTime.now();
        this.id = id;
        this.recipientUserId = recipientUserId;
        this.channel = channel;
        this.priority = priority;
        this.subject = subject;
        this.payloadJson = payloadJson;
        this.status = "PENDING";
        this.attemptCount = 0;
        this.maxAttempts = 5;
        this.nextAttemptAt = now;
        this.createdAt = now;
    }

    public UUID getId() { return id; }
    public UUID getRecipientUserId() { return recipientUserId; }
    public String getChannel() { return channel; }
    public String getPriority() { return priority; }
    public String getSubject() { return subject; }
    public String getPayloadJson() { return payloadJson; }
    public String getStatus() { return status; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
