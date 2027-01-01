package com.sbh.maintenance;

import com.sbh.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST Controller quản lý Báo hỏng & Sửa chữa phòng / khu vực chung.
 */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('LANDLORD')")
public class MaintenanceController {

    private final MaintenanceService maintenanceService;

    public MaintenanceController(MaintenanceService maintenanceService) {
        this.maintenanceService = maintenanceService;
    }

    @PostMapping("/maintenance-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public MaintenanceService.MaintenanceResponse createRequest(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateRequestBody body) {
        return maintenanceService.createRequest(
                CurrentUser.from(jwt).userId(),
                new MaintenanceService.CreateMaintenanceCommand(
                        body.contractId(),
                        body.locationType(),
                        body.category(),
                        body.title(),
                        body.description(),
                        body.preferredAppointmentNote(),
                        body.reportedPriority()));
    }

    @GetMapping("/boarding-houses/{boardingHouseId}/maintenance-requests")
    public List<MaintenanceRequest> listRequests(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID boardingHouseId) {
        return maintenanceService.listByBoardingHouse(CurrentUser.from(jwt).userId(), boardingHouseId);
    }

    @PatchMapping("/maintenance-requests/{requestId}/status")
    public MaintenanceRequest transitionStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID requestId,
            @Valid @RequestBody TransitionRequestBody body) {
        return maintenanceService.transitionStatus(
                CurrentUser.from(jwt).userId(),
                requestId,
                new MaintenanceService.TransitionCommand(
                        body.targetStatus(), body.reason(), body.assignedTechnician(), body.landlordNote()));
    }

    @PostMapping("/maintenance-requests/{requestId}/costs")
    @ResponseStatus(HttpStatus.CREATED)
    public MaintenanceCost recordCost(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID requestId,
            @Valid @RequestBody RecordCostBody body) {
        return maintenanceService.recordOperationalCost(
                CurrentUser.from(jwt).userId(),
                requestId,
                new MaintenanceService.RecordCostCommand(
                        body.costCategory(), body.description(), body.amount(), body.responsibilityType()));
    }

    @GetMapping("/maintenance-requests/{requestId}/work-logs")
    public List<MaintenanceWorkLog> listWorkLogs(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID requestId) {
        return maintenanceService.listWorkLogs(CurrentUser.from(jwt).userId(), requestId);
    }

    public record CreateRequestBody(
            @NotNull UUID contractId,
            @NotBlank String locationType,
            @NotBlank String category,
            @NotBlank String title,
            @NotBlank String description,
            String preferredAppointmentNote,
            @NotBlank String reportedPriority) {
    }

    public record TransitionRequestBody(
            @NotNull MaintenanceRequest.RequestStatus targetStatus,
            String reason,
            String assignedTechnician,
            String landlordNote) {
    }

    public record RecordCostBody(
            @NotBlank String costCategory,
            @NotBlank String description,
            @NotNull @DecimalMin("0") BigDecimal amount,
            String responsibilityType) {
    }
}
