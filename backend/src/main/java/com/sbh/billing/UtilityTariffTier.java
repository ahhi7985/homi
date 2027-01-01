package com.sbh.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Từng bậc đơn giá của một phiên bản biểu giá (bảng `utility_tariff_tiers`).
 * Dùng chung cho cả giá phẳng 1 bậc (from_unit = 0, to_unit = NULL)
 * lẫn biểu giá điện bậc thang 5 bậc theo quy định Nhà nước.
 */
@Entity
@Table(name = "utility_tariff_tiers")
public class UtilityTariffTier {

    @Id
    private UUID id;

    @Column(name = "tariff_id", nullable = false)
    private UUID tariffId;

    @Column(name = "tier_order", nullable = false)
    private short tierOrder;

    @Column(name = "from_unit", nullable = false, precision = 12, scale = 3)
    private BigDecimal fromUnit;

    @Column(name = "to_unit", precision = 12, scale = 3)
    private BigDecimal toUnit;

    @Column(name = "unit_price", nullable = false, precision = 15, scale = 2)
    private BigDecimal unitPrice;

    protected UtilityTariffTier() {
    }

    public UtilityTariffTier(
            UUID id,
            UUID tariffId,
            short tierOrder,
            BigDecimal fromUnit,
            BigDecimal toUnit,
            BigDecimal unitPrice) {
        this.id = id;
        this.tariffId = tariffId;
        this.tierOrder = tierOrder;
        this.fromUnit = fromUnit;
        this.toUnit = toUnit;
        this.unitPrice = unitPrice;
    }

    public UUID getId() { return id; }
    public UUID getTariffId() { return tariffId; }
    public short getTierOrder() { return tierOrder; }
    public BigDecimal getFromUnit() { return fromUnit; }
    public BigDecimal getToUnit() { return toUnit; }
    public BigDecimal getUnitPrice() { return unitPrice; }
}
