package com.sbh.audit;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository ghi và đọc lịch sử kiểm toán theo `landlordId` và đối tượng nghiệp vụ.
 */
public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {
    List<AuditLog> findAllByLandlordIdAndEntityTypeAndEntityIdOrderByCreatedAtDesc(
            UUID landlordId, String entityType, UUID entityId);
}
