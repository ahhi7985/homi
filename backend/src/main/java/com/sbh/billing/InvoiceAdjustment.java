package com.sbh.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Chứng từ điều chỉnh hóa đơn (bảng `invoice_adjustments`):
 * - CREDIT_NOTE: giảm nghĩa vụ hóa đơn gốc & hoàn phần dư thành ví tiền thừa của người thuê.
 * - DEBIT_NOTE: tạo khoản phải thu bổ sung độc lập mà không làm bẩn hóa đơn cũ đã PAID.
 */
@Entity
@Table(name = "invoice_adjustments")
public class InvoiceAdjustment {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "tenant_account_id", nullable = false)
    private UUID tenantAccountId;

    @Column(name = "is_demo", nullable = false)
    private boolean demo;

    @Column(name = "original_invoice_id", nullable = false)
    private UUID originalInvoiceId;

    @Column(name = "adjustment_code", nullable = false, length = 32)
    private String adjustmentCode;

    @Column(name = "adjustment_type", nullable = false, length = 20)
    private String adjustmentType;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "difference_amount", nullable = false, precision = 15, scale = 0)
    private BigDecimal differenceAmount;

    @Column(name = "debit_cash_allocated", nullable = false, precision = 15, scale = 0)
    private BigDecimal debitCashAllocated;

    @Column(name = "debit_credit_applied", nullable = false, precision = 15, scale = 0)
    private BigDecimal debitCreditApplied;

    @Column(name = "debit_payment_status", nullable = false, length = 20)
    private String debitPaymentStatus;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 100)
    private String idempotencyKey;

    @Column(name = "reason", nullable = false, columnDefinition = "text")
    private String reason;

    @Column(name = "posted_by")
    private UUID postedBy;

    @Column(name = "posted_at")
    private OffsetDateTime postedAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected InvoiceAdjustment() {
    }

    public InvoiceAdjustment(
            UUID id,
            UUID landlordId,
            UUID tenantAccountId,
            boolean demo,
            UUID originalInvoiceId,
            String adjustmentCode,
            String adjustmentType,
            BigDecimal differenceAmount,
            String idempotencyKey,
            String reason,
            UUID postedBy) {
        OffsetDateTime now = OffsetDateTime.now();
        this.id = id;
        this.landlordId = landlordId;
        this.tenantAccountId = tenantAccountId;
        this.demo = demo;
        this.originalInvoiceId = originalInvoiceId;
        this.adjustmentCode = adjustmentCode;
        this.adjustmentType = adjustmentType;
        this.status = "POSTED";
        this.differenceAmount = differenceAmount;
        this.debitCashAllocated = BigDecimal.ZERO;
        this.debitCreditApplied = BigDecimal.ZERO;
        this.debitPaymentStatus = "DEBIT_NOTE".equals(adjustmentType) ? "UNPAID" : "NOT_APPLICABLE";
        this.idempotencyKey = idempotencyKey;
        this.reason = reason;
        this.postedBy = postedBy;
        this.postedAt = now;
        this.createdAt = now;
    }

    public UUID getId() { return id; }
    public String getAdjustmentType() { return adjustmentType; }
    public String getStatus() { return status; }
    public BigDecimal getDifferenceAmount() { return differenceAmount; }
    public String getDebitPaymentStatus() { return debitPaymentStatus; }
}
