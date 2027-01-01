package com.sbh.contract;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepositTransactionRepository extends JpaRepository<DepositTransaction, UUID> {
    List<DepositTransaction> findAllByContractIdAndLandlordIdOrderByCreatedAtAsc(UUID contractId, UUID landlordId);
}
