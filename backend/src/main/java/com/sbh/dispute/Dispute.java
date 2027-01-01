package com.sbh.dispute;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Bản ghi Khiếu nại hóa đơn / chỉ số đồng hồ (bảng `disputes`).
 * Hỗ trợ 2 tầng theo DEC-05: STANDARD (<= 7 ngày từ khi phát hành) và EXCEPTIONAL_LATE (> 7 ngày có giải trình).
 */
@Entity
@Table(name = "disputes")
public class Dispute {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "tenant_account_id", nullable = false)
    private UUID tenantAccountId;

    @Column(name = "target_invoice_id")
    private UUID targetInvoiceId;

    @Column(name = "target_meter_reading_id")
    private UUID targetMeterReadingId;

    @Column(name = "dispute_tier", nullable = false, length = 24)
    private String disputeTier;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "disputed_component", nullable = false, length = 32)
    private String disputedComponent;

    @Column(name = "tenant_reason", nullable = false, columnDefinition = "text")
    private String tenantReason;

    @Column(name = "late_justification", columnDefinition = "text")
    private String lateJustification;

    @Column(name = "landlord_decision_reason", columnDefinition = "text")
    private String landlordDecisionReason;

    @Column(name = "submitted_by", nullable = false)
    private UUID submittedBy;

    @Column(name = "submitted_at", nullable = false)
    private OffsetDateTime submittedAt;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "resolved_at")
    private OffsetDateTime resolvedAt;

    protected Dispute() {
    }

    public Dispute(
            UUID id,
            UUID landlordId,
            UUID tenantAccountId,
            UUID targetInvoiceId,
            UUID targetMeterReadingId,
            String disputeTier,
            String disputedComponent,
            String tenantReason,
            String lateJustification,
            UUID submittedBy) {
        this.id = id;
        this.landlordId = landlordId;
        this.tenantAccountId = tenantAccountId;
        this.targetInvoiceId = targetInvoiceId;
        this.targetMeterReadingId = targetMeterReadingId;
        this.disputeTier = disputeTier;
        this.status = "EXCEPTIONAL_LATE".equals(disputeTier) ? "LATE_REQUESTED" : "OPEN";
        this.disputedComponent = disputedComponent;
        this.tenantReason = tenantReason;
        this.lateJustification = lateJustification;
        this.submittedBy = submittedBy;
        this.submittedAt = OffsetDateTime.now();
    }

    public UUID getId() { return id; }
    public String getDisputeTier() { return disputeTier; }
    public String getStatus() { return status; }
    public void resolve(String decisionStatus, String decisionReason, UUID reviewerId) {
        this.status = decisionStatus;
        this.landlordDecisionReason = decisionReason;
        this.reviewedBy = reviewerId;
        this.resolvedAt = OffsetDateTime.now();
    }
}
