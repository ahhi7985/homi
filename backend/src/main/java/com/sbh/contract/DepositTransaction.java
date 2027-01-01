package com.sbh.contract;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Sổ cái tiền cọc bất biến (bảng `deposit_transactions`).
 * Chỉ cho phép INSERT (Trigger PostgreSQL cấm UPDATE/DELETE) để lưu đầy đủ lịch sử thu cọc,
 * khấu trừ hư hại, chuyển cọc khi gia hạn và hoàn trả cọc (BR-20).
 */
@Entity
@Table(name = "deposit_transactions")
public class DepositTransaction {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "contract_id", nullable = false)
    private UUID contractId;

    @Column(name = "tx_type", nullable = false, length = 36)
    private String txType;

    @Column(name = "signed_amount", nullable = false, precision = 15, scale = 0)
    private BigDecimal signedAmount;

    @Column(name = "balance_after", nullable = false, precision = 15, scale = 0)
    private BigDecimal balanceAfter;

    @Column(name = "related_invoice_id")
    private UUID relatedInvoiceId;

    @Column(name = "disbursement_id")
    private UUID disbursementId;

    @Column(name = "evidence_image_id")
    private UUID evidenceImageId;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 100)
    private String idempotencyKey;

    @Column(name = "description", nullable = false, columnDefinition = "text")
    private String description;

    @Column(name = "actor_id", nullable = false)
    private UUID actorId;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected DepositTransaction() {
    }

    public DepositTransaction(
            UUID id,
            UUID landlordId,
            UUID contractId,
            String txType,
            BigDecimal signedAmount,
            BigDecimal balanceAfter,
            String idempotencyKey,
            String description,
            UUID actorId) {
        this.id = id;
        this.landlordId = landlordId;
        this.contractId = contractId;
        this.txType = txType;
        this.signedAmount = signedAmount;
        this.balanceAfter = balanceAfter;
        this.idempotencyKey = idempotencyKey;
        this.description = description;
        this.actorId = actorId;
        this.createdAt = OffsetDateTime.now();
    }

    public UUID getId() { return id; }
    public String getTxType() { return txType; }
    public BigDecimal getSignedAmount() { return signedAmount; }
    public BigDecimal getBalanceAfter() { return balanceAfter; }
    public String getDescription() { return description; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
