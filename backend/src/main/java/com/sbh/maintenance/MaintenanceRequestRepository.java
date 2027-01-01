package com.sbh.maintenance;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MaintenanceRequestRepository extends JpaRepository<MaintenanceRequest, UUID> {
    List<MaintenanceRequest> findAllByBoardingHouseIdAndLandlordIdOrderByReportedAtDesc(
            UUID boardingHouseId, UUID landlordId);
    Optional<MaintenanceRequest> findByIdAndLandlordId(UUID id, UUID landlordId);
}
