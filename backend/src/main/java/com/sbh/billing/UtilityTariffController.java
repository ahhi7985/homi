package com.sbh.billing;

import com.sbh.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API cấu hình Biểu giá Điện / Nước cho từng Khu trọ — chỉ dành cho `LANDLORD`.
 */
@RestController
@RequestMapping("/api/v1/boarding-houses/{houseId}/tariffs")
@PreAuthorize("hasRole('LANDLORD')")
public class UtilityTariffController {

    private final UtilityTariffService tariffService;

    public UtilityTariffController(UtilityTariffService tariffService) {
        this.tariffService = tariffService;
    }

    @PostMapping
    public ResponseEntity<TariffResponse> createTariff(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID houseId,
            @Valid @RequestBody CreateTariffRequest req) {
        List<UtilityTariffService.TierInput> tierInputs = req.tiers().stream()
                .map(t -> new UtilityTariffService.TierInput(t.fromUnit(), t.toUnit(), t.unitPrice()))
                .toList();

        UtilityTariffService.TariffWithTiers created = tariffService.createTariffVersion(
                CurrentUser.from(jwt).userId(),
                houseId,
                new UtilityTariffService.CreateTariffCommand(
                        req.utilityType(),
                        req.pricingMethod(),
                        req.vatRate(),
                        req.legalDecisionRef(),
                        req.effectiveFrom(),
                        req.effectiveTo(),
                        tierInputs));
        return ResponseEntity.status(HttpStatus.CREATED).body(TariffResponse.from(created));
    }

    @GetMapping
    public List<TariffResponse> listTariffs(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID houseId) {
        return tariffService.listTariffs(CurrentUser.from(jwt).userId(), houseId).stream()
                .map(TariffResponse::from)
                .toList();
    }

    public record TierRequest(
            @NotNull @DecimalMin("0") BigDecimal fromUnit,
            @DecimalMin("0") BigDecimal toUnit,
            @NotNull @DecimalMin("0") BigDecimal unitPrice) {
    }

    public record CreateTariffRequest(
            @NotNull UtilityTariff.UtilityType utilityType,
            @NotNull UtilityTariff.PricingMethod pricingMethod,
            @DecimalMin("0") @DecimalMax("1") BigDecimal vatRate,
            @Size(max = 120) String legalDecisionRef,
            @NotNull LocalDate effectiveFrom,
            LocalDate effectiveTo,
            @NotEmpty @Valid List<TierRequest> tiers) {
    }

    public record TierResponse(short tierOrder, BigDecimal fromUnit, BigDecimal toUnit, BigDecimal unitPrice) {
        static TierResponse from(UtilityTariffTier t) {
            return new TierResponse(t.getTierOrder(), t.getFromUnit(), t.getToUnit(), t.getUnitPrice());
        }
    }

    public record TariffResponse(
            UUID id,
            UUID boardingHouseId,
            UtilityTariff.UtilityType utilityType,
            int versionNo,
            UtilityTariff.PricingMethod pricingMethod,
            BigDecimal vatRate,
            String legalDecisionRef,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            Instant createdAt,
            List<TierResponse> tiers) {

        static TariffResponse from(UtilityTariffService.TariffWithTiers twt) {
            UtilityTariff t = twt.tariff();
            return new TariffResponse(
                    t.getId(), t.getBoardingHouseId(), t.getUtilityType(), t.getVersionNo(),
                    t.getPricingMethod(), t.getVatRate(), t.getLegalDecisionRef(),
                    t.getEffectiveFrom(), t.getEffectiveTo(), t.getCreatedAt(),
                    twt.tiers().stream().map(TierResponse::from).toList());
        }
    }
}
