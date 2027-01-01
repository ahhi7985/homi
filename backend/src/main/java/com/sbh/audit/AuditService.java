package com.sbh.audit;

import java.util.List;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dịch vụ ghi nhật ký kiểm toán dùng chung cho các module nghiệp vụ.
 * Tự động lấy `correlationId` từ MDC để nối chuỗi mọi thao tác trong cùng 1 request.
 */
@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public AuditLog record(
            UUID landlordId,
            UUID boardingHouseId,
            UUID actorId,
            String actorRole,
            String action,
            String entityType,
            UUID entityId,
            String oldValueJson,
            String newValueJson,
            String reason) {
        String correlationId = MDC.get("correlationId");
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }
        AuditLog entry = new AuditLog(
                UUID.randomUUID(),
                landlordId,
                boardingHouseId,
                actorId,
                actorRole,
                action,
                entityType,
                entityId,
                oldValueJson,
                newValueJson,
                reason,
                correlationId);
        return auditLogRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public List<AuditLog> listForEntity(UUID landlordId, String entityType, UUID entityId) {
        return auditLogRepository.findAllByLandlordIdAndEntityTypeAndEntityIdOrderByCreatedAtDesc(
                landlordId, entityType, entityId);
    }
}
