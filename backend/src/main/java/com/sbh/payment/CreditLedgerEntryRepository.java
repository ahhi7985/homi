package com.sbh.payment;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CreditLedgerEntryRepository extends JpaRepository<CreditLedgerEntry, UUID> {
    List<CreditLedgerEntry> findAllByTenantAccountIdAndLandlordIdOrderByCreatedAtAsc(UUID tenantAccountId, UUID landlordId);
}
