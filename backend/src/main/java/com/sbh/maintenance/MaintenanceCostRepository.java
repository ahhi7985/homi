package com.sbh.maintenance;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MaintenanceCostRepository extends JpaRepository<MaintenanceCost, UUID> {
    List<MaintenanceCost> findAllByRequestIdAndLandlordIdOrderByRecordedAtAsc(UUID requestId, UUID landlordId);
}
