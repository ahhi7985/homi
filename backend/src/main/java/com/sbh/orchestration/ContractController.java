package com.sbh.orchestration;

import com.sbh.contract.Contract;
import com.sbh.contract.ContractService;
import com.sbh.contract.DepositTransaction;
import com.sbh.shared.security.CurrentUser;
import com.sbh.property.Room;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST Controller quản lý Người thuê, Hợp đồng (nhận phòng / trả phòng) và Sổ cái tiền cọc.
 */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('LANDLORD')")
public class ContractController {

    private final ContractService contractService;
    private final ContractLifecycleUseCase contractLifecycleUseCase;

    public ContractController(
            ContractService contractService,
            ContractLifecycleUseCase contractLifecycleUseCase) {
        this.contractService = contractService;
        this.contractLifecycleUseCase = contractLifecycleUseCase;
    }

    @PostMapping("/tenants")
    @ResponseStatus(HttpStatus.CREATED)
    public ContractService.TenantAccountView createTenant(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateTenantRequest request) {
        return contractService.createTenant(
                CurrentUser.from(jwt).userId(),
                new ContractService.CreateTenantCommand(
                        request.fullName(), request.phone(), request.nationalId(), request.linkedUserId()));
    }

    @GetMapping("/tenants")
    public List<ContractService.TenantAccountView> listTenants(@AuthenticationPrincipal Jwt jwt) {
        return contractService.listTenants(CurrentUser.from(jwt).userId());
    }

    @PostMapping("/contracts")
    @ResponseStatus(HttpStatus.CREATED)
    public Contract createDraftContract(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateContractRequest request) {
        return contractService.createDraftContract(
                CurrentUser.from(jwt).userId(),
                new ContractService.CreateContractCommand(
                        request.roomId(),
                        request.tenantAccountId(),
                        request.contractCode(),
                        request.startDate(),
                        request.endDate(),
                        request.agreedMonthlyRent(),
                        request.agreedDepositAmount(),
                        request.prorationMethod(),
                        request.occupancyCategory()));
    }

    @GetMapping("/boarding-houses/{boardingHouseId}/contracts")
    public List<Contract> listContracts(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID boardingHouseId) {
        return contractService.listContracts(CurrentUser.from(jwt).userId(), boardingHouseId);
    }

    @PostMapping("/contracts/{contractId}/activate")
    public Contract activateContract(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID contractId,
            @RequestBody(required = false) ActivateRequest request) {
        ActivateRequest req = request == null ? new ActivateRequest(null, null, "{}", null) : request;
        return contractLifecycleUseCase.activateContract(
                CurrentUser.from(jwt).userId(),
                contractId,
                new ContractLifecycleUseCase.ActivateContractCommand(
                        req.moveInAt(), req.initialDepositCollected(), req.checklistJson(), req.notes()));
    }

    @PostMapping("/contracts/{contractId}/move-out")
    public Contract completeMoveOut(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID contractId,
            @RequestBody(required = false) MoveOutRequest request) {
        MoveOutRequest req = request == null
                ? new MoveOutRequest(null, false, BigDecimal.ZERO, null, true, Room.RoomStatus.AVAILABLE, "{}", null, "Kết thúc hợp đồng")
                : request;
        return contractLifecycleUseCase.completeMoveOut(
                CurrentUser.from(jwt).userId(),
                contractId,
                new ContractLifecycleUseCase.MoveOutCommand(
                        req.moveOutAt(),
                        req.earlyTermination(),
                        req.damageDeductionAmount(),
                        req.damageReason(),
                        req.refundRemainingDeposit(),
                        req.targetRoomStatus(),
                        req.checklistJson(),
                        req.notes(),
                        req.reason()));
    }

    @GetMapping("/contracts/{contractId}/deposits")
    public List<DepositTransaction> listDeposits(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID contractId) {
        return contractService.listDeposits(CurrentUser.from(jwt).userId(), contractId);
    }

    public record CreateTenantRequest(
            @NotBlank String fullName,
            String phone,
            String nationalId,
            UUID linkedUserId) {
    }

    public record CreateContractRequest(
            @NotNull UUID roomId,
            @NotNull UUID tenantAccountId,
            String contractCode,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            @NotNull @DecimalMin("1") BigDecimal agreedMonthlyRent,
            @NotNull @DecimalMin("0") BigDecimal agreedDepositAmount,
            String prorationMethod,
            String occupancyCategory) {
    }

    public record ActivateRequest(
            OffsetDateTime moveInAt,
            BigDecimal initialDepositCollected,
            String checklistJson,
            String notes) {
    }

    public record MoveOutRequest(
            OffsetDateTime moveOutAt,
            boolean earlyTermination,
            BigDecimal damageDeductionAmount,
            String damageReason,
            boolean refundRemainingDeposit,
            Room.RoomStatus targetRoomStatus,
            String checklistJson,
            String notes,
            String reason) {
    }
}
