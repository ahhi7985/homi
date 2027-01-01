package com.sbh.contract;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ContractRepository extends JpaRepository<Contract, UUID> {
    List<Contract> findAllByBoardingHouseIdAndLandlordIdOrderByCreatedAtDesc(UUID boardingHouseId, UUID landlordId);
    Optional<Contract> findByIdAndLandlordId(UUID id, UUID landlordId);
    Optional<Contract> findByIdAndTenantAccountId(UUID id, UUID tenantAccountId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Contract c WHERE c.id = :id AND c.landlordId = :landlordId")
    Optional<Contract> findByIdAndLandlordIdForUpdate(@Param("id") UUID id, @Param("landlordId") UUID landlordId);
}
