package com.sbh.maintenance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Nhật ký xử lý sửa chữa (bảng `maintenance_work_logs` — chỉ thêm mới, không sửa/xóa).
 */
@Entity
@Table(name = "maintenance_work_logs")
public class MaintenanceWorkLog {

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Column(name = "log_type", nullable = false, length = 24)
    private String logType;

    @Column(name = "from_status", length = 20)
    private String fromStatus;

    @Column(name = "to_status", length = 20)
    private String toStatus;

    @Column(name = "actor_id", nullable = false)
    private UUID actorId;

    @Column(name = "work_description", nullable = false, columnDefinition = "text")
    private String workDescription;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected MaintenanceWorkLog() {
    }

    public MaintenanceWorkLog(
            UUID id,
            UUID landlordId,
            UUID requestId,
            String logType,
            String fromStatus,
            String toStatus,
            UUID actorId,
            String workDescription) {
        this.id = id;
        this.landlordId = landlordId;
        this.requestId = requestId;
        this.logType = logType;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.actorId = actorId;
        this.workDescription = workDescription;
        this.createdAt = OffsetDateTime.now();
    }

    public UUID getId() { return id; }
    public String getLogType() { return logType; }
    public String getFromStatus() { return fromStatus; }
    public String getToStatus() { return toStatus; }
    public String getWorkDescription() { return workDescription; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
