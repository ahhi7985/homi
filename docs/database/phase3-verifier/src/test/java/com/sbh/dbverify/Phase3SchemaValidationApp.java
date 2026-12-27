package com.sbh.dbverify;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Minimal Spring Boot 4.1.3 + Hibernate 7.4.15.Final validation application
 * mapping all 43 physical tables from V1__init_schema.sql so that
 * spring.jpa.hibernate.ddl-auto=validate proves 100% JPA/PostgreSQL 16 compatibility.
 */
@SpringBootApplication
public class Phase3SchemaValidationApp {

    @Entity @Table(name = "users")
    static class UserEntity {
        @Id UUID id;
        @Column(nullable = false, length = 150) String loginIdentifier;
        @Column(nullable = false, length = 255) String passwordHash;
        @Column(nullable = false, length = 20) String systemRole;
        @Column(nullable = false, length = 20) String status;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false) short failedLoginAttempts;
        Instant lockedUntil;
        @Column(nullable = false) Instant createdAt;
        @Column(nullable = false) Instant updatedAt;
    }

    @Entity @Table(name = "refresh_token_families")
    static class RefreshTokenFamilyEntity {
        @Id UUID id;
        @Column(nullable = false) UUID userId;
        @Column(nullable = false, length = 32) String familyStatus;
        @Column(length = 255) String deviceFingerprint;
        Instant revokedAt;
        @Column(length = 64) String revokeReason;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "refresh_tokens")
    static class RefreshTokenEntity {
        @Id UUID id;
        @Column(nullable = false) UUID familyId;
        @Column(nullable = false) UUID userId;
        @JdbcTypeCode(SqlTypes.CHAR) @Column(name = "token_sha256", nullable = false, length = 64) String tokenSha256;
        UUID parentTokenId;
        Instant usedAt;
        @Column(nullable = false) Instant expiresAt;
        Instant revokedAt;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "landlords")
    static class LandlordEntity {
        @Id UUID id;
        @Column(nullable = false) UUID userId;
        @Column(nullable = false, length = 150) String displayName;
        @Column(length = 200) String legalName;
        @Column(length = 32) String taxCode;
        @Column(nullable = false, length = 30) String contactPhone;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false) Instant createdAt;
        @Column(nullable = false) Instant updatedAt;
    }

    @Entity @Table(name = "boarding_houses")
    static class BoardingHouseEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false, length = 32) String code;
        @Column(nullable = false, length = 150) String name;
        @Column(nullable = false, columnDefinition = "text") String addressLine;
        @Column(length = 100) String ward;
        @Column(length = 100) String district;
        @Column(length = 100) String provinceCity;
        @Column(nullable = false) short billingDay;
        @Column(nullable = false) short dueDayOffset;
        @Column(nullable = false, length = 32) String prorationMethod;
        @Column(nullable = false, length = 32) String roundingMode;
        @Column(nullable = false, precision = 4, scale = 3) BigDecimal aiConfidenceThreshold;
        @Column(nullable = false, precision = 4, scale = 2) BigDecimal anomalyMultiplier;
        @Column(nullable = false) boolean autoApproveLandlordReadings;
        @Column(length = 30) String emergencyContactPhone;
        @Column(nullable = false, length = 20) String status;
        @Column(nullable = false) Instant createdAt;
        @Column(nullable = false) Instant updatedAt;
    }

    @Entity @Table(name = "rooms")
    static class RoomEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID boardingHouseId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false, length = 32) String code;
        @Column(length = 32) String floorLabel;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal baseMonthlyRent;
        @Column(nullable = false) short maxOccupants;
        @Column(nullable = false, length = 20) String status;
        @Version @Column(nullable = false) long version;
        @Column(nullable = false) Instant createdAt;
        @Column(nullable = false) Instant updatedAt;
    }

    @Entity @Table(name = "meters")
    static class MeterEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID boardingHouseId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false, length = 20) String meterType;
        @Column(nullable = false, length = 64) String serialNumber;
        @Column(nullable = false) short maxDigits;
        @Column(nullable = false, length = 20) String status;
        @Column(columnDefinition = "text") String notes;
        @Column(nullable = false) Instant createdAt;
        @Column(nullable = false) Instant updatedAt;
    }

    @Entity @Table(name = "image_metadata")
    static class ImageMetadataEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false, length = 100) String bucketName;
        @Column(nullable = false, length = 512) String imageKey;
        @JdbcTypeCode(SqlTypes.CHAR) @Column(name = "image_sha256", length = 64) String imageSha256;
        @Column(nullable = false, length = 100) String contentType;
        Long fileSizeBytes;
        @Column(nullable = false, length = 20) String storageStatus;
        @Column(nullable = false, length = 20) String imageVariant;
        UUID parentOriginalImageId;
        @Column(nullable = false) Instant uploadLeaseExpiresAt;
        @Column(length = 64) String cleanupClaimedBy;
        Instant cleanupClaimedAt;
        Instant committedAt;
        Instant deletedAt;
        @Column(nullable = false) UUID uploadedBy;
        @Column(nullable = false) Instant uploadedAt;
    }

    @Entity @Table(name = "tenants")
    static class TenantEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        UUID userId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false, length = 150) String fullName;
        @Column(length = 30) String phone;
        byte[] nationalIdCiphertext;
        byte[] nationalIdIv;
        Short nationalIdKeyVersion;
        @Column(length = 24) String nationalIdAlgVersion;
        Short nationalIdFormatVersion;
        @Column(length = 32) String privacyNoticeVersion;
        Instant consentedAt;
        Instant pseudonymizedAt;
        @Column(nullable = false) Instant createdAt;
        @Column(nullable = false) Instant updatedAt;
    }

    @Entity @Table(name = "tenant_accounts")
    static class TenantAccountEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID primaryTenantId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal cachedCreditBalance;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal reservedCreditBalance;
        @Column(nullable = false, length = 20) String status;
        @Version @Column(nullable = false) long version;
        @Column(nullable = false) Instant createdAt;
        @Column(nullable = false) Instant updatedAt;
    }

    @Entity @Table(name = "contracts")
    static class ContractEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID boardingHouseId;
        @Column(nullable = false) UUID roomId;
        @Column(nullable = false) UUID tenantAccountId;
        @Column(nullable = false) boolean isDemo;
        UUID previousContractId;
        @Column(nullable = false, length = 40) String contractCode;
        @Column(nullable = false) LocalDate startDate;
        @Column(nullable = false) LocalDate endDate;
        Instant actualMoveInAt;
        Instant actualMoveOutAt;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal agreedMonthlyRent;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal agreedDepositAmount;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal cachedDepositHeld;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal reservedDepositRefund;
        @Column(nullable = false, length = 32) String prorationMethod;
        @Column(nullable = false, length = 32) String occupancyCategory;
        @Column(nullable = false, length = 40) String electricitySupplyContractType;
        @Column(nullable = false, length = 40) String quotaEligibilityStatus;
        @Column(nullable = false) short earlyTerminationNoticeDays;
        @Column(nullable = false, length = 20) String status;
        Instant moveInHandoverCompletedAt;
        Instant moveOutHandoverCompletedAt;
        @Column(columnDefinition = "text") String terminationReason;
        @Version @Column(nullable = false) long version;
        @Column(nullable = false) Instant createdAt;
        @Column(nullable = false) Instant updatedAt;
    }

    @Entity @Table(name = "contract_service_fees")
    static class ContractServiceFeeEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID contractId;
        @Column(nullable = false, length = 32) String feeCode;
        @Column(nullable = false, length = 120) String feeName;
        @Column(nullable = false, length = 24) String pricingBasis;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal unitAmount;
        @Column(nullable = false) boolean isProrated;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "contract_occupants")
    static class ContractOccupantEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID contractId;
        @Column(nullable = false) UUID tenantId;
        @Column(nullable = false, length = 24) String occupantRole;
        @Column(nullable = false, length = 32) String residencyStatus;
        Instant residencyVerifiedAt;
        Instant declaredToSupplierAt;
        @Column(length = 120) String electricitySupplierDeclarationReference;
        @Column(nullable = false) boolean isQuotaEligible;
        LocalDate movedInDate;
        LocalDate movedOutDate;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "handovers")
    static class HandoverEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID boardingHouseId;
        @Column(nullable = false) UUID roomId;
        @Column(nullable = false) UUID contractId;
        @Column(nullable = false, length = 20) String handoverType;
        @Column(nullable = false) Instant occurredAt;
        @Column(nullable = false) LocalDate localHandoverDate;
        @JdbcTypeCode(SqlTypes.JSON) @Column(nullable = false, columnDefinition = "jsonb") String checklistJson;
        @Column(columnDefinition = "text") String notes;
        @Column(nullable = false) UUID confirmedBy;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "handover_attachments")
    @jakarta.persistence.IdClass(HandoverAttachmentId.class)
    static class HandoverAttachmentEntity {
        @Id UUID handoverId;
        @Id UUID imageId;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) Instant createdAt;
    }
    static class HandoverAttachmentId implements java.io.Serializable {
        UUID handoverId;
        UUID imageId;
        @Override public boolean equals(Object o) {
            return (this == o) || (o instanceof HandoverAttachmentId x
                    && java.util.Objects.equals(handoverId, x.handoverId)
                    && java.util.Objects.equals(imageId, x.imageId));
        }
        @Override public int hashCode() { return java.util.Objects.hash(handoverId, imageId); }
    }

    @Entity @Table(name = "meter_installations")
    static class MeterInstallationEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID boardingHouseId;
        @Column(nullable = false) UUID roomId;
        @Column(nullable = false) UUID meterId;
        @Column(nullable = false, length = 20) String meterType;
        @Column(nullable = false) Instant installedAt;
        @Column(nullable = false, precision = 12, scale = 3) BigDecimal initialReading;
        @Column(nullable = false) UUID initialPhotoImageId;
        @Column(columnDefinition = "text") String installReason;
        @Column(nullable = false) UUID installedBy;
        Instant removedAt;
        @Column(length = 16) String finalReadingStatus;
        @Column(precision = 12, scale = 3) BigDecimal finalReading;
        UUID finalPhotoImageId;
        @Column(columnDefinition = "text") String removalReason;
        UUID removedBy;
        @Column(nullable = false, length = 20) String status;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "meter_readings")
    static class MeterReadingEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID boardingHouseId;
        @Column(nullable = false) UUID roomId;
        @Column(nullable = false) UUID meterInstallationId;
        @Column(nullable = false, length = 24) String readingType;
        LocalDate billingPeriod;
        UUID handoverId;
        UUID previousApprovedReadingId;
        @Column(nullable = false, precision = 12, scale = 3) BigDecimal previousReadingSnapshot;
        @Column(precision = 12, scale = 3) BigDecimal aiExtractedValue;
        @Column(precision = 12, scale = 3) BigDecimal effectiveReadingValue;
        @Column(precision = 4, scale = 3) BigDecimal aiConfidence;
        @Column(nullable = false) UUID originalPhotoImageId;
        UUID roiPhotoImageId;
        @JdbcTypeCode(SqlTypes.JSON) @Column(nullable = false, columnDefinition = "jsonb") String anomalyFlags;
        @Column(columnDefinition = "text") String manualOverrideReason;
        @Column(nullable = false, length = 20) String status;
        UUID supersededByReadingId;
        @Column(nullable = false) UUID submittedBy;
        @Column(nullable = false) Instant submittedAt;
        UUID reviewedBy;
        Instant reviewedAt;
    }

    @Entity @Table(name = "vision_ai_outbox")
    static class VisionAiOutboxEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID meterReadingId;
        @Column(nullable = false, length = 100) String idempotencyKey;
        @Column(nullable = false, length = 20) String status;
        @Column(length = 64) String workerClaimId;
        Instant lockedAt;
        Instant leaseExpiresAt;
        @Column(nullable = false) short attemptCount;
        @Column(nullable = false) short maxAttempts;
        @Column(nullable = false) Instant nextAttemptAt;
        @Column(columnDefinition = "text") String lastError;
        @Column(nullable = false) Instant createdAt;
        @Column(nullable = false) Instant updatedAt;
    }

    @Entity @Table(name = "utility_tariffs")
    static class UtilityTariffEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID boardingHouseId;
        @Column(nullable = false, length = 20) String utilityType;
        @Column(nullable = false) int versionNo;
        @Column(nullable = false, length = 40) String pricingMethod;
        @Column(nullable = false, precision = 5, scale = 4) BigDecimal vatRate;
        @Column(length = 120) String legalDecisionRef;
        @Column(nullable = false) LocalDate effectiveFrom;
        LocalDate effectiveTo;
        @Column(nullable = false) UUID createdBy;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "utility_tariff_tiers")
    static class UtilityTariffTierEntity {
        @Id UUID id;
        @Column(nullable = false) UUID tariffId;
        @Column(nullable = false) short tierOrder;
        @Column(nullable = false, precision = 12, scale = 3) BigDecimal fromUnit;
        @Column(precision = 12, scale = 3) BigDecimal toUnit;
        @Column(nullable = false, precision = 15, scale = 2) BigDecimal unitPrice;
    }

    @Entity @Table(name = "master_utility_bills")
    static class MasterUtilityBillEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID boardingHouseId;
        @Column(nullable = false, length = 20) String utilityType;
        @Column(nullable = false, length = 64) String providerCode;
        @Column(nullable = false) LocalDate billingPeriod;
        @Column(nullable = false) LocalDate periodStart;
        @Column(nullable = false) LocalDate periodEnd;
        @Column(nullable = false, precision = 12, scale = 3) BigDecimal totalConsumption;
        @Column(nullable = false, precision = 12, scale = 3) BigDecimal commonAreaConsumption;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal subtotalBeforeVat;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal vatAmount;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal totalAmount;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal allocatedRoomSubtotal;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal allocatedRoomTotal;
        UUID billImageId;
        @Column(nullable = false) UUID recordedBy;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "invoices")
    static class InvoiceEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID boardingHouseId;
        @Column(nullable = false) UUID roomId;
        @Column(nullable = false) UUID contractId;
        @Column(nullable = false) UUID tenantAccountId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false, length = 40) String invoiceNumber;
        @Column(nullable = false, length = 24) String invoiceType;
        UUID moveOutHandoverId;
        @Column(length = 100) String supplementSourceRef;
        @Column(nullable = false) LocalDate billingPeriod;
        @Column(nullable = false) LocalDate periodStart;
        @Column(nullable = false) LocalDate periodEnd;
        @Column(nullable = false) short calendarDaysInMonth;
        @Column(nullable = false) short chargeableDays;
        LocalDate issueDate;
        Instant publishedAt;
        LocalDate dueDate;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal originalGrossTotal;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal postedCreditNotes;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal cashAllocated;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal creditApplied;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal excessCreditedTotal;
        @Column(nullable = false, length = 20) String invoiceStatus;
        @Column(nullable = false, length = 20) String paymentStatus;
        @Column(length = 32) String vietqrReference;
        UUID replacesInvoiceId;
        @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition = "jsonb") String financialSnapshotJson;
        @Version @Column(nullable = false) long version;
        @Column(nullable = false) Instant createdAt;
        @Column(nullable = false) Instant updatedAt;
    }

    @Entity @Table(name = "invoice_lines")
    static class InvoiceLineEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID invoiceId;
        @Column(nullable = false) short lineOrder;
        @Column(nullable = false, length = 36) String lineType;
        @Column(nullable = false, columnDefinition = "text") String description;
        UUID meterInstallationId;
        UUID startReadingId;
        UUID endReadingId;
        UUID tariffId;
        @Column(nullable = false, precision = 12, scale = 3) BigDecimal quantity;
        @Column(nullable = false, precision = 15, scale = 2) BigDecimal unitPriceSnapshot;
        @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition = "jsonb") String tierBreakdownJson;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal lineAmount;
        @Column(columnDefinition = "text") String draftEditReason;
    }

    @Entity @Table(name = "deposit_transactions")
    static class DepositTransactionEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID contractId;
        @Column(nullable = false, length = 36) String txType;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal signedAmount;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal balanceAfter;
        UUID relatedInvoiceId;
        UUID disbursementId;
        UUID evidenceImageId;
        @Column(nullable = false, length = 100) String idempotencyKey;
        @Column(nullable = false, columnDefinition = "text") String description;
        @Column(nullable = false) UUID actorId;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "disputes")
    static class DisputeEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID tenantAccountId;
        UUID targetInvoiceId;
        UUID targetMeterReadingId;
        @Column(nullable = false, length = 24) String disputeTier;
        @Column(nullable = false, length = 20) String status;
        @Column(nullable = false, length = 32) String disputedComponent;
        @Column(nullable = false, columnDefinition = "text") String tenantReason;
        @Column(columnDefinition = "text") String lateJustification;
        @Column(columnDefinition = "text") String landlordDecisionReason;
        @Column(nullable = false) UUID submittedBy;
        @Column(nullable = false) Instant submittedAt;
        UUID reviewedBy;
        Instant resolvedAt;
    }

    @Entity @Table(name = "dispute_attachments")
    @jakarta.persistence.IdClass(DisputeAttachmentId.class)
    static class DisputeAttachmentEntity {
        @Id UUID disputeId;
        @Id UUID imageId;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) Instant createdAt;
    }
    static class DisputeAttachmentId implements java.io.Serializable {
        UUID disputeId;
        UUID imageId;
        @Override public boolean equals(Object o) {
            return (this == o) || (o instanceof DisputeAttachmentId x
                    && java.util.Objects.equals(disputeId, x.disputeId)
                    && java.util.Objects.equals(imageId, x.imageId));
        }
        @Override public int hashCode() { return java.util.Objects.hash(disputeId, imageId); }
    }

    @Entity @Table(name = "invoice_adjustments")
    static class InvoiceAdjustmentEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID tenantAccountId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false) UUID originalInvoiceId;
        UUID relatedDisputeId;
        UUID reversesAdjustmentId;
        @Column(nullable = false, length = 32) String adjustmentCode;
        @Column(nullable = false, length = 20) String adjustmentType;
        @Column(nullable = false, length = 20) String status;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal differenceAmount;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal debitCashAllocated;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal debitCreditApplied;
        @Column(nullable = false, length = 20) String debitPaymentStatus;
        LocalDate debitDueDate;
        @Column(length = 32) String debitVietqrReference;
        UUID evidenceImageId;
        @Column(nullable = false, length = 100) String idempotencyKey;
        @Column(nullable = false, columnDefinition = "text") String reason;
        UUID postedBy;
        Instant postedAt;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "landlord_bank_accounts")
    static class LandlordBankAccountEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        UUID boardingHouseId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false, length = 12) String bankBin;
        @Column(nullable = false, length = 64) String bankName;
        @Column(nullable = false, length = 34) String accountNumber;
        @Column(nullable = false, length = 128) String accountHolderName;
        @Column(nullable = false, length = 20) String primaryProvider;
        @Column(length = 128) String pollingCursor;
        Instant lastPolledAt;
        @Column(nullable = false) boolean isActive;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "incoming_payment_events")
    static class IncomingPaymentEventEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        UUID landlordBankAccountId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false, length = 20) String provider;
        @Column(nullable = false, length = 128) String providerEventId;
        @Column(length = 128) String externalTxId;
        @Column(length = 128) String bankTransactionReference;
        @Column(nullable = false) Instant receivedAt;
        @Column(nullable = false) boolean signatureVerified;
        @JdbcTypeCode(SqlTypes.CHAR) @Column(name = "payload_sha256", nullable = false, length = 64) String payloadSha256;
        @JdbcTypeCode(SqlTypes.JSON) @Column(nullable = false, columnDefinition = "jsonb") String rawPayloadJson;
        @Column(nullable = false, length = 24) String processingStatus;
        @Column(nullable = false) short processingAttempts;
        Instant processedAt;
        UUID canonicalPaymentTransactionId;
        @Column(columnDefinition = "text") String lastError;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "payment_transactions")
    static class PaymentTransactionEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        UUID tenantAccountId;
        UUID landlordBankAccountId;
        UUID sourceEventId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false, length = 28) String paymentMethod;
        @Column(nullable = false, length = 32) String provider;
        @Column(nullable = false, length = 34) String destinationBankAccount;
        @Column(nullable = false, length = 128) String externalTxId;
        @Column(length = 128) String bankTransactionReference;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal amount;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal allocatedTotal;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal overpaymentCreditedTotal;
        @Column(columnDefinition = "text") String transferContent;
        @Column(nullable = false, length = 24) String status;
        @Column(nullable = false) Instant occurredAt;
        UUID verifiedBy;
        @Column(columnDefinition = "text") String reversalReason;
        @Version @Column(nullable = false) long version;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "tenant_payment_reports")
    static class TenantPaymentReportEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID invoiceId;
        @Column(nullable = false) UUID submittedBy;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal reportedAmount;
        @Column(columnDefinition = "text") String transferNote;
        UUID proofImageId;
        @Column(nullable = false, length = 20) String status;
        UUID matchedPaymentTxId;
        UUID reviewedBy;
        @Column(columnDefinition = "text") String reviewNote;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "payment_allocations")
    static class PaymentAllocationEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID tenantAccountId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false) UUID paymentTransactionId;
        UUID invoiceId;
        UUID invoiceAdjustmentId;
        @Column(length = 20) String targetAdjustmentType;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal allocatedAmount;
        @Column(nullable = false, length = 100) String idempotencyKey;
        UUID allocatedBy;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "payment_allocation_reversals")
    static class PaymentAllocationReversalEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false) UUID originalAllocationId;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal reversalAmount;
        @Column(nullable = false, columnDefinition = "text") String reason;
        @Column(nullable = false) UUID actorId;
        @Column(nullable = false, length = 100) String idempotencyKey;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "payment_disbursements")
    static class PaymentDisbursementEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID tenantAccountId;
        UUID contractId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false, length = 200) String destinationAccountReference;
        @Column(nullable = false, length = 32) String payoutType;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal amount;
        @Column(nullable = false, length = 20) String status;
        @Column(nullable = false, length = 100) String idempotencyKey;
        @Column(nullable = false) UUID requestedBy;
        UUID approvedBy;
        Instant approvedAt;
        Instant submittedAt;
        Instant completedAt;
        @Column(length = 128) String externalPayoutReference;
        UUID evidenceImageId;
        @Column(columnDefinition = "text") String failureReason;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "credit_ledger_entries")
    static class CreditLedgerEntryEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID tenantAccountId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false, length = 40) String entryType;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal signedAmount;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal balanceAfter;
        UUID relatedInvoiceId;
        UUID relatedAdjustmentId;
        UUID relatedPaymentTxId;
        UUID disbursementId;
        UUID reversesEntryId;
        @Column(nullable = false, length = 100) String idempotencyKey;
        @Column(nullable = false, columnDefinition = "text") String reason;
        UUID actorId;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "maintenance_requests")
    static class MaintenanceRequestEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID boardingHouseId;
        UUID roomId;
        @Column(nullable = false) UUID contractId;
        @Column(nullable = false) UUID tenantId;
        @Column(nullable = false) boolean isDemo;
        @Column(nullable = false) UUID reportedBy;
        @Column(nullable = false, length = 20) String locationType;
        @Column(nullable = false, length = 24) String category;
        @Column(nullable = false, length = 200) String title;
        @Column(nullable = false, columnDefinition = "text") String description;
        @Column(columnDefinition = "text") String preferredAppointmentNote;
        @Column(nullable = false, length = 16) String reportedPriority;
        @Column(nullable = false, length = 16) String assessedPriority;
        @Column(nullable = false, length = 20) String status;
        @Column(length = 150) String assignedTechnician;
        @Column(columnDefinition = "text") String landlordNote;
        @Column(columnDefinition = "text") String statusReason;
        @Column(nullable = false) Instant reportedAt;
        Instant acknowledgedAt;
        Instant scheduledAt;
        Instant resolvedAt;
        Instant closedAt;
        @Column(nullable = false) Instant updatedAt;
    }

    @Entity @Table(name = "maintenance_work_logs")
    static class MaintenanceWorkLogEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID requestId;
        @Column(nullable = false, length = 24) String logType;
        @Column(length = 20) String fromStatus;
        @Column(length = 20) String toStatus;
        @Column(nullable = false) UUID actorId;
        @Column(nullable = false, columnDefinition = "text") String workDescription;
        Instant startedAt;
        Instant completedAt;
        @Column(columnDefinition = "text") String repairResult;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "maintenance_costs")
    static class MaintenanceCostEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID requestId;
        @Column(nullable = false, length = 32) String costCategory;
        @Column(nullable = false, columnDefinition = "text") String description;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal amount;
        @Column(nullable = false, length = 32) String responsibilityType;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal approvedTenantAmount;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal settledTenantAmount;
        @Column(columnDefinition = "text") String contractualBasisNote;
        UUID evidenceImageId;
        @Column(nullable = false) boolean landlordConfirmedTenantFault;
        UUID landlordApprovedBy;
        Instant landlordApprovedAt;
        Instant tenantNotifiedAt;
        @Column(nullable = false) UUID recordedBy;
        @Column(nullable = false) Instant recordedAt;
    }

    @Entity @Table(name = "maintenance_cost_settlements")
    static class MaintenanceCostSettlementEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID maintenanceCostId;
        @Column(nullable = false, length = 32) String settlementType;
        @Column(nullable = false, precision = 15, scale = 0) BigDecimal amount;
        UUID depositTransactionId;
        UUID invoiceAdjustmentId;
        @Column(length = 20) String targetAdjustmentType;
        UUID reversesSettlementId;
        @Column(nullable = false, length = 120) String approvalReference;
        @Column(nullable = false) UUID actorId;
        @Column(nullable = false, length = 100) String idempotencyKey;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "maintenance_attachments")
    static class MaintenanceAttachmentEntity {
        @Id UUID id;
        @Column(nullable = false) UUID landlordId;
        @Column(nullable = false) UUID requestId;
        UUID workLogId;
        UUID costId;
        @Column(nullable = false) UUID imageId;
        @Column(nullable = false, length = 24) String attachmentStage;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "notifications")
    static class NotificationEntity {
        @Id UUID id;
        @Column(nullable = false) UUID recipientUserId;
        UUID boardingHouseId;
        @Column(nullable = false, length = 32) String category;
        @Column(nullable = false, length = 16) String priority;
        @Column(nullable = false, length = 200) String title;
        @Column(nullable = false, columnDefinition = "text") String message;
        @Column(length = 48) String referenceType;
        UUID referenceId;
        Instant readAt;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "notification_outbox")
    static class NotificationOutboxEntity {
        @Id UUID id;
        @Column(nullable = false) UUID recipientUserId;
        @Column(nullable = false, length = 20) String channel;
        @Column(nullable = false, length = 16) String priority;
        @Column(nullable = false, length = 200) String subject;
        @JdbcTypeCode(SqlTypes.JSON) @Column(nullable = false, columnDefinition = "jsonb") String payloadJson;
        @Column(nullable = false, length = 20) String status;
        @Column(length = 64) String workerClaimId;
        Instant lockedAt;
        Instant leaseExpiresAt;
        @Column(nullable = false) short attemptCount;
        @Column(nullable = false) short maxAttempts;
        @Column(nullable = false) Instant nextAttemptAt;
        @Column(columnDefinition = "text") String lastError;
        @Column(nullable = false) Instant createdAt;
    }

    @Entity @Table(name = "audit_logs")
    static class AuditLogEntity {
        @Id UUID id;
        UUID landlordId;
        UUID boardingHouseId;
        UUID actorId;
        @Column(nullable = false, length = 32) String actorRole;
        @Column(nullable = false, length = 80) String action;
        @Column(nullable = false, length = 64) String entityType;
        @Column(nullable = false) UUID entityId;
        @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition = "jsonb") String oldValueJson;
        @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition = "jsonb") String newValueJson;
        @Column(columnDefinition = "text") String reason;
        @Column(nullable = false, length = 64) String correlationId;
        @Column(nullable = false) Instant createdAt;
    }
}
