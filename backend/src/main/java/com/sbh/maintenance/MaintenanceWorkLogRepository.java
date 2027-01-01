package com.sbh.maintenance;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MaintenanceWorkLogRepository extends JpaRepository<MaintenanceWorkLog, UUID> {
    List<MaintenanceWorkLog> findAllByRequestIdAndLandlordIdOrderByCreatedAtAsc(UUID requestId, UUID landlordId);
}
