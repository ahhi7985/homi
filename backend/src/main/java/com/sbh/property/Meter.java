package com.sbh.property;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Đồng hồ điện/nước vật lý (bảng `meters`).
 * Trạng thái vật lý chỉ gồm: IN_STOCK, FAULTY, RETIRED — còn việc đang gắn ở phòng nào
 * được quản lý duy nhất tại bảng `meter_installations` (P0-6.4).
 */
@Entity
@Table(name = "meters")
public class Meter {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "boarding_house_id", nullable = false)
    private UUID boardingHouseId;

    @Column(name = "is_demo", nullable = false)
    private boolean demo;

    @Column(name = "meter_type", nullable = false, length = 20)
    private String meterType;

    @Column(name = "serial_number", nullable = false, length = 64)
    private String serialNumber;

    @Column(name = "max_digits", nullable = false)
    private short maxDigits;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Meter() {
    }

    public Meter(
            UUID id,
            UUID landlordId,
            UUID boardingHouseId,
            boolean demo,
            String meterType,
            String serialNumber,
            short maxDigits,
            String notes) {
        OffsetDateTime now = OffsetDateTime.now();
        this.id = id;
        this.landlordId = landlordId;
        this.boardingHouseId = boardingHouseId;
        this.demo = demo;
        this.meterType = meterType;
        this.serialNumber = serialNumber;
        this.maxDigits = maxDigits;
        this.status = "IN_STOCK";
        this.notes = notes;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getLandlordId() { return landlordId; }
    public UUID getBoardingHouseId() { return boardingHouseId; }
    public boolean isDemo() { return demo; }
    public String getMeterType() { return meterType; }
    public String getSerialNumber() { return serialNumber; }
    public short getMaxDigits() { return maxDigits; }
    public String getStatus() { return status; }
    public void setStatus(String status) {
        this.status = status;
        this.updatedAt = OffsetDateTime.now();
    }
}
