package com.sbh.property;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Thực thể Khu trọ (bảng `boarding_houses` thuộc module property).
 * Mỗi khu trọ thuộc duy nhất 1 Chủ trọ (landlord_id) và mang cờ `is_demo`
 * để khóa cứng cô lập dữ liệu qua Composite FK ở tầng PostgreSQL.
 */
@Entity
@Table(name = "boarding_houses")
public class BoardingHouse {

    public enum ProrationMethod {
        ACTUAL_CALENDAR_DAYS, FIXED_30_DAYS
    }

    public enum RoundingModeOption {
        HALF_UP_1_VND, HALF_UP_1000_VND
    }

    public enum Status {
        ACTIVE, ARCHIVED
    }

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "is_demo", nullable = false)
    private boolean isDemo;

    @Column(name = "code", nullable = false, length = 32)
    private String code;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "address_line", nullable = false, columnDefinition = "text")
    private String addressLine;

    @Column(name = "ward", length = 100)
    private String ward;

    @Column(name = "district", length = 100)
    private String district;

    @Column(name = "province_city", length = 100)
    private String provinceCity;

    @Column(name = "billing_day", nullable = false)
    private short billingDay;

    @Column(name = "due_day_offset", nullable = false)
    private short dueDayOffset;

    @Enumerated(EnumType.STRING)
    @Column(name = "proration_method", nullable = false, length = 32)
    private ProrationMethod prorationMethod;

    @Enumerated(EnumType.STRING)
    @Column(name = "rounding_mode", nullable = false, length = 32)
    private RoundingModeOption roundingMode;

    // Ngưỡng tin cậy AI mặc định 0.950 (BR-15) và hệ số cảnh báo bất thường 2.50x
    @Column(name = "ai_confidence_threshold", nullable = false, precision = 4, scale = 3)
    private BigDecimal aiConfidenceThreshold;

    @Column(name = "anomaly_multiplier", nullable = false, precision = 4, scale = 2)
    private BigDecimal anomalyMultiplier;

    @Column(name = "auto_approve_landlord_readings", nullable = false)
    private boolean autoApproveLandlordReadings;

    @Column(name = "emergency_contact_phone", length = 30)
    private String emergencyContactPhone;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected BoardingHouse() {
    }

    public BoardingHouse(
            UUID id,
            UUID landlordId,
            boolean isDemo,
            String code,
            String name,
            String addressLine,
            String ward,
            String district,
            String provinceCity,
            short billingDay,
            short dueDayOffset,
            ProrationMethod prorationMethod,
            String emergencyContactPhone,
            Instant now) {
        this.id = id;
        this.landlordId = landlordId;
        this.isDemo = isDemo;
        this.code = code;
        this.name = name;
        this.addressLine = addressLine;
        this.ward = ward;
        this.district = district;
        this.provinceCity = provinceCity;
        this.billingDay = billingDay;
        this.dueDayOffset = dueDayOffset;
        this.prorationMethod = prorationMethod;
        this.roundingMode = RoundingModeOption.HALF_UP_1_VND;
        this.aiConfidenceThreshold = new BigDecimal("0.950");
        this.anomalyMultiplier = new BigDecimal("2.50");
        this.autoApproveLandlordReadings = true;
        this.emergencyContactPhone = emergencyContactPhone;
        this.status = Status.ACTIVE;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void updateDetails(
            String name,
            String addressLine,
            String ward,
            String district,
            String provinceCity,
            short billingDay,
            short dueDayOffset,
            ProrationMethod prorationMethod,
            String emergencyContactPhone,
            Instant now) {
        this.name = name;
        this.addressLine = addressLine;
        this.ward = ward;
        this.district = district;
        this.provinceCity = provinceCity;
        this.billingDay = billingDay;
        this.dueDayOffset = dueDayOffset;
        this.prorationMethod = prorationMethod;
        this.emergencyContactPhone = emergencyContactPhone;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getLandlordId() { return landlordId; }
    public boolean isDemo() { return isDemo; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getAddressLine() { return addressLine; }
    public String getWard() { return ward; }
    public String getDistrict() { return district; }
    public String getProvinceCity() { return provinceCity; }
    public short getBillingDay() { return billingDay; }
    public short getDueDayOffset() { return dueDayOffset; }
    public ProrationMethod getProrationMethod() { return prorationMethod; }
    public RoundingModeOption getRoundingMode() { return roundingMode; }
    public BigDecimal getAiConfidenceThreshold() { return aiConfidenceThreshold; }
    public BigDecimal getAnomalyMultiplier() { return anomalyMultiplier; }
    public String getEmergencyContactPhone() { return emergencyContactPhone; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
