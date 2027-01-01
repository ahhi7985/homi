package com.sbh.contract;

import com.sbh.property.PropertyOwnershipFacade;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Dịch vụ nghiệp vụ cốt lõi của module Contract:
 * - Tạo hồ sơ Người thuê (tự động mã hóa CCCD bằng AES-256-GCM) và Tài khoản tài chính.
 * - Tạo Hợp đồng nháp (DRAFT), ghi biên bản bàn giao và ghi sổ cái tiền cọc bất biến.
 */
@Service
public class ContractService {

    public static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final TenantRepository tenantRepository;
    private final TenantAccountRepository tenantAccountRepository;
    private final ContractRepository contractRepository;
    private final HandoverRepository handoverRepository;
    private final DepositTransactionRepository depositTransactionRepository;
    private final NationalIdCryptoService nationalIdCryptoService;
    private final PropertyOwnershipFacade propertyOwnershipFacade;

    public ContractService(
            TenantRepository tenantRepository,
            TenantAccountRepository tenantAccountRepository,
            ContractRepository contractRepository,
            HandoverRepository handoverRepository,
            DepositTransactionRepository depositTransactionRepository,
            NationalIdCryptoService nationalIdCryptoService,
            PropertyOwnershipFacade propertyOwnershipFacade) {
        this.tenantRepository = tenantRepository;
        this.tenantAccountRepository = tenantAccountRepository;
        this.contractRepository = contractRepository;
        this.handoverRepository = handoverRepository;
        this.depositTransactionRepository = depositTransactionRepository;
        this.nationalIdCryptoService = nationalIdCryptoService;
        this.propertyOwnershipFacade = propertyOwnershipFacade;
    }

    @Transactional
    public TenantAccountView createTenant(UUID actorUserId, CreateTenantCommand cmd) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        NationalIdCryptoService.EncryptedEnvelope encrypted =
                (cmd.nationalId() != null && !cmd.nationalId().isBlank())
                        ? nationalIdCryptoService.encrypt(cmd.nationalId())
                        : null;

        Tenant tenant = tenantRepository.save(new Tenant(
                UUID.randomUUID(),
                landlord.landlordId(),
                cmd.linkedUserId(),
                landlord.isDemo(),
                cmd.fullName().trim(),
                cmd.phone() == null ? null : cmd.phone().trim(),
                encrypted));

        TenantAccount account = tenantAccountRepository.save(new TenantAccount(
                UUID.randomUUID(),
                landlord.landlordId(),
                tenant.getId(),
                landlord.isDemo()));

        return new TenantAccountView(
                tenant.getId(),
                account.getId(),
                tenant.getFullName(),
                tenant.getPhone(),
                account.getCachedCreditBalance());
    }

    @Transactional(readOnly = true)
    public List<TenantAccountView> listTenants(UUID actorUserId) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        return tenantRepository.findAllByLandlordIdOrderByCreatedAtDesc(landlord.landlordId()).stream()
                .map(t -> {
                    TenantAccount acc = tenantAccountRepository
                            .findByLandlordIdAndPrimaryTenantId(landlord.landlordId(), t.getId())
                            .orElseThrow();
                    return new TenantAccountView(
                            t.getId(), acc.getId(), t.getFullName(), t.getPhone(), acc.getCachedCreditBalance());
                })
                .toList();
    }

    @Transactional
    public Contract createDraftContract(UUID actorUserId, CreateContractCommand cmd) {
        PropertyOwnershipFacade.OwnedRoom room = propertyOwnershipFacade.requireOwnedRoom(actorUserId, cmd.roomId());
        TenantAccount account = tenantAccountRepository
                .findByIdAndLandlordId(cmd.tenantAccountId(), room.landlordId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant account not found"));

        if (cmd.endDate().isBefore(cmd.startDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "endDate must not be before startDate");
        }
        String code = (cmd.contractCode() != null && !cmd.contractCode().isBlank())
                ? cmd.contractCode().trim()
                : "HD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        return contractRepository.save(new Contract(
                UUID.randomUUID(),
                room.landlordId(),
                room.boardingHouseId(),
                room.roomId(),
                account.getId(),
                room.isDemo(),
                null,
                code,
                cmd.startDate(),
                cmd.endDate(),
                cmd.agreedMonthlyRent(),
                cmd.agreedDepositAmount(),
                cmd.prorationMethod(),
                cmd.occupancyCategory()));
    }

    @Transactional(readOnly = true)
    public List<Contract> listContracts(UUID actorUserId, UUID boardingHouseId) {
        PropertyOwnershipFacade.OwnedBoardingHouse bh =
                propertyOwnershipFacade.requireOwnedBoardingHouse(actorUserId, boardingHouseId);
        return contractRepository.findAllByBoardingHouseIdAndLandlordIdOrderByCreatedAtDesc(
                bh.boardingHouseId(), bh.landlordId());
    }

    @Transactional
    public Contract lockContract(UUID landlordId, UUID contractId) {
        return contractRepository.findByIdAndLandlordIdForUpdate(contractId, landlordId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Contract not found"));
    }

    @Transactional
    public Contract saveContract(Contract contract) {
        return contractRepository.save(contract);
    }

    @Transactional
    public Handover recordHandover(
            UUID landlordId,
            UUID boardingHouseId,
            UUID roomId,
            UUID contractId,
            String handoverType,
            OffsetDateTime occurredAt,
            String checklistJson,
            String notes,
            UUID actorUserId) {
        LocalDate localDate = occurredAt.atZoneSameInstant(VN_ZONE).toLocalDate();
        return handoverRepository.save(new Handover(
                UUID.randomUUID(),
                landlordId,
                boardingHouseId,
                roomId,
                contractId,
                handoverType,
                occurredAt,
                localDate,
                checklistJson,
                notes,
                actorUserId));
    }

    @Transactional
    public DepositTransaction appendDepositTransaction(
            Contract contract,
            String txType,
            BigDecimal signedAmount,
            String idempotencyKey,
            String description,
            UUID actorUserId) {
        BigDecimal newBalance = contract.getCachedDepositHeld().add(signedAmount);
        if (newBalance.compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Deposit balance cannot become negative");
        }
        contract.setCachedDepositHeld(newBalance);
        contractRepository.save(contract);
        return depositTransactionRepository.save(new DepositTransaction(
                UUID.randomUUID(),
                contract.getLandlordId(),
                contract.getId(),
                txType,
                signedAmount,
                newBalance,
                idempotencyKey,
                description,
                actorUserId));
    }

    @Transactional(readOnly = true)
    public List<DepositTransaction> listDeposits(UUID actorUserId, UUID contractId) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        contractRepository.findByIdAndLandlordId(contractId, landlord.landlordId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Contract not found"));
        return depositTransactionRepository.findAllByContractIdAndLandlordIdOrderByCreatedAtAsc(
                contractId, landlord.landlordId());
    }

    public record CreateTenantCommand(String fullName, String phone, String nationalId, UUID linkedUserId) {
    }

    public record TenantAccountView(
            UUID tenantId, UUID tenantAccountId, String fullName, String phone, BigDecimal cachedCreditBalance) {
    }

    public record CreateContractCommand(
            UUID roomId,
            UUID tenantAccountId,
            String contractCode,
            LocalDate startDate,
            LocalDate endDate,
            BigDecimal agreedMonthlyRent,
            BigDecimal agreedDepositAmount,
            String prorationMethod,
            String occupancyCategory) {
    }
}
