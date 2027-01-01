package com.sbh.property;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MeterRepository extends JpaRepository<Meter, UUID> {
    List<Meter> findAllByBoardingHouseIdAndLandlordIdOrderByCreatedAtDesc(UUID boardingHouseId, UUID landlordId);
    Optional<Meter> findByIdAndLandlordId(UUID id, UUID landlordId);
    boolean existsByBoardingHouseIdAndMeterTypeAndSerialNumberIgnoreCase(
            UUID boardingHouseId, String meterType, String serialNumber);
}
