package com.sbh.payment;

import com.sbh.contract.ContractQueryFacade;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dịch vụ Thanh toán & Ví tiền thừa (module Payment).
 */
@Service
public class PaymentService {

    private final PaymentTransactionRepository txRepository;
    private final PaymentAllocationRepository allocationRepository;
    private final CreditLedgerEntryRepository creditLedgerRepository;
    private final ContractQueryFacade contractQueryFacade;

    public PaymentService(
            PaymentTransactionRepository txRepository,
            PaymentAllocationRepository allocationRepository,
            CreditLedgerEntryRepository creditLedgerRepository,
            ContractQueryFacade contractQueryFacade) {
        this.txRepository = txRepository;
        this.allocationRepository = allocationRepository;
        this.creditLedgerRepository = creditLedgerRepository;
        this.contractQueryFacade = contractQueryFacade;
    }

    @Transactional
    public PaymentTransaction createVerifiedTransaction(
            UUID landlordId,
            UUID tenantAccountId,
            boolean demo,
            String paymentMethod,
            String provider,
            String destinationBankAccount,
            String externalTxId,
            BigDecimal amount,
            String transferContent,
            UUID verifiedBy) {
        return txRepository.save(new PaymentTransaction(
                UUID.randomUUID(),
                landlordId,
                tenantAccountId,
                demo,
                paymentMethod,
                provider,
                destinationBankAccount,
                externalTxId,
                amount,
                transferContent,
                verifiedBy));
    }

    @Transactional
    public PaymentAllocation saveAllocation(PaymentAllocation allocation) {
        return allocationRepository.save(allocation);
    }

    @Transactional
    public PaymentTransaction saveTransaction(PaymentTransaction tx) {
        return txRepository.save(tx);
    }

    @Transactional
    public CreditLedgerEntry recordCreditEntry(
            UUID landlordId,
            UUID tenantAccountId,
            boolean demo,
            String entryType,
            BigDecimal signedAmount,
            UUID relatedInvoiceId,
            UUID relatedAdjustmentId,
            UUID relatedPaymentTxId,
            String idempotencyKey,
            String reason,
            UUID actorId) {
        BigDecimal balanceAfter = contractQueryFacade.adjustTenantCreditBalance(landlordId, tenantAccountId, signedAmount);
        return creditLedgerRepository.save(new CreditLedgerEntry(
                UUID.randomUUID(),
                landlordId,
                tenantAccountId,
                demo,
                entryType,
                signedAmount,
                balanceAfter,
                relatedInvoiceId,
                relatedAdjustmentId,
                relatedPaymentTxId,
                idempotencyKey,
                reason,
                actorId));
    }

    @Transactional(readOnly = true)
    public List<CreditLedgerEntry> listCreditLedger(UUID landlordId, UUID tenantAccountId) {
        return creditLedgerRepository.findAllByTenantAccountIdAndLandlordIdOrderByCreatedAtAsc(tenantAccountId, landlordId);
    }
}
