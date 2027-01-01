package com.sbh.orchestration;

import com.sbh.audit.AuditService;
import com.sbh.billing.Invoice;
import com.sbh.billing.InvoiceAdjustment;
import com.sbh.billing.InvoiceService;
import com.sbh.contract.ContractQueryFacade;
import com.sbh.dispute.Dispute;
import com.sbh.dispute.DisputeService;
import com.sbh.payment.CreditLedgerEntry;
import com.sbh.payment.PaymentAllocation;
import com.sbh.payment.PaymentService;
import com.sbh.payment.PaymentTransaction;
import com.sbh.property.PropertyOwnershipFacade;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Use-case điều phối tài chính xuyên module (Billing + Payment + Contract + Dispute + Audit):
 * 1. Tạo & Phát hành hóa đơn hàng tháng (tính tiền phòng theo ngày thực tế + khóa snapshot).
 * 2. Ghi nhận thanh toán (hỗ trợ đóng nhiều lần; tiền thừa tự động đổ vào Ví tiền thừa CreditLedger).
 * 3. Phát hành CREDIT_NOTE (giữ nguyên hóa đơn gốc đã PAID, hoàn phần dư vào CreditLedger)
 *    và DEBIT_NOTE (tạo khoản phải thu độc lập).
 */
@Service
public class BillingPaymentUseCase {

    private final PropertyOwnershipFacade propertyOwnershipFacade;
    private final ContractQueryFacade contractQueryFacade;
    private final InvoiceService invoiceService;
    private final PaymentService paymentService;
    private final DisputeService disputeService;
    private final AuditService auditService;

    public BillingPaymentUseCase(
            PropertyOwnershipFacade propertyOwnershipFacade,
            ContractQueryFacade contractQueryFacade,
            InvoiceService invoiceService,
            PaymentService paymentService,
            DisputeService disputeService,
            AuditService auditService) {
        this.propertyOwnershipFacade = propertyOwnershipFacade;
        this.contractQueryFacade = contractQueryFacade;
        this.invoiceService = invoiceService;
        this.paymentService = paymentService;
        this.disputeService = disputeService;
        this.auditService = auditService;
    }

    @Transactional
    public Invoice createAndIssueMonthlyInvoice(
            UUID actorUserId,
            UUID contractId,
            LocalDate billingPeriod,
            LocalDate periodStart,
            LocalDate periodEnd,
            BigDecimal monthlyRent,
            BigDecimal utilityTotal,
            LocalDate dueDate) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        ContractQueryFacade.ActiveContractInfo c =
                contractQueryFacade.requireActiveContractForLandlord(landlord.landlordId(), contractId);

        Invoice draft = invoiceService.createDraftInvoice(
                c.landlordId(), c.boardingHouseId(), c.roomId(), c.contractId(), c.tenantAccountId(),
                c.isDemo(), billingPeriod, periodStart, periodEnd, monthlyRent, utilityTotal);
        Invoice issued = invoiceService.issueInvoice(c.landlordId(), draft.getId(), dueDate);

