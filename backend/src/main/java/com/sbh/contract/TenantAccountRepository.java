package com.sbh.contract;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TenantAccountRepository extends JpaRepository<TenantAccount, UUID> {
    Optional<TenantAccount> findByIdAndLandlordId(UUID id, UUID landlordId);
    Optional<TenantAccount> findByLandlordIdAndPrimaryTenantId(UUID landlordId, UUID primaryTenantId);
}
