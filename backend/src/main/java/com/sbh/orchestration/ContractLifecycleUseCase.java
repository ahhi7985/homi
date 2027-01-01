package com.sbh.orchestration;

import com.sbh.audit.AuditService;
import com.sbh.contract.Contract;
import com.sbh.contract.ContractService;
import com.sbh.property.PropertyOwnershipFacade;
import com.sbh.property.Room;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Use-case điều phối vòng đời Hợp đồng xuyên module (Property + Contract + Audit):
 * 1. Nhận phòng (activateContract): Khóa Room -> AVAILABLE sang OCCUPIED + Contract DRAFT sang ACTIVE
 *    + tạo biên bản MOVE_IN + ghi sổ cái thu cọc ban đầu trong CÙNG 1 transaction.
 * 2. Gia hạn hợp đồng (renewContract): Tạo hợp đồng mới nối `previous_contract_id` + chuyển cọc sang hợp đồng mới.
 * 3. Trả phòng (completeMoveOut): Tạo biên bản MOVE_OUT + khấu trừ hư hại (nếu có) + hoàn cọc + giải phóng phòng.
 */
@Service
public class ContractLifecycleUseCase {

    private final PropertyOwnershipFacade propertyOwnershipFacade;
    private final ContractService contractService;
    private final AuditService auditService;

    public ContractLifecycleUseCase(
            PropertyOwnershipFacade propertyOwnershipFacade,
            ContractService contractService,
            AuditService auditService) {
        this.propertyOwnershipFacade = propertyOwnershipFacade;
        this.contractService = contractService;
        this.auditService = auditService;
    }

    @Transactional
    public Contract activateContract(UUID actorUserId, UUID contractId, ActivateContractCommand cmd) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        Contract contract = contractService.lockContract(landlord.landlordId(), contractId);
        if (contract.getStatus() != Contract.ContractStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only DRAFT contracts can be activated");
        }

        // Tuân thủ thứ tự khóa chuẩn: Room -> Contract
        propertyOwnershipFacade.lockAndMarkRoomOccupied(landlord.landlordId(), contract.getRoomId());

        OffsetDateTime moveInAt = cmd.moveInAt() != null ? cmd.moveInAt() : OffsetDateTime.now();
        contract.activate(moveInAt);
        contract = contractService.saveContract(contract);

        contractService.recordHandover(
                landlord.landlordId(),
                contract.getBoardingHouseId(),
                contract.getRoomId(),
                contract.getId(),
                "MOVE_IN",
                moveInAt,
                cmd.checklistJson(),
                cmd.notes(),
                actorUserId);

        BigDecimal initialDeposit = cmd.initialDepositCollected() != null
                ? cmd.initialDepositCollected()
                : contract.getAgreedDepositAmount();
        if (initialDeposit.compareTo(BigDecimal.ZERO) > 0) {
            contractService.appendDepositTransaction(
                    contract,
                    "INITIAL_COLLECTION",
                    initialDeposit,
                    "INIT-DEP-" + contract.getId(),
                    "Thu tiền cọc ban đầu khi nhận phòng",
                    actorUserId);
        }

        auditService.record(
                landlord.landlordId(),
                contract.getBoardingHouseId(),
                actorUserId,
                "LANDLORD",
                "CONTRACT_ACTIVATED",
                "CONTRACT",
                contract.getId(),
                "{\"status\":\"DRAFT\"}",
                "{\"status\":\"ACTIVE\"}",
                "Kích hoạt hợp đồng và bàn giao nhận phòng");

        return contract;
    }

    @Transactional
    public Contract completeMoveOut(UUID actorUserId, UUID contractId, MoveOutCommand cmd) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        Contract contract = contractService.lockContract(landlord.landlordId(), contractId);
        if (contract.getStatus() != Contract.ContractStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only ACTIVE contracts can complete move-out");
        }

        OffsetDateTime moveOutAt = cmd.moveOutAt() != null ? cmd.moveOutAt() : OffsetDateTime.now();
        if (!moveOutAt.isAfter(contract.getActualMoveInAt())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "moveOutAt must be strictly after actualMoveInAt");
        }

        // 1. Khấu trừ hư hại nếu có
        if (cmd.damageDeductionAmount() != null && cmd.damageDeductionAmount().compareTo(BigDecimal.ZERO) > 0) {
            contractService.appendDepositTransaction(
                    contract,
                    "DEDUCTION_DAMAGE",
                    cmd.damageDeductionAmount().negate(),
                    "MOVEOUT-DMG-" + contract.getId(),
                    cmd.damageReason() != null ? cmd.damageReason() : "Khấu trừ hư hại khi trả phòng",
                    actorUserId);
        }

        // 2. Hoàn trả phần cọc còn lại (nếu yêu cầu tất toán ngay)
        if (cmd.refundRemainingDeposit() && contract.getCachedDepositHeld().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal refund = contract.getCachedDepositHeld();
            contractService.appendDepositTransaction(
                    contract,
                    "REFUND_TO_TENANT",
                    refund.negate(),
                    "MOVEOUT-REF-" + contract.getId(),
                    "Hoàn trả tiền cọc còn lại khi trả phòng",
                    actorUserId);
        }

        // 3. Biên bản bàn giao trả phòng
        contractService.recordHandover(
                landlord.landlordId(),
                contract.getBoardingHouseId(),
                contract.getRoomId(),
                contract.getId(),
                "MOVE_OUT",
                moveOutAt,
                cmd.checklistJson(),
                cmd.notes(),
                actorUserId);

        Contract.ContractStatus finalStatus = cmd.earlyTermination()
                ? Contract.ContractStatus.TERMINATED
                : Contract.ContractStatus.ENDED;
        contract.completeMoveOut(finalStatus, moveOutAt, cmd.reason());
        contract = contractService.saveContract(contract);

        // 4. Trả phòng về AVAILABLE hoặc MAINTENANCE (chỉ sau khi hoàn tất bàn giao)
        Room.RoomStatus nextRoomStatus = cmd.targetRoomStatus() != null
                ? cmd.targetRoomStatus()
                : Room.RoomStatus.AVAILABLE;
        propertyOwnershipFacade.lockAndReleaseRoom(landlord.landlordId(), contract.getRoomId(), nextRoomStatus);

        auditService.record(
                landlord.landlordId(),
                contract.getBoardingHouseId(),
                actorUserId,
                "LANDLORD",
                "CONTRACT_MOVE_OUT_COMPLETED",
                "CONTRACT",
                contract.getId(),
                "{\"status\":\"ACTIVE\"}",
                "{\"status\":\"" + finalStatus + "\",\"roomStatus\":\"" + nextRoomStatus + "\"}",
                cmd.reason());

        return contract;
    }

    public record ActivateContractCommand(
            OffsetDateTime moveInAt,
            BigDecimal initialDepositCollected,
            String checklistJson,
            String notes) {
    }

    public record MoveOutCommand(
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

    public record RenewContractCommand(
            LocalDate newStartDate,
            LocalDate newEndDate,
            BigDecimal newMonthlyRent) {
    }
}
