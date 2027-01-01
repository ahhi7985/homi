package com.sbh.metering;

import com.sbh.audit.AuditService;
import com.sbh.media.MediaService;
import com.sbh.property.Meter;
import com.sbh.property.MeterService;
import com.sbh.property.PropertyOwnershipFacade;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Dịch vụ nghiệp vụ Đồng hồ & Chốt chỉ số Vision AI (BR-11, BR-12, BR-15):
 * - Lắp đặt đồng hồ mới & Thay đồng hồ giữa tháng (hỗ trợ cả đồng hồ cũ đọc được lẫn hỏng không đọc được).
 * - Ghi nhận ảnh chốt số + đẩy việc vào `vision_ai_outbox`.
 * - Đánh giá bất thường: độ tin cậy AI < 0.95, chỉ số giảm, tiêu thụ bằng 0 -> đưa về PENDING_REVIEW.
 * - Duyệt chỉ số Maker-Checker: bắt buộc lý do nếu chỉnh tay khác kết quả AI.
 */
@Service
public class MeteringService {

    public static final BigDecimal DEFAULT_AI_CONFIDENCE_THRESHOLD = new BigDecimal("0.950");

    private final MeterInstallationRepository installationRepository;
    private final MeterReadingRepository readingRepository;
    private final VisionAiOutboxRepository outboxRepository;
    private final PropertyOwnershipFacade propertyOwnershipFacade;
    private final MeterService meterService;
    private final MediaService mediaService;
    private final VisionAiPort visionAiPort;
    private final AuditService auditService;

    public MeteringService(
            MeterInstallationRepository installationRepository,
            MeterReadingRepository readingRepository,
            VisionAiOutboxRepository outboxRepository,
            PropertyOwnershipFacade propertyOwnershipFacade,
            MeterService meterService,
            MediaService mediaService,
            VisionAiPort visionAiPort,
            AuditService auditService) {
        this.installationRepository = installationRepository;
        this.readingRepository = readingRepository;
        this.outboxRepository = outboxRepository;
        this.propertyOwnershipFacade = propertyOwnershipFacade;
        this.meterService = meterService;
        this.mediaService = mediaService;
        this.visionAiPort = visionAiPort;
        this.auditService = auditService;
    }

    @Transactional
    public MeterInstallation installMeter(
            UUID actorUserId,
            UUID roomId,
            UUID meterId,
            BigDecimal initialReading,
            UUID initialPhotoImageId,
            String installReason,
            OffsetDateTime installedAt) {
        PropertyOwnershipFacade.OwnedRoom room = propertyOwnershipFacade.requireOwnedRoom(actorUserId, roomId);
        Meter meter = meterService.requireOwnedMeter(room.landlordId(), meterId);
        mediaService.requireOwnedImage(room.landlordId(), initialPhotoImageId);

        OffsetDateTime at = installedAt != null ? installedAt : OffsetDateTime.now();
        return installationRepository.save(new MeterInstallation(
                UUID.randomUUID(),
                room.landlordId(),
                room.boardingHouseId(),
                room.roomId(),
                meter.getId(),
                meter.getMeterType(),
                at,
                initialReading,
                initialPhotoImageId,
                installReason,
                actorUserId));
    }

