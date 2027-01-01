package com.sbh.contract;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {
    List<Tenant> findAllByLandlordIdOrderByCreatedAtDesc(UUID landlordId);
    Optional<Tenant> findByIdAndLandlordId(UUID id, UUID landlordId);
    Optional<Tenant> findByUserId(UUID userId);
}
