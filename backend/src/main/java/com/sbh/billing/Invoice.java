package com.sbh.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Hóa đơn tiền trọ hàng tháng (bảng `invoices`).
 * Tách bạch 2 trạng thái độc lập: `invoiceStatus` (DRAFT/ISSUED/VOIDED/SUPERSEDED)
 * và `paymentStatus` (UNPAID/PARTIALLY_PAID/PAID). Khi phát hành (ISSUED) bắt buộc khóa `financial_snapshot_json`.
 */
@Entity
@Table(name = "invoices")
public class Invoice {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "boarding_house_id", nullable = false)
    private UUID boardingHouseId;

    @Column(name = "room_id", nullable = false)
    private UUID roomId;

    @Column(name = "contract_id", nullable = false)
    private UUID contractId;

    @Column(name = "tenant_account_id", nullable = false)
    private UUID tenantAccountId;

    @Column(name = "is_demo", nullable = false)
    private boolean demo;

    @Column(name = "invoice_number", nullable = false, length = 40)
    private String invoiceNumber;

    @Column(name = "invoice_type", nullable = false, length = 24)
    private String invoiceType;

    @Column(name = "billing_period", nullable = false)
    private LocalDate billingPeriod;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

    @Column(name = "calendar_days_in_month", nullable = false)
    private short calendarDaysInMonth;

    @Column(name = "chargeable_days", nullable = false)
    private short chargeableDays;

    @Column(name = "issue_date")
    private LocalDate issueDate;

    @Column(name = "published_at")
    private OffsetDateTime publishedAt;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "original_gross_total", nullable = false, precision = 15, scale = 0)
    private BigDecimal originalGrossTotal;

    @Column(name = "posted_credit_notes", nullable = false, precision = 15, scale = 0)
    private BigDecimal postedCreditNotes;

    @Column(name = "cash_allocated", nullable = false, precision = 15, scale = 0)
    private BigDecimal cashAllocated;

    @Column(name = "credit_applied", nullable = false, precision = 15, scale = 0)
    private BigDecimal creditApplied;

    @Column(name = "excess_credited_total", nullable = false, precision = 15, scale = 0)
    private BigDecimal excessCreditedTotal;

    @Column(name = "invoice_status", nullable = false, length = 20)
    private String invoiceStatus;

    @Column(name = "payment_status", nullable = false, length = 20)
    private String paymentStatus;

    @Column(name = "vietqr_reference", unique = true, length = 32)
    private String vietqrReference;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "financial_snapshot_json", columnDefinition = "jsonb")
    private String financialSnapshotJson;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Invoice() {
    }

    public Invoice(
            UUID id,
            UUID landlordId,
            UUID boardingHouseId,
            UUID roomId,
            UUID contractId,
            UUID tenantAccountId,
            boolean demo,
            String invoiceNumber,
            LocalDate billingPeriod,
            LocalDate periodStart,
            LocalDate periodEnd,
            short calendarDaysInMonth,
            short chargeableDays,
            BigDecimal originalGrossTotal) {
        OffsetDateTime now = OffsetDateTime.now();
        this.id = id;
        this.landlordId = landlordId;
        this.boardingHouseId = boardingHouseId;
        this.roomId = roomId;
        this.contractId = contractId;
        this.tenantAccountId = tenantAccountId;
        this.demo = demo;
        this.invoiceNumber = invoiceNumber;
        this.invoiceType = "MONTHLY_CYCLE";
        this.billingPeriod = billingPeriod;
        this.periodStart = periodStart;
        this.periodEnd = periodEnd;
        this.calendarDaysInMonth = calendarDaysInMonth;
        this.chargeableDays = chargeableDays;
        this.originalGrossTotal = originalGrossTotal;
        this.postedCreditNotes = BigDecimal.ZERO;
        this.cashAllocated = BigDecimal.ZERO;
        this.creditApplied = BigDecimal.ZERO;
        this.excessCreditedTotal = BigDecimal.ZERO;
        this.invoiceStatus = "DRAFT";
        this.paymentStatus = originalGrossTotal.compareTo(BigDecimal.ZERO) == 0 ? "PAID" : "UNPAID";
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getLandlordId() { return landlordId; }
    public UUID getBoardingHouseId() { return boardingHouseId; }
    public UUID getRoomId() { return roomId; }
    public UUID getContractId() { return contractId; }
    public UUID getTenantAccountId() { return tenantAccountId; }
    public boolean isDemo() { return demo; }
    public String getInvoiceNumber() { return invoiceNumber; }
    public BigDecimal getOriginalGrossTotal() { return originalGrossTotal; }
    public BigDecimal getPostedCreditNotes() { return postedCreditNotes; }
    public BigDecimal getCashAllocated() { return cashAllocated; }
    public BigDecimal getCreditApplied() { return creditApplied; }
    public String getInvoiceStatus() { return invoiceStatus; }
    public String getPaymentStatus() { return paymentStatus; }
    public String getVietqrReference() { return vietqrReference; }
    public OffsetDateTime getPublishedAt() { return publishedAt; }

    public BigDecimal getAdjustedObligation() {
        return originalGrossTotal.subtract(postedCreditNotes);
    }

    public BigDecimal getOutstandingBalance() {
        BigDecimal diff = getAdjustedObligation().subtract(cashAllocated.add(creditApplied));
        return diff.compareTo(BigDecimal.ZERO) > 0 ? diff : BigDecimal.ZERO;
    }

    public void issue(LocalDate issueDate, LocalDate dueDate, String vietqrRef, String snapshotJson) {
        OffsetDateTime now = OffsetDateTime.now();
        this.invoiceStatus = "ISSUED";
        this.issueDate = issueDate;
        this.publishedAt = now;
        this.dueDate = dueDate;
        this.vietqrReference = vietqrRef;
        this.financialSnapshotJson = snapshotJson;
        this.updatedAt = now;
    }

    public void applyCashAllocation(BigDecimal allocated) {
        this.cashAllocated = this.cashAllocated.add(allocated);
        recomputePaymentStatus();
    }

    public void applyCreditNote(BigDecimal creditNoteAmount, BigDecimal excessCredited) {
        this.postedCreditNotes = this.postedCreditNotes.add(creditNoteAmount);
        this.excessCreditedTotal = this.excessCreditedTotal.add(excessCredited);
        recomputePaymentStatus();
    }

    private void recomputePaymentStatus() {
        BigDecimal settled = cashAllocated.add(creditApplied);
        BigDecimal obligation = getAdjustedObligation();
        if (settled.compareTo(obligation) >= 0) {
            this.paymentStatus = "PAID";
        } else if (settled.compareTo(BigDecimal.ZERO) > 0) {
            this.paymentStatus = "PARTIALLY_PAID";
        } else {
            this.paymentStatus = "UNPAID";
        }
        this.updatedAt = OffsetDateTime.now();
    }
}