    /**
     * Thay đồng hồ hỏng giữa tháng: đóng bản lắp đặt cũ (READABLE / UNREADABLE) và mở bản lắp đặt mới.
     */
    @Transactional
    public MeterInstallation replaceMeter(
            UUID actorUserId,
            UUID oldInstallationId,
            String finalReadingStatus,
            BigDecimal finalReading,
            UUID finalPhotoImageId,
            String removalReason,
            UUID newMeterId,
            BigDecimal newInitialReading,
            UUID newInitialPhotoImageId,
            OffsetDateTime replacedAt) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        MeterInstallation oldInst = installationRepository.findByIdAndLandlordId(oldInstallationId, landlord.landlordId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Meter installation not found"));
        if (!"ACTIVE".equals(oldInst.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Meter installation is already CLOSED");
        }
        mediaService.requireOwnedImage(landlord.landlordId(), finalPhotoImageId);
        mediaService.requireOwnedImage(landlord.landlordId(), newInitialPhotoImageId);

        OffsetDateTime at = replacedAt != null ? replacedAt : OffsetDateTime.now();
        oldInst.close(at, finalReadingStatus, "READABLE".equals(finalReadingStatus) ? finalReading : null,
                finalPhotoImageId, removalReason, actorUserId);
        installationRepository.saveAndFlush(oldInst);
        meterService.markMeterStatus(landlord.landlordId(), oldInst.getMeterId(), "FAULTY");

        Meter newMeter = meterService.requireOwnedMeter(landlord.landlordId(), newMeterId);
        MeterInstallation newInst = installationRepository.save(new MeterInstallation(
                UUID.randomUUID(),
                oldInst.getLandlordId(),
                oldInst.getBoardingHouseId(),
                oldInst.getRoomId(),
                newMeter.getId(),
                newMeter.getMeterType(),
                at,
                newInitialReading,
                newInitialPhotoImageId,
                "Thay thế đồng hồ cũ: " + removalReason,
                actorUserId));

        auditService.record(
                oldInst.getLandlordId(),
                oldInst.getBoardingHouseId(),
                actorUserId,
                "LANDLORD",
                "METER_REPLACED",
                "METER_INSTALLATION",
                newInst.getId(),
                "{\"oldInstallationId\":\"" + oldInst.getId() + "\"}",
                "{\"newInstallationId\":\"" + newInst.getId() + "\"}",
                removalReason);

        return newInst;
    }

    @Transactional
    public MeterReading submitPeriodicReading(
            UUID actorUserId,
            UUID meterInstallationId,
            LocalDate billingPeriod,
            UUID originalPhotoImageId) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        MeterInstallation inst = installationRepository.findByIdAndLandlordId(meterInstallationId, landlord.landlordId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Meter installation not found"));
        mediaService.requireOwnedImage(landlord.landlordId(), originalPhotoImageId);

        LocalDate normalizedPeriod = billingPeriod.withDayOfMonth(1);
        Optional<MeterReading> prevApproved =
                readingRepository.findFirstByMeterInstallationIdAndStatusOrderBySubmittedAtDesc(inst.getId(), "APPROVED");
        BigDecimal prevSnapshot = prevApproved.map(MeterReading::getEffectiveReadingValue)
                .orElse(inst.getInitialReading());

        MeterReading reading = readingRepository.save(new MeterReading(
                UUID.randomUUID(),
                inst.getLandlordId(),
                inst.getBoardingHouseId(),
                inst.getRoomId(),
                inst.getId(),
                "PERIODIC_MONTHLY",
                normalizedPeriod,
                null,
                prevApproved.map(MeterReading::getId).orElse(null),
                prevSnapshot,
                originalPhotoImageId,
                actorUserId));

        outboxRepository.save(new VisionAiOutbox(UUID.randomUUID(), inst.getLandlordId(), reading.getId()));
        return reading;
    }

    /**
     * Thực thi bước Vision AI đọc chỉ số & kiểm tra bất thường (BR-15).
     */
    @Transactional
    public MeterReading runVisionAiForReading(UUID actorUserId, UUID readingId, BigDecimal overrideSimulatedValue, BigDecimal overrideSimulatedConfidence) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        MeterReading reading = readingRepository.findByIdAndLandlordId(readingId, landlord.landlordId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Meter reading not found"));

        VisionAiPort.VisionExtractionResult ai = (overrideSimulatedValue != null && overrideSimulatedConfidence != null)
                ? new VisionAiPort.VisionExtractionResult(overrideSimulatedValue, overrideSimulatedConfidence)
                : visionAiPort.extractMeterReading(reading.getId(), reading.getPreviousReadingSnapshot());

        List<String> flags = new ArrayList<>();
        if (ai.confidence().compareTo(DEFAULT_AI_CONFIDENCE_THRESHOLD) < 0) {
            flags.add("LOW_CONFIDENCE");
        }
        if (ai.extractedValue().compareTo(reading.getPreviousReadingSnapshot()) < 0) {
            flags.add("NON_MONOTONIC_DECREASE");
        }
        if (ai.extractedValue().compareTo(reading.getPreviousReadingSnapshot()) == 0) {
            flags.add("ZERO_CONSUMPTION");
        }

        String flagsJson = "[" + String.join(",", flags.stream().map(f -> "\"" + f + "\"").toList()) + "]";
        reading.applyAiResult(ai.extractedValue(), ai.confidence(), flagsJson, !flags.isEmpty());
        readingRepository.save(reading);

        outboxRepository.findByMeterReadingId(reading.getId()).ifPresent(job -> {
            job.markCompleted();
            outboxRepository.save(job);
        });
        return reading;
    }

    @Transactional
    public MeterReading approveReading(UUID actorUserId, UUID readingId, BigDecimal approvedValue, String manualOverrideReason) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        MeterReading reading = readingRepository.findByIdAndLandlordId(readingId, landlord.landlordId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Meter reading not found"));

        BigDecimal finalVal = approvedValue != null ? approvedValue : reading.getEffectiveReadingValue();
        if (finalVal == null || finalVal.compareTo(reading.getPreviousReadingSnapshot()) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Approved reading must be >= previous reading");
        }
        if (reading.getAiExtractedValue() != null
                && finalVal.compareTo(reading.getAiExtractedValue()) != 0
                && (manualOverrideReason == null || manualOverrideReason.isBlank())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "manualOverrideReason is required when overriding AI value");
        }

        reading.approve(finalVal, manualOverrideReason, actorUserId);
        reading = readingRepository.save(reading);

        auditService.record(
                reading.getLandlordId(),
                reading.getBoardingHouseId(),
                actorUserId,
                "LANDLORD",
                "METER_READING_APPROVED",
                "METER_READING",
                reading.getId(),
                null,
                "{\"effectiveReadingValue\":" + finalVal + "}",
                manualOverrideReason);

        return reading;
    }
}
