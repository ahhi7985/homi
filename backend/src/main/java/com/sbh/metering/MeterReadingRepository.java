package com.sbh.metering;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MeterReadingRepository extends JpaRepository<MeterReading, UUID> {
    Optional<MeterReading> findByIdAndLandlordId(UUID id, UUID landlordId);
    Optional<MeterReading> findFirstByMeterInstallationIdAndStatusOrderBySubmittedAtDesc(
            UUID meterInstallationId, String status);
    List<MeterReading> findAllByMeterInstallationIdAndLandlordIdOrderBySubmittedAtDesc(
            UUID meterInstallationId, UUID landlordId);
}
