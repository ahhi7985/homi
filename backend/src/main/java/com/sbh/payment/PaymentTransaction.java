package com.sbh.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Giao dịch tiền vào thực tế (bảng `payment_transactions`).
 * Tách biệt tuyệt đối dữ liệu Demo (`DEMO_SANDBOX` + `DEMO_SIMULATED`) với dữ liệu thật (`chk_ptx_demo_firewall`).
 */
@Entity
@Table(name = "payment_transactions")
public class PaymentTransaction {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "tenant_account_id")
    private UUID tenantAccountId;

    @Column(name = "is_demo", nullable = false)
    private boolean demo;

    @Column(name = "payment_method", nullable = false, length = 28)
    private String paymentMethod;

    @Column(name = "provider", nullable = false, length = 32)
    private String provider;

    @Column(name = "destination_bank_account", nullable = false, length = 34)
    private String destinationBankAccount;

    @Column(name = "external_tx_id", nullable = false, length = 128)
    private String externalTxId;

    @Column(name = "amount", nullable = false, precision = 15, scale = 0)
    private BigDecimal amount;

    @Column(name = "allocated_total", nullable = false, precision = 15, scale = 0)
    private BigDecimal allocatedTotal;

    @Column(name = "overpayment_credited_total", nullable = false, precision = 15, scale = 0)
    private BigDecimal overpaymentCreditedTotal;

    @Column(name = "transfer_content", columnDefinition = "text")
    private String transferContent;

    @Column(name = "status", nullable = false, length = 24)
    private String status;

    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt;

    @Column(name = "verified_by")
    private UUID verifiedBy;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected PaymentTransaction() {
    }

    public PaymentTransaction(
            UUID id,
            UUID landlordId,
            UUID tenantAccountId,
            boolean demo,
            String paymentMethod,
            String provider,
            String destinationBankAccount,
            String externalTxId,
            BigDecimal amount,
            String transferContent,
            UUID verifiedBy) {
        OffsetDateTime now = OffsetDateTime.now();
        this.id = id;
        this.landlordId = landlordId;
        this.tenantAccountId = tenantAccountId;
        this.demo = demo;
        this.paymentMethod = paymentMethod;
        this.provider = provider;
        this.destinationBankAccount = destinationBankAccount;
        this.externalTxId = externalTxId;
        this.amount = amount;
        this.allocatedTotal = BigDecimal.ZERO;
        this.overpaymentCreditedTotal = BigDecimal.ZERO;
        this.transferContent = transferContent;
        this.status = "VERIFIED";
        this.occurredAt = now;
        this.verifiedBy = verifiedBy;
        this.createdAt = now;
    }

    public UUID getId() { return id; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getAllocatedTotal() { return allocatedTotal; }
    public BigDecimal getOverpaymentCreditedTotal() { return overpaymentCreditedTotal; }
    public String getStatus() { return status; }

    public void recordAllocation(BigDecimal allocated, BigDecimal overpaymentCredited) {
        this.allocatedTotal = this.allocatedTotal.add(allocated);
        this.overpaymentCreditedTotal = this.overpaymentCreditedTotal.add(overpaymentCredited);
        BigDecimal used = this.allocatedTotal.add(this.overpaymentCreditedTotal);
        this.status = used.compareTo(this.amount) >= 0 ? "FULLY_ALLOCATED" : "PARTIALLY_ALLOCATED";
    }
}
