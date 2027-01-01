package com.sbh.billing;

import com.sbh.property.PropertyOwnershipFacade;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Service quản lý Biểu giá Điện / Nước phiên bản hóa (module billing):
 * - Kiểm tra quyền sở hữu Khu trọ qua `PropertyOwnershipFacade` (module property).
 * - Tự tăng số phiên bản (v1, v2...) và tự đóng biểu giá mở trước đó (`effectiveTo = newEffectiveFrom`)
 *   khi Chủ trọ tạo phiên bản giá mới áp dụng trong tương lai.
 * - Kiểm tra nghiêm ngặt tính liên tục của các bậc giá (bắt đầu từ 0, không hở bậc, bậc cuối mở).
 */
@Service
public class UtilityTariffService {

    private final PropertyOwnershipFacade ownershipFacade;
    private final UtilityTariffRepository tariffRepository;
    private final UtilityTariffTierRepository tierRepository;

    public UtilityTariffService(
            PropertyOwnershipFacade ownershipFacade,
            UtilityTariffRepository tariffRepository,
            UtilityTariffTierRepository tierRepository) {
        this.ownershipFacade = ownershipFacade;
        this.tariffRepository = tariffRepository;
        this.tierRepository = tierRepository;
    }

    @Transactional
    public TariffWithTiers createTariffVersion(UUID userId, UUID boardingHouseId, CreateTariffCommand cmd) {
        PropertyOwnershipFacade.OwnedBoardingHouse owned =
                ownershipFacade.requireOwnedBoardingHouse(userId, boardingHouseId);

        validateMethodMatchesUtilityType(cmd.utilityType(), cmd.pricingMethod());
        validateTiers(cmd.tiers());

        if (cmd.effectiveTo() != null && !cmd.effectiveTo().isAfter(cmd.effectiveFrom())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "effectiveTo must be after effectiveFrom");
        }

        // Nếu đang có biểu giá mở (effectiveTo == NULL) có ngày bắt đầu sớm hơn phiên bản mới,
        // tự động đóng nó tại `newEffectiveFrom` theo khoảng nửa mở [from, to) để chuyển giá mượt mà.
        tariffRepository
                .findFirstByBoardingHouseIdAndUtilityTypeAndEffectiveToIsNullOrderByEffectiveFromDesc(
                        owned.boardingHouseId(), cmd.utilityType())
                .ifPresent(prev -> {
                    if (cmd.effectiveFrom().isAfter(prev.getEffectiveFrom())) {
                        prev.closeAt(cmd.effectiveFrom());
                        tariffRepository.saveAndFlush(prev);
                    }
                });

        int nextVersion = tariffRepository.findMaxVersionNo(owned.boardingHouseId(), cmd.utilityType()) + 1;
        UtilityTariff tariff = new UtilityTariff(
                UUID.randomUUID(),
                owned.landlordId(),
                owned.boardingHouseId(),
                cmd.utilityType(),
                nextVersion,
                cmd.pricingMethod(),
                cmd.vatRate() != null ? cmd.vatRate() : new BigDecimal("0.0800"),
                (cmd.legalDecisionRef() == null || cmd.legalDecisionRef().isBlank()) ? null : cmd.legalDecisionRef().trim(),
                cmd.effectiveFrom(),
                cmd.effectiveTo(),
                userId,
                Instant.now());

        try {
            tariffRepository.saveAndFlush(tariff);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Effective date range overlaps with an existing tariff version");
        }

        List<UtilityTariffTier> savedTiers = new ArrayList<>();
        for (int i = 0; i < cmd.tiers().size(); i++) {
            TierInput ti = cmd.tiers().get(i);
            UtilityTariffTier tier = new UtilityTariffTier(
                    UUID.randomUUID(),
                    tariff.getId(),
                    (short) (i + 1),
                    ti.fromUnit(),
                    ti.toUnit(),
                    ti.unitPrice());
            savedTiers.add(tierRepository.save(tier));
        }

        return new TariffWithTiers(tariff, savedTiers);
    }

    @Transactional(readOnly = true)
    public List<TariffWithTiers> listTariffs(UUID userId, UUID boardingHouseId) {
        PropertyOwnershipFacade.OwnedBoardingHouse owned =
                ownershipFacade.requireOwnedBoardingHouse(userId, boardingHouseId);

        List<UtilityTariff> tariffs = tariffRepository
                .findAllByBoardingHouseIdAndLandlordIdOrderByUtilityTypeAscVersionNoDesc(
                        owned.boardingHouseId(), owned.landlordId());
        if (tariffs.isEmpty()) {
            return List.of();
        }

        List<UUID> ids = tariffs.stream().map(UtilityTariff::getId).toList();
        Map<UUID, List<UtilityTariffTier>> tiersByTariff = tierRepository
                .findAllByTariffIdInOrderByTariffIdAscTierOrderAsc(ids)
                .stream()
                .collect(Collectors.groupingBy(UtilityTariffTier::getTariffId));

        return tariffs.stream()
                .map(t -> new TariffWithTiers(t, tiersByTariff.getOrDefault(t.getId(), List.of())))
                .toList();
    }

    private void validateMethodMatchesUtilityType(
            UtilityTariff.UtilityType utilityType, UtilityTariff.PricingMethod method) {
        if (utilityType == UtilityTariff.UtilityType.ELECTRICITY
                && (method == UtilityTariff.PricingMethod.WATER_FLAT || method == UtilityTariff.PricingMethod.WATER_TIERED)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Water pricing method cannot be used for ELECTRICITY");
        }
        if (utilityType == UtilityTariff.UtilityType.WATER
                && method == UtilityTariff.PricingMethod.REGULATED_RENTAL_ELECTRICITY) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Regulated electricity method cannot be used for WATER");
        }
    }

    private void validateTiers(List<TierInput> tiers) {
        if (tiers == null || tiers.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one pricing tier is required");
        }
        BigDecimal expectedFrom = BigDecimal.ZERO;
        for (int i = 0; i < tiers.size(); i++) {
            TierInput t = tiers.get(i);
            boolean isLast = (i == tiers.size() - 1);
            if (t.fromUnit().compareTo(expectedFrom) != 0) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Tier " + (i + 1) + " must start at " + expectedFrom);
            }
            if (!isLast && t.toUnit() == null) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Only the final tier may have an open-ended toUnit");
            }
            if (t.toUnit() != null && t.toUnit().compareTo(t.fromUnit()) <= 0) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Tier " + (i + 1) + " toUnit must be greater than fromUnit");
            }
            expectedFrom = t.toUnit();
        }
    }

    public record TierInput(BigDecimal fromUnit, BigDecimal toUnit, BigDecimal unitPrice) {
    }

    public record CreateTariffCommand(
            UtilityTariff.UtilityType utilityType,
            UtilityTariff.PricingMethod pricingMethod,
            BigDecimal vatRate,
            String legalDecisionRef,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            List<TierInput> tiers) {
    }

    public record TariffWithTiers(UtilityTariff tariff, List<UtilityTariffTier> tiers) {
    }
}