        auditService.record(
                c.landlordId(), c.boardingHouseId(), actorUserId, "LANDLORD",
                "INVOICE_ISSUED", "INVOICE", issued.getId(),
                null, "{\"invoiceNumber\":\"" + issued.getInvoiceNumber() + "\",\"total\":" + issued.getOriginalGrossTotal() + "}",
                "Phát hành hóa đơn tiền trọ hàng tháng");
        return issued;
    }

    @Transactional
    public PaymentResult recordPaymentForInvoice(
            UUID actorUserId,
            UUID invoiceId,
            BigDecimal amount,
            String externalTxId,
            String transferContent) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        Invoice inv = invoiceService.requireOwnedInvoice(landlord.landlordId(), invoiceId);
        if (!"ISSUED".equals(inv.getInvoiceStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invoice must be ISSUED to accept payment");
        }

        String method = inv.isDemo() ? "DEMO_SIMULATED" : "BANK_TRANSFER_MANUAL";
        String provider = inv.isDemo() ? "DEMO_SANDBOX" : "MANUAL_LANDLORD";
        String extId = (externalTxId != null && !externalTxId.isBlank())
                ? externalTxId
                : "TX-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase();

        PaymentTransaction tx = paymentService.createVerifiedTransaction(
                inv.getLandlordId(), inv.getTenantAccountId(), inv.isDemo(),
                method, provider, "0123456789", extId, amount, transferContent, actorUserId);

        BigDecimal outstanding = inv.getOutstandingBalance();
        BigDecimal toAllocate = amount.min(outstanding);
        BigDecimal overpayment = amount.subtract(toAllocate);

        if (toAllocate.compareTo(BigDecimal.ZERO) > 0) {
            paymentService.saveAllocation(new PaymentAllocation(
                    UUID.randomUUID(), inv.getLandlordId(), inv.getTenantAccountId(), inv.isDemo(),
                    tx.getId(), inv.getId(), toAllocate, "ALLOC-" + tx.getId() + "-" + inv.getId(), actorUserId));
            inv.applyCashAllocation(toAllocate);
            invoiceService.saveInvoice(inv);
        }

        CreditLedgerEntry creditEntry = null;
        if (overpayment.compareTo(BigDecimal.ZERO) > 0) {
            creditEntry = paymentService.recordCreditEntry(
                    inv.getLandlordId(), inv.getTenantAccountId(), inv.isDemo(),
                    "PAYMENT_OVERPAYMENT_CREDIT", overpayment,
                    inv.getId(), null, tx.getId(),
                    "OVERPAY-" + tx.getId(),
                    "Tiền chuyển dư từ giao dịch " + extId + " được chuyển vào ví tiền thừa người thuê",
                    actorUserId);
        }

        tx.recordAllocation(toAllocate, overpayment);
        paymentService.saveTransaction(tx);

        return new PaymentResult(inv, tx, creditEntry);
    }

    @Transactional
    public InvoiceAdjustment postCreditNote(
            UUID actorUserId,
            UUID invoiceId,
            BigDecimal creditAmount,
            String reason) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        Invoice inv = invoiceService.requireOwnedInvoice(landlord.landlordId(), invoiceId);
        if (!"ISSUED".equals(inv.getInvoiceStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only ISSUED invoices can receive a Credit Note");
        }
        if (creditAmount.compareTo(inv.getAdjustedObligation()) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Credit note exceeds adjusted invoice obligation");
        }

        String code = "CN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        InvoiceAdjustment adj = invoiceService.saveAdjustment(new InvoiceAdjustment(
                UUID.randomUUID(), inv.getLandlordId(), inv.getTenantAccountId(), inv.isDemo(),
                inv.getId(), code, "CREDIT_NOTE", creditAmount,
                "CN-IDEM-" + UUID.randomUUID(), reason, actorUserId));

        BigDecimal newObligation = inv.getAdjustedObligation().subtract(creditAmount);
        BigDecimal totalSettled = inv.getCashAllocated().add(inv.getCreditApplied());
        BigDecimal excessToCredit = totalSettled.subtract(newObligation).max(BigDecimal.ZERO);

        inv.applyCreditNote(creditAmount, excessToCredit);
        invoiceService.saveInvoice(inv);

        if (excessToCredit.compareTo(BigDecimal.ZERO) > 0) {
            paymentService.recordCreditEntry(
                    inv.getLandlordId(), inv.getTenantAccountId(), inv.isDemo(),
                    "INVOICE_ADJUSTMENT_CREDIT", excessToCredit,
                    inv.getId(), adj.getId(), null,
                    "ADJ-CR-" + adj.getId(),
                    "Hoàn tiền dư vào ví người thuê sau khi phát hành Credit Note " + code,
                    actorUserId);
        }

        auditService.record(
                inv.getLandlordId(), inv.getBoardingHouseId(), actorUserId, "LANDLORD",
                "CREDIT_NOTE_POSTED", "INVOICE_ADJUSTMENT", adj.getId(),
                null, "{\"creditAmount\":" + creditAmount + ",\"excessCredited\":" + excessToCredit + "}",
                reason);
        return adj;
    }

    @Transactional
    public InvoiceAdjustment postDebitNote(
            UUID actorUserId,
            UUID invoiceId,
            BigDecimal debitAmount,
            String reason) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        Invoice inv = invoiceService.requireOwnedInvoice(landlord.landlordId(), invoiceId);
        String code = "DN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return invoiceService.saveAdjustment(new InvoiceAdjustment(
                UUID.randomUUID(), inv.getLandlordId(), inv.getTenantAccountId(), inv.isDemo(),
                inv.getId(), code, "DEBIT_NOTE", debitAmount,
                "DN-IDEM-" + UUID.randomUUID(), reason, actorUserId));
    }

    @Transactional
    public Dispute submitInvoiceDispute(
            UUID actorUserId,
            UUID invoiceId,
            boolean isLateRequest,
            String disputedComponent,
            String tenantReason,
            String lateJustification) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        Invoice inv = invoiceService.requireOwnedInvoice(landlord.landlordId(), invoiceId);
        return disputeService.submitDispute(
                inv.getLandlordId(), inv.getTenantAccountId(), inv.getId(), null,
                isLateRequest, disputedComponent, tenantReason, lateJustification, actorUserId);
    }

    @Transactional(readOnly = true)
    public List<CreditLedgerEntry> listCreditLedger(UUID actorUserId, UUID tenantAccountId) {
        PropertyOwnershipFacade.OwnedLandlord landlord = propertyOwnershipFacade.requireLandlord(actorUserId);
        return paymentService.listCreditLedger(landlord.landlordId(), tenantAccountId);
    }

    public record PaymentResult(Invoice invoice, PaymentTransaction transaction, CreditLedgerEntry overpaymentCredit) {
    }
}
