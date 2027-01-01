package com.sbh.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Bản ghi phân bổ tiền vào hóa đơn (bảng `payment_allocations` — chỉ thêm mới, luôn số dương > 0).
 */
@Entity
@Table(name = "payment_allocations")
public class PaymentAllocation {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "tenant_account_id", nullable = false)
    private UUID tenantAccountId;

    @Column(name = "is_demo", nullable = false)
    private boolean demo;

    @Column(name = "payment_transaction_id", nullable = false)
    private UUID paymentTransactionId;

    @Column(name = "invoice_id")
    private UUID invoiceId;

    @Column(name = "allocated_amount", nullable = false, precision = 15, scale = 0)
    private BigDecimal allocatedAmount;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 100)
    private String idempotencyKey;

    @Column(name = "allocated_by")
    private UUID allocatedBy;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected PaymentAllocation() {
    }

    public PaymentAllocation(
            UUID id,
            UUID landlordId,
            UUID tenantAccountId,
            boolean demo,
            UUID paymentTransactionId,
            UUID invoiceId,
            BigDecimal allocatedAmount,
            String idempotencyKey,
            UUID allocatedBy) {
        this.id = id;
        this.landlordId = landlordId;
        this.tenantAccountId = tenantAccountId;
        this.demo = demo;
        this.paymentTransactionId = paymentTransactionId;
        this.invoiceId = invoiceId;
        this.allocatedAmount = allocatedAmount;
        this.idempotencyKey = idempotencyKey;
        this.allocatedBy = allocatedBy;
        this.createdAt = OffsetDateTime.now();
    }

    public UUID getId() { return id; }
    public BigDecimal getAllocatedAmount() { return allocatedAmount; }
}
