package com.sbh.maintenance;

import com.sbh.audit.AuditService;
import com.sbh.contract.ContractQueryFacade;
import com.sbh.notification.NotificationService;
import com.sbh.property.PropertyOwnershipFacade;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Dịch vụ nghiệp vụ Báo hỏng & Sửa chữa (Addendum v1.1):
 * - Thực thi máy trạng thái 9 bước chuẩn (MR-05).
 * - Khi ưu tiên là EMERGENCY (ví dụ chập điện): tự động đẩy cảnh báo vào `notification_outbox`
 *   và trả về khuyến cáo an toàn điện khẩn cấp (MR-03).
 * - Ghi chi phí vận hành mà KHÔNG tự động tác động đến hóa đơn hay tiền cọc (MR-08).
 */
@Service
public class MaintenanceService {

    public static final String EMERGENCY_ELECTRICAL_SAFETY_NOTICE =
            "KHẨN CẤP AN TOÀN ĐIỆN: Không chạm vào dây điện hở hoặc thiết bị có dấu hiệu rò điện. "
                    + "Rời khỏi khu vực nguy hiểm, chỉ ngắt cầu dao khi an toàn và gọi ngay 114 / thợ điện khẩn cấp. "
                    + "Gửi yêu cầu trên ứng dụng không thay thế việc gọi cứu hộ khẩn cấp.";

    private static final Map<MaintenanceRequest.RequestStatus, Set<MaintenanceRequest.RequestStatus>> ALLOWED_TRANSITIONS =
            new EnumMap<>(MaintenanceRequest.RequestStatus.class);

    static {
        ALLOWED_TRANSITIONS.put(MaintenanceRequest.RequestStatus.SUBMITTED, Set.of(
                MaintenanceRequest.RequestStatus.ACKNOWLEDGED,
                MaintenanceRequest.RequestStatus.REJECTED,
                MaintenanceRequest.RequestStatus.CANCELLED));
        ALLOWED_TRANSITIONS.put(MaintenanceRequest.RequestStatus.ACKNOWLEDGED, Set.of(
                MaintenanceRequest.RequestStatus.IN_PROGRESS,
                MaintenanceRequest.RequestStatus.WAITING_TENANT));
        ALLOWED_TRANSITIONS.put(MaintenanceRequest.RequestStatus.IN_PROGRESS, Set.of(
                MaintenanceRequest.RequestStatus.WAITING_PARTS,
                MaintenanceRequest.RequestStatus.WAITING_TENANT,
                MaintenanceRequest.RequestStatus.RESOLVED));
        ALLOWED_TRANSITIONS.put(MaintenanceRequest.RequestStatus.WAITING_PARTS, Set.of(
                MaintenanceRequest.RequestStatus.IN_PROGRESS));
        ALLOWED_TRANSITIONS.put(MaintenanceRequest.RequestStatus.WAITING_TENANT, Set.of(
                MaintenanceRequest.RequestStatus.IN_PROGRESS));
        ALLOWED_TRANSITIONS.put(MaintenanceRequest.RequestStatus.RESOLVED, Set.of(
                MaintenanceRequest.RequestStatus.CLOSED,
                MaintenanceRequest.RequestStatus.IN_PROGRESS));
        ALLOWED_TRANSITIONS.put(MaintenanceRequest.RequestStatus.CLOSED, Set.of());
        ALLOWED_TRANSITIONS.put(MaintenanceRequest.RequestStatus.REJECTED, Set.of());
        ALLOWED_TRANSITIONS.put(MaintenanceRequest.RequestStatus.CANCELLED, Set.of());
    }

    private final MaintenanceRequestRepository requestRepository;
    private final MaintenanceWorkLogRepository workLogRepository;
    private final MaintenanceCostRepository costRepository;
    private final PropertyOwnershipFacade propertyOwnershipFacade;
    private final ContractQueryFacade contractQueryFacade;
    private final NotificationService notificationService;
    private final AuditService auditService;

    public MaintenanceService(
            MaintenanceRequestRepository requestRepository,
            MaintenanceWorkLogRepository workLogRepository,
            MaintenanceCostRepository costRepository,
            PropertyOwnershipFacade propertyOwnershipFacade,
            ContractQueryFacade contractQueryFacade,
            NotificationService notificationService,
            AuditService auditService) {
        this.requestRepository = requestRepository;
        this.workLogRepository = workLogRepository;
        this.costRepository = costRepository;
        this.propertyOwnershipFacade = propertyOwnershipFacade;
        this.contractQueryFacade = contractQueryFacade;
        this.notificationService = notificationService;
        this.auditService = auditService;
    }

    @Transactional
    public MaintenanceResponse createRequest(UUID actorUserId, CreateMaintenanceCommand cmd) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        ContractQueryFacade.ActiveContractInfo contract =
                contractQueryFacade.requireActiveContractForLandlord(landlord.landlordId(), cmd.contractId());

        UUID roomId = "COMMON_AREA".equals(cmd.locationType()) ? null : contract.roomId();
        MaintenanceRequest req = requestRepository.save(new MaintenanceRequest(
                UUID.randomUUID(),
                contract.landlordId(),
                contract.boardingHouseId(),
                roomId,
                contract.contractId(),
                contract.primaryTenantId(),
                contract.isDemo(),
                actorUserId,
                cmd.locationType(),
                cmd.category(),
                cmd.title().trim(),
                cmd.description().trim(),
                cmd.preferredAppointmentNote(),
                cmd.reportedPriority()));

