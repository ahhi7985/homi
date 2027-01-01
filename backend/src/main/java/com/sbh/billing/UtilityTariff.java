package com.sbh.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Biểu giá Điện / Nước phiên bản hóa (bảng `utility_tariffs` thuộc module billing).
 * Không bao giờ sửa giá của phiên bản cũ để bảo toàn lịch sử hóa đơn (BR-22, BR-24).
 * PostgreSQL GiST Exclusion `ex_tariff_effective_daterange` bảo đảm không có 2 biểu giá
 * cùng loại điện/nước bị chồng lấn khoảng ngày hiệu lực [effective_from, effective_to).
 */
@Entity
@Table(name = "utility_tariffs")
public class UtilityTariff {

    public enum UtilityType {
        ELECTRICITY, WATER
    }

    public enum PricingMethod {
        REGULATED_RENTAL_ELECTRICITY, PROGRESSIVE_TIERED, FLAT, WATER_FLAT, WATER_TIERED
    }

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "boarding_house_id", nullable = false)
    private UUID boardingHouseId;

    @Enumerated(EnumType.STRING)
    @Column(name = "utility_type", nullable = false, length = 20)
    private UtilityType utilityType;

    @Column(name = "version_no", nullable = false)
    private int versionNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "pricing_method", nullable = false, length = 40)
    private PricingMethod pricingMethod;

    @Column(name = "vat_rate", nullable = false, precision = 5, scale = 4)
    private BigDecimal vatRate;

    @Column(name = "legal_decision_ref", length = 120)
    private String legalDecisionRef;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected UtilityTariff() {
    }

    public UtilityTariff(
            UUID id,
            UUID landlordId,
            UUID boardingHouseId,
            UtilityType utilityType,
            int versionNo,
            PricingMethod pricingMethod,
            BigDecimal vatRate,
            String legalDecisionRef,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            UUID createdBy,
            Instant now) {
        this.id = id;
        this.landlordId = landlordId;
        this.boardingHouseId = boardingHouseId;
        this.utilityType = utilityType;
        this.versionNo = versionNo;
        this.pricingMethod = pricingMethod;
        this.vatRate = vatRate;
        this.legalDecisionRef = legalDecisionRef;
        this.effectiveFrom = effectiveFrom;
        this.effectiveTo = effectiveTo;
        this.createdBy = createdBy;
        this.createdAt = now;
    }

    public void closeAt(LocalDate closingDate) {
        this.effectiveTo = closingDate;
    }

    public UUID getId() { return id; }
    public UUID getLandlordId() { return landlordId; }
    public UUID getBoardingHouseId() { return boardingHouseId; }
    public UtilityType getUtilityType() { return utilityType; }
    public int getVersionNo() { return versionNo; }
    public PricingMethod getPricingMethod() { return pricingMethod; }
    public BigDecimal getVatRate() { return vatRate; }
    public String getLegalDecisionRef() { return legalDecisionRef; }
    public LocalDate getEffectiveFrom() { return effectiveFrom; }
    public LocalDate getEffectiveTo() { return effectiveTo; }
    public Instant getCreatedAt() { return createdAt; }
}
