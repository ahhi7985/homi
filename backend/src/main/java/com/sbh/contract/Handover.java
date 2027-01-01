package com.sbh.contract;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Biên bản bàn giao nhận phòng / trả phòng (bảng `handovers`).
 */
@Entity
@Table(name = "handovers")
public class Handover {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "boarding_house_id", nullable = false)
    private UUID boardingHouseId;

    @Column(name = "room_id", nullable = false)
    private UUID roomId;

    @Column(name = "contract_id", nullable = false)
    private UUID contractId;

    @Column(name = "handover_type", nullable = false, length = 20)
    private String handoverType;

    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt;

    @Column(name = "local_handover_date", nullable = false)
    private LocalDate localHandoverDate;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "checklist_json", nullable = false, columnDefinition = "jsonb")
    private String checklistJson;

    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    @Column(name = "confirmed_by", nullable = false)
    private UUID confirmedBy;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected Handover() {
    }

    public Handover(
            UUID id,
            UUID landlordId,
            UUID boardingHouseId,
            UUID roomId,
            UUID contractId,
            String handoverType,
            OffsetDateTime occurredAt,
            LocalDate localHandoverDate,
            String checklistJson,
            String notes,
            UUID confirmedBy) {
        this.id = id;
        this.landlordId = landlordId;
        this.boardingHouseId = boardingHouseId;
        this.roomId = roomId;
        this.contractId = contractId;
        this.handoverType = handoverType;
        this.occurredAt = occurredAt;
        this.localHandoverDate = localHandoverDate;
        this.checklistJson = (checklistJson == null || checklistJson.isBlank()) ? "{}" : checklistJson;
        this.notes = notes;
        this.confirmedBy = confirmedBy;
        this.createdAt = OffsetDateTime.now();
    }

    public UUID getId() { return id; }
    public String getHandoverType() { return handoverType; }
    public OffsetDateTime getOccurredAt() { return occurredAt; }
}
