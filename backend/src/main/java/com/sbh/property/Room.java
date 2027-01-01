package com.sbh.property;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Thực thể Phòng trọ (bảng `rooms` thuộc module property).
 * Trạng thái phòng (`AVAILABLE`, `OCCUPIED`, `MAINTENANCE`) tách biệt với vòng đời Hợp đồng:
 * - Chủ trọ chỉ được chuyển tay giữa `AVAILABLE <-> MAINTENANCE`.
 * - Chuyển sang hoặc rời khỏi `OCCUPIED` chỉ diễn ra qua luồng nhận/trả phòng của Hợp đồng (BR-02, BR-05).
 */
@Entity
@Table(name = "rooms")
public class Room {

    public enum RoomStatus {
        AVAILABLE, OCCUPIED, MAINTENANCE
    }

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "boarding_house_id", nullable = false)
    private UUID boardingHouseId;

    @Column(name = "is_demo", nullable = false)
    private boolean isDemo;

    @Column(name = "code", nullable = false, length = 32)
    private String code;

    @Column(name = "floor_label", length = 32)
    private String floorLabel;

    @Column(name = "base_monthly_rent", nullable = false, precision = 15, scale = 0)
    private BigDecimal baseMonthlyRent;

    @Column(name = "max_occupants", nullable = false)
    private short maxOccupants;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RoomStatus status;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Room() {
    }

    public Room(
            UUID id,
            UUID landlordId,
            UUID boardingHouseId,
            boolean isDemo,
            String code,
            String floorLabel,
            BigDecimal baseMonthlyRent,
            short maxOccupants,
            Instant now) {
        this.id = id;
        this.landlordId = landlordId;
        this.boardingHouseId = boardingHouseId;
        this.isDemo = isDemo;
        this.code = code;
        this.floorLabel = floorLabel;
        this.baseMonthlyRent = baseMonthlyRent;
        this.maxOccupants = maxOccupants;
        this.status = RoomStatus.AVAILABLE;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void updateDetails(String floorLabel, BigDecimal baseMonthlyRent, short maxOccupants, Instant now) {
        this.floorLabel = floorLabel;
        this.baseMonthlyRent = baseMonthlyRent;
        this.maxOccupants = maxOccupants;
        this.updatedAt = now;
    }

    public void changeStatus(RoomStatus target, Instant now) {
        this.status = target;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getLandlordId() { return landlordId; }
    public UUID getBoardingHouseId() { return boardingHouseId; }
    public boolean isDemo() { return isDemo; }
    public String getCode() { return code; }
    public String getFloorLabel() { return floorLabel; }
    public BigDecimal getBaseMonthlyRent() { return baseMonthlyRent; }
    public short getMaxOccupants() { return maxOccupants; }
    public RoomStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
