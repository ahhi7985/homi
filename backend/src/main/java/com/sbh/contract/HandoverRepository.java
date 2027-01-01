package com.sbh.contract;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HandoverRepository extends JpaRepository<Handover, UUID> {
    List<Handover> findAllByContractIdAndLandlordIdOrderByOccurredAtAsc(UUID contractId, UUID landlordId);
}
