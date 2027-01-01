package com.sbh.maintenance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Chi phí sửa chữa vận hành (bảng `maintenance_costs`).
 * Mặc định ghi nhận chi phí KHÔNG bao giờ tự động tính nợ cho người thuê (MR-08).
 */
@Entity
@Table(name = "maintenance_costs")
public class MaintenanceCost {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Column(name = "cost_category", nullable = false, length = 32)
    private String costCategory;

    @Column(name = "description", nullable = false, columnDefinition = "text")
    private String description;

    @Column(name = "amount", nullable = false, precision = 15, scale = 0)
    private BigDecimal amount;

    @Column(name = "responsibility_type", nullable = false, length = 32)
    private String responsibilityType;

    @Column(name = "approved_tenant_amount", nullable = false, precision = 15, scale = 0)
    private BigDecimal approvedTenantAmount;

    @Column(name = "settled_tenant_amount", nullable = false, precision = 15, scale = 0)
    private BigDecimal settledTenantAmount;

    @Column(name = "landlord_confirmed_tenant_fault", nullable = false)
    private boolean landlordConfirmedTenantFault;

    @Column(name = "recorded_by", nullable = false)
    private UUID recordedBy;

    @Column(name = "recorded_at", nullable = false)
    private OffsetDateTime recordedAt;

    protected MaintenanceCost() {
    }

    public MaintenanceCost(
            UUID id,
            UUID landlordId,
            UUID requestId,
            String costCategory,
            String description,
            BigDecimal amount,
            String responsibilityType,
            UUID recordedBy) {
        this.id = id;
        this.landlordId = landlordId;
        this.requestId = requestId;
        this.costCategory = costCategory;
        this.description = description;
        this.amount = amount;
        this.responsibilityType = responsibilityType == null ? "UNDETERMINED" : responsibilityType;
        this.approvedTenantAmount = BigDecimal.ZERO;
        this.settledTenantAmount = BigDecimal.ZERO;
        this.landlordConfirmedTenantFault = false;
        this.recordedBy = recordedBy;
        this.recordedAt = OffsetDateTime.now();
    }

    public UUID getId() { return id; }
    public String getCostCategory() { return costCategory; }
    public String getDescription() { return description; }
    public BigDecimal getAmount() { return amount; }
    public String getResponsibilityType() { return responsibilityType; }
    public BigDecimal getApprovedTenantAmount() { return approvedTenantAmount; }
    public BigDecimal getSettledTenantAmount() { return settledTenantAmount; }
}