        workLogRepository.save(new MaintenanceWorkLog(
                UUID.randomUUID(),
                req.getLandlordId(),
                req.getId(),
                "STATUS_TRANSITION",
                null,
                "SUBMITTED",
                actorUserId,
                "Tạo yêu cầu sửa chữa: " + req.getTitle()));

        boolean isEmergency = "EMERGENCY".equals(req.getReportedPriority());
        notificationService.notifyUser(
                landlord.userId(),
                req.getBoardingHouseId(),
                "MAINTENANCE",
                req.getReportedPriority(),
                (isEmergency ? "[KHẨN CẤP] " : "") + req.getTitle(),
                req.getDescription(),
                "MAINTENANCE_REQUEST",
                req.getId(),
                isEmergency);

        String safetyNotice = isEmergency ? EMERGENCY_ELECTRICAL_SAFETY_NOTICE : null;
        return new MaintenanceResponse(req, safetyNotice);
    }

    @Transactional
    public MaintenanceRequest transitionStatus(UUID actorUserId, UUID requestId, TransitionCommand cmd) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        MaintenanceRequest req = requestRepository.findByIdAndLandlordId(requestId, landlord.landlordId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Maintenance request not found"));

        MaintenanceRequest.RequestStatus previous = req.getStatus();
        Set<MaintenanceRequest.RequestStatus> allowed = ALLOWED_TRANSITIONS.getOrDefault(previous, Set.of());
        if (!allowed.contains(cmd.targetStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid maintenance transition from " + previous + " to " + cmd.targetStatus());
        }
        if ((cmd.targetStatus() == MaintenanceRequest.RequestStatus.REJECTED
                        || cmd.targetStatus() == MaintenanceRequest.RequestStatus.CANCELLED
                        || (previous == MaintenanceRequest.RequestStatus.RESOLVED
                                && cmd.targetStatus() == MaintenanceRequest.RequestStatus.IN_PROGRESS))
                && (cmd.reason() == null || cmd.reason().isBlank())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Reason is required for reject, cancel, or reopen");
        }

        req.transitionTo(cmd.targetStatus(), cmd.reason(), cmd.assignedTechnician(), cmd.landlordNote());
        req = requestRepository.save(req);

        workLogRepository.save(new MaintenanceWorkLog(
                UUID.randomUUID(),
                req.getLandlordId(),
                req.getId(),
                "STATUS_TRANSITION",
                previous.name(),
                cmd.targetStatus().name(),
                actorUserId,
                cmd.reason() != null && !cmd.reason().isBlank()
                        ? cmd.reason()
                        : "Chuyển trạng thái sang " + cmd.targetStatus()));

        auditService.record(
                req.getLandlordId(),
                req.getBoardingHouseId(),
                actorUserId,
                "LANDLORD",
                "MAINTENANCE_STATUS_CHANGED",
                "MAINTENANCE_REQUEST",
                req.getId(),
                "{\"status\":\"" + previous + "\"}",
                "{\"status\":\"" + cmd.targetStatus() + "\"}",
                cmd.reason());

        return req;
    }

    @Transactional
    public MaintenanceCost recordOperationalCost(UUID actorUserId, UUID requestId, RecordCostCommand cmd) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        MaintenanceRequest req = requestRepository.findByIdAndLandlordId(requestId, landlord.landlordId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Maintenance request not found"));

        return costRepository.save(new MaintenanceCost(
                UUID.randomUUID(),
                req.getLandlordId(),
                req.getId(),
                cmd.costCategory(),
                cmd.description().trim(),
                cmd.amount(),
                cmd.responsibilityType(),
                actorUserId));
    }

    @Transactional(readOnly = true)
    public List<MaintenanceRequest> listByBoardingHouse(UUID actorUserId, UUID boardingHouseId) {
        PropertyOwnershipFacade.OwnedBoardingHouse bh =
                propertyOwnershipFacade.requireOwnedBoardingHouse(actorUserId, boardingHouseId);
        return requestRepository.findAllByBoardingHouseIdAndLandlordIdOrderByReportedAtDesc(
                bh.boardingHouseId(), bh.landlordId());
    }

    @Transactional(readOnly = true)
    public List<MaintenanceWorkLog> listWorkLogs(UUID actorUserId, UUID requestId) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        requestRepository.findByIdAndLandlordId(requestId, landlord.landlordId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Maintenance request not found"));
        return workLogRepository.findAllByRequestIdAndLandlordIdOrderByCreatedAtAsc(requestId, landlord.landlordId());
    }

    public record CreateMaintenanceCommand(
            UUID contractId,
            String locationType,
            String category,
            String title,
            String description,
            String preferredAppointmentNote,
            String reportedPriority) {
    }

    public record TransitionCommand(
            MaintenanceRequest.RequestStatus targetStatus,
            String reason,
            String assignedTechnician,
            String landlordNote) {
    }

    public record RecordCostCommand(
            String costCategory,
            String description,
            BigDecimal amount,
            String responsibilityType) {
    }

    public record MaintenanceResponse(MaintenanceRequest request, String emergencySafetyNotice) {
    }
}
