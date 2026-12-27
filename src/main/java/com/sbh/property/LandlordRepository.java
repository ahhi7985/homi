package com.sbh.property;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LandlordRepository extends JpaRepository<Landlord, UUID> {
    Optional<Landlord> findByUserId(UUID userId);
}
