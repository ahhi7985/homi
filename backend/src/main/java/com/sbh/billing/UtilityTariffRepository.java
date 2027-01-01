package com.sbh.billing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UtilityTariffRepository extends JpaRepository<UtilityTariff, UUID> {

    List<UtilityTariff> findAllByBoardingHouseIdAndLandlordIdOrderByUtilityTypeAscVersionNoDesc(
            UUID boardingHouseId, UUID landlordId);

    @Query("""
            SELECT COALESCE(MAX(t.versionNo), 0)
            FROM UtilityTariff t
            WHERE t.boardingHouseId = :boardingHouseId AND t.utilityType = :utilityType
            """)
    int findMaxVersionNo(UUID boardingHouseId, UtilityTariff.UtilityType utilityType);

    Optional<UtilityTariff> findFirstByBoardingHouseIdAndUtilityTypeAndEffectiveToIsNullOrderByEffectiveFromDesc(
            UUID boardingHouseId, UtilityTariff.UtilityType utilityType);
}
