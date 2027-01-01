package com.sbh.orchestration;

import com.sbh.billing.Invoice;
import com.sbh.billing.InvoiceAdjustment;
import com.sbh.dispute.Dispute;
import com.sbh.payment.CreditLedgerEntry;
import com.sbh.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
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
 * REST Controller cho Backend M3: Hóa đơn hàng tháng, Thanh toán VietQR/Chuyển khoản,
 * Credit Note / Debit Note, Khiếu nại và Sổ cái Ví tiền thừa.
 */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('LANDLORD')")
public class BillingPaymentController {

    private final BillingPaymentUseCase useCase;

    public BillingPaymentController(BillingPaymentUseCase useCase) {
        this.useCase = useCase;
    }

    @PostMapping("/invoices/issue-monthly")
    @ResponseStatus(HttpStatus.CREATED)
    public Invoice issueMonthlyInvoice(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody IssueInvoiceBody body) {
        return useCase.createAndIssueMonthlyInvoice(
                CurrentUser.from(jwt).userId(),
                body.contractId(), body.billingPeriod(), body.periodStart(), body.periodEnd(),
                body.monthlyRent(), body.utilityTotal(), body.dueDate());
    }

    @PostMapping("/invoices/{invoiceId}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    public BillingPaymentUseCase.PaymentResult recordPayment(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID invoiceId,
            @Valid @RequestBody RecordPaymentBody body) {
        return useCase.recordPaymentForInvoice(
                CurrentUser.from(jwt).userId(), invoiceId,
                body.amount(), body.externalTxId(), body.transferContent());
    }

    @PostMapping("/invoices/{invoiceId}/credit-notes")
    @ResponseStatus(HttpStatus.CREATED)
    public InvoiceAdjustment postCreditNote(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID invoiceId,
            @Valid @RequestBody AdjustmentBody body) {
        return useCase.postCreditNote(CurrentUser.from(jwt).userId(), invoiceId, body.amount(), body.reason());
    }

    @PostMapping("/invoices/{invoiceId}/debit-notes")
    @ResponseStatus(HttpStatus.CREATED)
    public InvoiceAdjustment postDebitNote(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID invoiceId,
            @Valid @RequestBody AdjustmentBody body) {
        return useCase.postDebitNote(CurrentUser.from(jwt).userId(), invoiceId, body.amount(), body.reason());
    }

    @PostMapping("/invoices/{invoiceId}/disputes")
    @ResponseStatus(HttpStatus.CREATED)
    public Dispute submitDispute(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID invoiceId,
            @Valid @RequestBody DisputeBody body) {
        return useCase.submitInvoiceDispute(
                CurrentUser.from(jwt).userId(), invoiceId,
                body.isLateRequest(), body.disputedComponent(), body.tenantReason(), body.lateJustification());
    }

    @GetMapping("/tenant-accounts/{tenantAccountId}/credit-ledger")
    public List<CreditLedgerEntry> listCreditLedger(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID tenantAccountId) {
        return useCase.listCreditLedger(CurrentUser.from(jwt).userId(), tenantAccountId);
    }

    public record IssueInvoiceBody(
            @NotNull UUID contractId,
            @NotNull LocalDate billingPeriod,
            @NotNull LocalDate periodStart,
            @NotNull LocalDate periodEnd,
            @NotNull @DecimalMin("1") BigDecimal monthlyRent,
            @DecimalMin("0") BigDecimal utilityTotal,
            LocalDate dueDate) {}

    public record RecordPaymentBody(
            @NotNull @DecimalMin("1") BigDecimal amount,
            String externalTxId,
            String transferContent) {}

    public record AdjustmentBody(
            @NotNull @DecimalMin("1") BigDecimal amount,
            @NotBlank String reason) {}

    public record DisputeBody(
            boolean isLateRequest,
            @NotBlank String disputedComponent,
            @NotBlank String tenantReason,
            String lateJustification) {}
}
