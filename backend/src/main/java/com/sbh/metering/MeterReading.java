package com.sbh.metering;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Bản ghi chốt chỉ số điện/nước hàng tháng hoặc bàn giao (bảng `meter_readings`).
 * Tách bạch rõ `AI_VERIFIED` (AI đọc đạt ngưỡng 0.95 & không bất thường) với `APPROVED` (chính thức dùng tính hóa đơn).
 */
@Entity
@Table(name = "meter_readings")
public class MeterReading {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "boarding_house_id", nullable = false)
    private UUID boardingHouseId;

    @Column(name = "room_id", nullable = false)
    private UUID roomId;

    @Column(name = "meter_installation_id", nullable = false)
    private UUID meterInstallationId;

    @Column(name = "reading_type", nullable = false, length = 24)
    private String readingType;

    @Column(name = "billing_period")
    private LocalDate billingPeriod;

    @Column(name = "handover_id")
    private UUID handoverId;

    @Column(name = "previous_approved_reading_id")
    private UUID previousApprovedReadingId;

    @Column(name = "previous_reading_snapshot", nullable = false, precision = 12, scale = 3)
    private BigDecimal previousReadingSnapshot;

    @Column(name = "ai_extracted_value", precision = 12, scale = 3)
    private BigDecimal aiExtractedValue;

    @Column(name = "effective_reading_value", precision = 12, scale = 3)
    private BigDecimal effectiveReadingValue;

    @Column(name = "ai_confidence", precision = 4, scale = 3)
    private BigDecimal aiConfidence;

    @Column(name = "original_photo_image_id", nullable = false)
    private UUID originalPhotoImageId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "anomaly_flags", nullable = false, columnDefinition = "jsonb")
    private String anomalyFlags;

    @Column(name = "manual_override_reason", columnDefinition = "text")
    private String manualOverrideReason;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "submitted_by", nullable = false)
    private UUID submittedBy;

    @Column(name = "submitted_at", nullable = false)
    private OffsetDateTime submittedAt;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private OffsetDateTime reviewedAt;

    protected MeterReading() {
    }

    public MeterReading(
            UUID id,
            UUID landlordId,
            UUID boardingHouseId,
            UUID roomId,
            UUID meterInstallationId,
            String readingType,
            LocalDate billingPeriod,
            UUID handoverId,
            UUID previousApprovedReadingId,
            BigDecimal previousReadingSnapshot,
            UUID originalPhotoImageId,
            UUID submittedBy) {
        this.id = id;
        this.landlordId = landlordId;
        this.boardingHouseId = boardingHouseId;
        this.roomId = roomId;
        this.meterInstallationId = meterInstallationId;
        this.readingType = readingType;
        this.billingPeriod = billingPeriod;
        this.handoverId = handoverId;
        this.previousApprovedReadingId = previousApprovedReadingId;
        this.previousReadingSnapshot = previousReadingSnapshot;
        this.originalPhotoImageId = originalPhotoImageId;
        this.anomalyFlags = "[]";
        this.status = "SUBMITTED";
        this.submittedBy = submittedBy;
        this.submittedAt = OffsetDateTime.now();
    }

    public UUID getId() { return id; }
    public UUID getLandlordId() { return landlordId; }
    public UUID getBoardingHouseId() { return boardingHouseId; }
    public UUID getRoomId() { return roomId; }
    public UUID getMeterInstallationId() { return meterInstallationId; }
    public LocalDate getBillingPeriod() { return billingPeriod; }
    public BigDecimal getPreviousReadingSnapshot() { return previousReadingSnapshot; }
    public BigDecimal getAiExtractedValue() { return aiExtractedValue; }
    public BigDecimal getEffectiveReadingValue() { return effectiveReadingValue; }
    public BigDecimal getAiConfidence() { return aiConfidence; }
    public String getAnomalyFlags() { return anomalyFlags; }
    public String getStatus() { return status; }

    public void applyAiResult(BigDecimal extracted, BigDecimal confidence, String anomalyFlagsJson, boolean needsReview) {
        this.aiExtractedValue = extracted;
        this.effectiveReadingValue = extracted;
        this.aiConfidence = confidence;
        this.anomalyFlags = anomalyFlagsJson;
        this.status = needsReview ? "PENDING_REVIEW" : "AI_VERIFIED";
    }

    public void approve(BigDecimal finalValue, String overrideReason, UUID reviewerId) {
        this.effectiveReadingValue = finalValue;
        this.manualOverrideReason = overrideReason;
        this.status = "APPROVED";
        this.reviewedBy = reviewerId;
        this.reviewedAt = OffsetDateTime.now();
    }
}
