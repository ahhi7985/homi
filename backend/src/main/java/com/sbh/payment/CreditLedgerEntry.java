package com.sbh.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Sổ cái Ví tiền thừa của người thuê (bảng `credit_ledger_entries` — chỉ thêm mới).
 * Ghi lại mọi khoản tiền chuyển dư (PAYMENT_OVERPAYMENT_CREDIT) hoặc giảm trừ hóa đơn đã đóng (INVOICE_ADJUSTMENT_CREDIT).
 */
@Entity
@Table(name = "credit_ledger_entries")
public class CreditLedgerEntry {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "tenant_account_id", nullable = false)
    private UUID tenantAccountId;

    @Column(name = "is_demo", nullable = false)
    private boolean demo;

    @Column(name = "entry_type", nullable = false, length = 40)
    private String entryType;

    @Column(name = "signed_amount", nullable = false, precision = 15, scale = 0)
    private BigDecimal signedAmount;

    @Column(name = "balance_after", nullable = false, precision = 15, scale = 0)
    private BigDecimal balanceAfter;

    @Column(name = "related_invoice_id")
    private UUID relatedInvoiceId;

    @Column(name = "related_adjustment_id")
    private UUID relatedAdjustmentId;

    @Column(name = "related_payment_tx_id")
    private UUID relatedPaymentTxId;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 100)
    private String idempotencyKey;

    @Column(name = "reason", nullable = false, columnDefinition = "text")
    private String reason;

    @Column(name = "actor_id")
    private UUID actorId;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected CreditLedgerEntry() {
    }

    public CreditLedgerEntry(
            UUID id,
            UUID landlordId,
            UUID tenantAccountId,
            boolean demo,
            String entryType,
            BigDecimal signedAmount,
            BigDecimal balanceAfter,
            UUID relatedInvoiceId,
            UUID relatedAdjustmentId,
            UUID relatedPaymentTxId,
            String idempotencyKey,
            String reason,
            UUID actorId) {
        this.id = id;
        this.landlordId = landlordId;
        this.tenantAccountId = tenantAccountId;
        this.demo = demo;
        this.entryType = entryType;
        this.signedAmount = signedAmount;
        this.balanceAfter = balanceAfter;
        this.relatedInvoiceId = relatedInvoiceId;
        this.relatedAdjustmentId = relatedAdjustmentId;
        this.relatedPaymentTxId = relatedPaymentTxId;
        this.idempotencyKey = idempotencyKey;
        this.reason = reason;
        this.actorId = actorId;
        this.createdAt = OffsetDateTime.now();
    }

    public UUID getId() { return id; }
    public String getEntryType() { return entryType; }
    public BigDecimal getSignedAmount() { return signedAmount; }
    public BigDecimal getBalanceAfter() { return balanceAfter; }
}
