package com.sbh.contract;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Tài khoản tài chính của Người thuê (bảng `tenant_accounts`).
 * Số dư ví tiền thừa (`cached_credit_balance`) thuộc về người thuê, không thuộc về phòng,
 * nên khi đổi phòng hoặc gia hạn hợp đồng, tiền thừa vẫn được giữ nguyên (BR-18).
 */
@Entity
@Table(name = "tenant_accounts")
public class TenantAccount {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "primary_tenant_id", nullable = false)
    private UUID primaryTenantId;

    @Column(name = "is_demo", nullable = false)
    private boolean demo;

    @Column(name = "cached_credit_balance", nullable = false, precision = 15, scale = 0)
    private BigDecimal cachedCreditBalance;

    @Column(name = "reserved_credit_balance", nullable = false, precision = 15, scale = 0)
    private BigDecimal reservedCreditBalance;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected TenantAccount() {
    }

    public TenantAccount(UUID id, UUID landlordId, UUID primaryTenantId, boolean demo) {
        OffsetDateTime now = OffsetDateTime.now();
        this.id = id;
        this.landlordId = landlordId;
        this.primaryTenantId = primaryTenantId;
        this.demo = demo;
        this.cachedCreditBalance = BigDecimal.ZERO;
        this.reservedCreditBalance = BigDecimal.ZERO;
        this.status = "ACTIVE";
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getLandlordId() { return landlordId; }
    public UUID getPrimaryTenantId() { return primaryTenantId; }
    public boolean isDemo() { return demo; }
    public BigDecimal getCachedCreditBalance() { return cachedCreditBalance; }
    public BigDecimal getReservedCreditBalance() { return reservedCreditBalance; }
    public String getStatus() { return status; }

    public void setCachedCreditBalance(BigDecimal cachedCreditBalance) {
        this.cachedCreditBalance = cachedCreditBalance;
        this.updatedAt = OffsetDateTime.now();
    }
}
