package com.sbh.metering;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MeterInstallationRepository extends JpaRepository<MeterInstallation, UUID> {
    Optional<MeterInstallation> findByIdAndLandlordId(UUID id, UUID landlordId);
    List<MeterInstallation> findAllByRoomIdAndLandlordIdOrderByInstalledAtDesc(UUID roomId, UUID landlordId);
}
