package com.sbh.metering;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Lịch sử lắp đặt đồng hồ tại phòng (bảng `meter_installations`).
 * Nguồn sự thật duy nhất cho chỉ số đầu (`initial_reading`) và chỉ số cuối (`final_reading` / `UNREADABLE`)
 * giúp cộng dồn sản lượng chính xác khi thay đồng hồ giữa tháng (P0-6.1).
 */
@Entity
@Table(name = "meter_installations")
public class MeterInstallation {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "boarding_house_id", nullable = false)
    private UUID boardingHouseId;

    @Column(name = "room_id", nullable = false)
    private UUID roomId;

    @Column(name = "meter_id", nullable = false)
    private UUID meterId;

    @Column(name = "meter_type", nullable = false, length = 20)
    private String meterType;

    @Column(name = "installed_at", nullable = false)
    private OffsetDateTime installedAt;

    @Column(name = "initial_reading", nullable = false, precision = 12, scale = 3)
    private BigDecimal initialReading;

    @Column(name = "initial_photo_image_id", nullable = false)
    private UUID initialPhotoImageId;

    @Column(name = "install_reason", columnDefinition = "text")
    private String installReason;

    @Column(name = "installed_by", nullable = false)
    private UUID installedBy;

    @Column(name = "removed_at")
    private OffsetDateTime removedAt;

    @Column(name = "final_reading_status", length = 16)
    private String finalReadingStatus;

    @Column(name = "final_reading", precision = 12, scale = 3)
    private BigDecimal finalReading;

    @Column(name = "final_photo_image_id")
    private UUID finalPhotoImageId;

    @Column(name = "removal_reason", columnDefinition = "text")
    private String removalReason;

    @Column(name = "removed_by")
    private UUID removedBy;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected MeterInstallation() {
    }

    public MeterInstallation(
            UUID id,
            UUID landlordId,
            UUID boardingHouseId,
            UUID roomId,
            UUID meterId,
            String meterType,
            OffsetDateTime installedAt,
            BigDecimal initialReading,
            UUID initialPhotoImageId,
            String installReason,
            UUID installedBy) {
        this.id = id;
        this.landlordId = landlordId;
        this.boardingHouseId = boardingHouseId;
        this.roomId = roomId;
        this.meterId = meterId;
        this.meterType = meterType;
        this.installedAt = installedAt;
        this.initialReading = initialReading;
        this.initialPhotoImageId = initialPhotoImageId;
        this.installReason = installReason;
        this.installedBy = installedBy;
        this.status = "ACTIVE";
        this.createdAt = OffsetDateTime.now();
    }

    public UUID getId() { return id; }
    public UUID getLandlordId() { return landlordId; }
    public UUID getBoardingHouseId() { return boardingHouseId; }
    public UUID getRoomId() { return roomId; }
    public UUID getMeterId() { return meterId; }
    public String getMeterType() { return meterType; }
    public OffsetDateTime getInstalledAt() { return installedAt; }
    public BigDecimal getInitialReading() { return initialReading; }
    public String getFinalReadingStatus() { return finalReadingStatus; }
    public BigDecimal getFinalReading() { return finalReading; }
    public String getStatus() { return status; }

    public void close(
            OffsetDateTime removedAt,
            String finalReadingStatus,
            BigDecimal finalReading,
            UUID finalPhotoImageId,
            String removalReason,
            UUID removedBy) {
        this.status = "CLOSED";
        this.removedAt = removedAt;
        this.finalReadingStatus = finalReadingStatus;
        this.finalReading = finalReading;
        this.finalPhotoImageId = finalPhotoImageId;
        this.removalReason = removalReason;
        this.removedBy = removedBy;
    }
}
