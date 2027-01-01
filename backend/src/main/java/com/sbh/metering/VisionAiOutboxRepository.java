package com.sbh.metering;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VisionAiOutboxRepository extends JpaRepository<VisionAiOutbox, UUID> {
    Optional<VisionAiOutbox> findByMeterReadingId(UUID meterReadingId);
}
