package com.sbh.billing;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UtilityTariffTierRepository extends JpaRepository<UtilityTariffTier, UUID> {
    List<UtilityTariffTier> findAllByTariffIdInOrderByTariffIdAscTierOrderAsc(List<UUID> tariffIds);
}
