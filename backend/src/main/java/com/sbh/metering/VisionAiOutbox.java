package com.sbh.metering;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Hàng đợi Transactional Outbox cho Vision AI (bảng `vision_ai_outbox`).
 * Giúp gọi AI đọc ảnh ngoài database transaction để không giữ kết nối HikariCP.
 */
@Entity
@Table(name = "vision_ai_outbox")
public class VisionAiOutbox {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "meter_reading_id", nullable = false, unique = true)
    private UUID meterReadingId;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 100)
    private String idempotencyKey;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "attempt_count", nullable = false)
    private short attemptCount;

    @Column(name = "max_attempts", nullable = false)
    private short maxAttempts;

    @Column(name = "next_attempt_at", nullable = false)
    private OffsetDateTime nextAttemptAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected VisionAiOutbox() {
    }

    public VisionAiOutbox(UUID id, UUID landlordId, UUID meterReadingId) {
        OffsetDateTime now = OffsetDateTime.now();
        this.id = id;
        this.landlordId = landlordId;
        this.meterReadingId = meterReadingId;
        this.idempotencyKey = "VISION-AI-" + meterReadingId;
        this.status = "PENDING";
        this.attemptCount = 0;
        this.maxAttempts = 3;
        this.nextAttemptAt = now;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getMeterReadingId() { return meterReadingId; }
    public String getStatus() { return status; }
    public void markCompleted() {
        this.status = "COMPLETED";
        this.attemptCount++;
        this.updatedAt = OffsetDateTime.now();
    }
}
