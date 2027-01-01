package com.sbh.billing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {
    Optional<Invoice> findByIdAndLandlordId(UUID id, UUID landlordId);
    List<Invoice> findAllByBoardingHouseIdAndLandlordIdOrderByBillingPeriodDesc(UUID boardingHouseId, UUID landlordId);
}
