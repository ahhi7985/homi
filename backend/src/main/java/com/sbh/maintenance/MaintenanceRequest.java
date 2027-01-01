package com.sbh.maintenance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Yêu cầu sửa chữa / báo hỏng (bảng `maintenance_requests`).
 * Hỗ trợ cả sự cố trong phòng (`ROOM`) lẫn khu vực chung (`COMMON_AREA`, `roomId == null`).
 */
@Entity
@Table(name = "maintenance_requests")
public class MaintenanceRequest {

    public enum RequestStatus {
        SUBMITTED,
        ACKNOWLEDGED,
        IN_PROGRESS,
        WAITING_PARTS,
        WAITING_TENANT,
        RESOLVED,
        CLOSED,
        REJECTED,
        CANCELLED
    }

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "boarding_house_id", nullable = false)
    private UUID boardingHouseId;

    @Column(name = "room_id")
    private UUID roomId;

    @Column(name = "contract_id", nullable = false)
    private UUID contractId;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "is_demo", nullable = false)
    private boolean demo;

    @Column(name = "reported_by", nullable = false)
    private UUID reportedBy;

    @Column(name = "location_type", nullable = false, length = 20)
    private String locationType;

    @Column(name = "category", nullable = false, length = 24)
    private String category;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "description", nullable = false, columnDefinition = "text")
    private String description;

    @Column(name = "preferred_appointment_note", columnDefinition = "text")
    private String preferredAppointmentNote;

    @Column(name = "reported_priority", nullable = false, length = 16)
    private String reportedPriority;

    @Column(name = "assessed_priority", nullable = false, length = 16)
    private String assessedPriority;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RequestStatus status;

    @Column(name = "assigned_technician", length = 150)
    private String assignedTechnician;

    @Column(name = "landlord_note", columnDefinition = "text")
    private String landlordNote;

    @Column(name = "status_reason", columnDefinition = "text")
    private String statusReason;

    @Column(name = "reported_at", nullable = false)
    private OffsetDateTime reportedAt;

    @Column(name = "acknowledged_at")
    private OffsetDateTime acknowledgedAt;

    @Column(name = "scheduled_at")
    private OffsetDateTime scheduledAt;

    @Column(name = "resolved_at")
    private OffsetDateTime resolvedAt;

    @Column(name = "closed_at")
    private OffsetDateTime closedAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected MaintenanceRequest() {
    }

    public MaintenanceRequest(
            UUID id,
            UUID landlordId,
            UUID boardingHouseId,
            UUID roomId,
            UUID contractId,
            UUID tenantId,
            boolean demo,
            UUID reportedBy,
            String locationType,
            String category,
            String title,
            String description,
            String preferredAppointmentNote,
            String reportedPriority) {
        OffsetDateTime now = OffsetDateTime.now();
        this.id = id;
        this.landlordId = landlordId;
        this.boardingHouseId = boardingHouseId;
        this.roomId = roomId;
        this.contractId = contractId;
        this.tenantId = tenantId;
        this.demo = demo;
        this.reportedBy = reportedBy;
        this.locationType = locationType;
        this.category = category;
        this.title = title;
        this.description = description;
        this.preferredAppointmentNote = preferredAppointmentNote;
        this.reportedPriority = reportedPriority;
        this.assessedPriority = reportedPriority;
        this.status = RequestStatus.SUBMITTED;
        this.reportedAt = now;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getLandlordId() { return landlordId; }
    public UUID getBoardingHouseId() { return boardingHouseId; }
    public UUID getRoomId() { return roomId; }
    public UUID getContractId() { return contractId; }
    public UUID getTenantId() { return tenantId; }
    public String getLocationType() { return locationType; }
    public String getCategory() { return category; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public String getReportedPriority() { return reportedPriority; }
    public String getAssessedPriority() { return assessedPriority; }
    public RequestStatus getStatus() { return status; }
    public String getAssignedTechnician() { return assignedTechnician; }
    public String getStatusReason() { return statusReason; }

    public void transitionTo(RequestStatus next, String reason, String assignedTechnician, String landlordNote) {
        OffsetDateTime now = OffsetDateTime.now();
        this.status = next;
        if (reason != null && !reason.isBlank()) {
            this.statusReason = reason;
        }
        if (assignedTechnician != null) {
            this.assignedTechnician = assignedTechnician;
        }
        if (landlordNote != null) {
            this.landlordNote = landlordNote;
        }
        if (next == RequestStatus.ACKNOWLEDGED && this.acknowledgedAt == null) {
            this.acknowledgedAt = now;
        } else if (next == RequestStatus.RESOLVED) {
            this.resolvedAt = now;
        } else if (next == RequestStatus.CLOSED) {
            this.closedAt = now;
        }
        this.updatedAt = now;
    }
}
