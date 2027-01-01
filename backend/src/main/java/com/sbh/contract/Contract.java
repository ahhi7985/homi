package com.sbh.contract;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Hợp đồng thuê phòng (bảng `contracts`).
 * Quản lý chặt vòng đời DRAFT -> ACTIVE -> ENDED/TERMINATED, tách biệt ngày ký trên giấy
 * với thời điểm bàn giao ở thực tế (`actual_move_in_at` / `actual_move_out_at`).
 */
@Entity
@Table(name = "contracts")
public class Contract {

    public enum ContractStatus {
        DRAFT,
        ACTIVE,
        ENDED,
        TERMINATED
    }

    @Id
    private UUID id;

    @Column(name = "landlord_id", nullable = false)
    private UUID landlordId;

    @Column(name = "boarding_house_id", nullable = false)
    private UUID boardingHouseId;

    @Column(name = "room_id", nullable = false)
    private UUID roomId;

    @Column(name = "tenant_account_id", nullable = false)
    private UUID tenantAccountId;

    @Column(name = "is_demo", nullable = false)
    private boolean demo;

    @Column(name = "previous_contract_id")
    private UUID previousContractId;

    @Column(name = "contract_code", nullable = false, length = 40)
    private String contractCode;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "actual_move_in_at")
    private OffsetDateTime actualMoveInAt;

    @Column(name = "actual_move_out_at")
    private OffsetDateTime actualMoveOutAt;

    @Column(name = "agreed_monthly_rent", nullable = false, precision = 15, scale = 0)
    private BigDecimal agreedMonthlyRent;

    @Column(name = "agreed_deposit_amount", nullable = false, precision = 15, scale = 0)
    private BigDecimal agreedDepositAmount;

    @Column(name = "cached_deposit_held", nullable = false, precision = 15, scale = 0)
    private BigDecimal cachedDepositHeld;

    @Column(name = "reserved_deposit_refund", nullable = false, precision = 15, scale = 0)
    private BigDecimal reservedDepositRefund;

    @Column(name = "proration_method", nullable = false, length = 32)
    private String prorationMethod;

    @Column(name = "occupancy_category", nullable = false, length = 32)
    private String occupancyCategory;

    @Column(name = "electricity_supply_contract_type", nullable = false, length = 40)
    private String electricitySupplyContractType;

    @Column(name = "quota_eligibility_status", nullable = false, length = 40)
    private String quotaEligibilityStatus;

    @Column(name = "early_termination_notice_days", nullable = false)
    private short earlyTerminationNoticeDays;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ContractStatus status;

    @Column(name = "move_in_handover_completed_at")
    private OffsetDateTime moveInHandoverCompletedAt;

    @Column(name = "move_out_handover_completed_at")
    private OffsetDateTime moveOutHandoverCompletedAt;

    @Column(name = "termination_reason", columnDefinition = "text")
    private String terminationReason;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Contract() {
    }

    public Contract(
            UUID id,
            UUID landlordId,
            UUID boardingHouseId,
            UUID roomId,
            UUID tenantAccountId,
            boolean demo,
            UUID previousContractId,
            String contractCode,
            LocalDate startDate,
            LocalDate endDate,
            BigDecimal agreedMonthlyRent,
            BigDecimal agreedDepositAmount,
            String prorationMethod,
            String occupancyCategory) {
        OffsetDateTime now = OffsetDateTime.now();
        this.id = id;
        this.landlordId = landlordId;
        this.boardingHouseId = boardingHouseId;
        this.roomId = roomId;
        this.tenantAccountId = tenantAccountId;
        this.demo = demo;
        this.previousContractId = previousContractId;
        this.contractCode = contractCode;
        this.startDate = startDate;
        this.endDate = endDate;
        this.agreedMonthlyRent = agreedMonthlyRent;
        this.agreedDepositAmount = agreedDepositAmount;
        this.cachedDepositHeld = BigDecimal.ZERO;
        this.reservedDepositRefund = BigDecimal.ZERO;
        this.prorationMethod = prorationMethod == null ? "ACTUAL_CALENDAR_DAYS" : prorationMethod;
        this.occupancyCategory = occupancyCategory == null ? "UNCONFIGURED" : occupancyCategory;
        this.electricitySupplyContractType = "LANDLORD_MASTER_METER_RESIDENTIAL";
        this.quotaEligibilityStatus = "REQUIRES_LANDLORD_VERIFICATION";
        this.earlyTerminationNoticeDays = 30;
        this.status = ContractStatus.DRAFT;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getLandlordId() { return landlordId; }
    public UUID getBoardingHouseId() { return boardingHouseId; }
    public UUID getRoomId() { return roomId; }
    public UUID getTenantAccountId() { return tenantAccountId; }
    public boolean isDemo() { return demo; }
    public UUID getPreviousContractId() { return previousContractId; }
    public String getContractCode() { return contractCode; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public OffsetDateTime getActualMoveInAt() { return actualMoveInAt; }
    public OffsetDateTime getActualMoveOutAt() { return actualMoveOutAt; }
    public BigDecimal getAgreedMonthlyRent() { return agreedMonthlyRent; }
    public BigDecimal getAgreedDepositAmount() { return agreedDepositAmount; }
    public BigDecimal getCachedDepositHeld() { return cachedDepositHeld; }
    public BigDecimal getReservedDepositRefund() { return reservedDepositRefund; }
    public ContractStatus getStatus() { return status; }
    public String getTerminationReason() { return terminationReason; }

    public void activate(OffsetDateTime moveInAt) {
        this.status = ContractStatus.ACTIVE;
        this.actualMoveInAt = moveInAt;
        this.moveInHandoverCompletedAt = moveInAt;
        this.updatedAt = OffsetDateTime.now();
    }

    public void completeMoveOut(ContractStatus finalStatus, OffsetDateTime moveOutAt, String reason) {
        this.status = finalStatus;
        this.actualMoveOutAt = moveOutAt;
        this.moveOutHandoverCompletedAt = moveOutAt;
        this.terminationReason = reason;
        this.updatedAt = OffsetDateTime.now();
    }

    public void setCachedDepositHeld(BigDecimal cachedDepositHeld) {
        this.cachedDepositHeld = cachedDepositHeld;
        this.updatedAt = OffsetDateTime.now();
    }
}
