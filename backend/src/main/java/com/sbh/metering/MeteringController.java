package com.sbh.metering;

import com.sbh.media.ImageMetadata;
import com.sbh.media.MediaService;
import com.sbh.property.Meter;
import com.sbh.property.MeterService;
import com.sbh.property.PropertyOwnershipFacade;
import com.sbh.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST Controller cho Backend M2: Tải ảnh bằng chứng, Quản lý Đồng hồ, Thay đồng hồ giữa tháng,
 * Nộp chỉ số Vision AI Outbox và Duyệt chỉ số Maker-Checker.
 */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('LANDLORD')")
public class MeteringController {

    private final PropertyOwnershipFacade propertyOwnershipFacade;
    private final MeterService meterService;
    private final MediaService mediaService;
    private final MeteringService meteringService;

    public MeteringController(
            PropertyOwnershipFacade propertyOwnershipFacade,
            MeterService meterService,
            MediaService mediaService,
            MeteringService meteringService) {
        this.propertyOwnershipFacade = propertyOwnershipFacade;
        this.meterService = meterService;
        this.mediaService = mediaService;
        this.meteringService = meteringService;
    }

    @PostMapping("/media/originals")
    @ResponseStatus(HttpStatus.CREATED)
    public ImageMetadata uploadOriginalImage(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UploadImageBody body) {
        UUID userId = CurrentUser.from(jwt).userId();
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(userId);
        byte[] bytes = Base64.getDecoder().decode(body.base64Content());
        return mediaService.commitOriginalImage(landlord.landlordId(), landlord.isDemo(), userId, body.contentType(), bytes);
    }

    @PostMapping("/boarding-houses/{boardingHouseId}/meters")
    @ResponseStatus(HttpStatus.CREATED)
    public Meter registerMeter(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID boardingHouseId,
            @Valid @RequestBody RegisterMeterBody body) {
        return meterService.registerMeter(
                CurrentUser.from(jwt).userId(), boardingHouseId,
                body.meterType(), body.serialNumber(), body.maxDigits(), body.notes());
    }

    @PostMapping("/rooms/{roomId}/meter-installations")
    @ResponseStatus(HttpStatus.CREATED)
    public MeterInstallation installMeter(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID roomId,
            @Valid @RequestBody InstallMeterBody body) {
        return meteringService.installMeter(
                CurrentUser.from(jwt).userId(), roomId, body.meterId(),
                body.initialReading(), body.initialPhotoImageId(), body.installReason(), body.installedAt());
    }

    @PostMapping("/meter-installations/{installationId}/replace")
    @ResponseStatus(HttpStatus.CREATED)
    public MeterInstallation replaceMeter(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID installationId,
            @Valid @RequestBody ReplaceMeterBody body) {
        return meteringService.replaceMeter(
                CurrentUser.from(jwt).userId(), installationId,
                body.finalReadingStatus(), body.finalReading(), body.finalPhotoImageId(), body.removalReason(),
                body.newMeterId(), body.newInitialReading(), body.newInitialPhotoImageId(), body.replacedAt());
    }

    @PostMapping("/meter-readings")
    @ResponseStatus(HttpStatus.CREATED)
    public MeterReading submitReading(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody SubmitReadingBody body) {
        return meteringService.submitPeriodicReading(
                CurrentUser.from(jwt).userId(), body.meterInstallationId(),
                body.billingPeriod(), body.originalPhotoImageId());
    }

    @PostMapping("/meter-readings/{readingId}/process-ai")
    public MeterReading processAi(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID readingId,
            @RequestBody(required = false) ProcessAiBody body) {
        return meteringService.runVisionAiForReading(
                CurrentUser.from(jwt).userId(), readingId,
                body == null ? null : body.simulatedValue(),
                body == null ? null : body.simulatedConfidence());
    }

    @PostMapping("/meter-readings/{readingId}/approve")
    public MeterReading approveReading(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID readingId,
            @RequestBody(required = false) ApproveReadingBody body) {
        return meteringService.approveReading(
                CurrentUser.from(jwt).userId(), readingId,
                body == null ? null : body.approvedValue(),
                body == null ? null : body.manualOverrideReason());
    }

    public record UploadImageBody(@NotBlank String contentType, @NotBlank String base64Content) {}
    public record RegisterMeterBody(@NotBlank String meterType, @NotBlank String serialNumber, Short maxDigits, String notes) {}
    public record InstallMeterBody(@NotNull UUID meterId, @NotNull @DecimalMin("0") BigDecimal initialReading, @NotNull UUID initialPhotoImageId, String installReason, OffsetDateTime installedAt) {}
    public record ReplaceMeterBody(@NotBlank String finalReadingStatus, BigDecimal finalReading, @NotNull UUID finalPhotoImageId, @NotBlank String removalReason, @NotNull UUID newMeterId, @NotNull @DecimalMin("0") BigDecimal newInitialReading, @NotNull UUID newInitialPhotoImageId, OffsetDateTime replacedAt) {}
    public record SubmitReadingBody(@NotNull UUID meterInstallationId, @NotNull LocalDate billingPeriod, @NotNull UUID originalPhotoImageId) {}
    public record ProcessAiBody(BigDecimal simulatedValue, BigDecimal simulatedConfidence) {}
    public record ApproveReadingBody(BigDecimal approvedValue, String manualOverrideReason) {}
}
