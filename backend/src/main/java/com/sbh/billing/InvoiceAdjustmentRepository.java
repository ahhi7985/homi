package com.sbh.billing;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvoiceAdjustmentRepository extends JpaRepository<InvoiceAdjustment, UUID> {
}
