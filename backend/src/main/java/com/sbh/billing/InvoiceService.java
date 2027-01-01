package com.sbh.billing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Dịch vụ nghiệp vụ Hóa đơn (module Billing):
 * - Tính tiền phòng tỷ lệ theo số ngày thực tế trong tháng (`MonthlyRent / daysInMonth * chargeableDays`).
 * - Phát hành hóa đơn (ISSUED) khóa cứng `financial_snapshot_json` + sinh mã tham chiếu VietQR.
 * - Ghi nhận điều chỉnh CREDIT_NOTE / DEBIT_NOTE mà không bao giờ sửa hóa đơn gốc.
 */
@Service
public class InvoiceService {

    private final InvoiceRepository invoiceRepository;
    private final InvoiceAdjustmentRepository adjustmentRepository;

    public InvoiceService(InvoiceRepository invoiceRepository, InvoiceAdjustmentRepository adjustmentRepository) {
        this.invoiceRepository = invoiceRepository;
        this.adjustmentRepository = adjustmentRepository;
    }

    public static BigDecimal calculateProratedRent(BigDecimal monthlyRent, int calendarDaysInMonth, int chargeableDays) {
        return monthlyRent
                .multiply(BigDecimal.valueOf(chargeableDays))
                .divide(BigDecimal.valueOf(calendarDaysInMonth), 0, RoundingMode.HALF_UP);
    }

    @Transactional
    public Invoice createDraftInvoice(
            UUID landlordId,
            UUID boardingHouseId,
            UUID roomId,
            UUID contractId,
            UUID tenantAccountId,
            boolean demo,
            LocalDate billingPeriod,
            LocalDate periodStart,
            LocalDate periodEnd,
            BigDecimal monthlyRent,
            BigDecimal utilityTotal) {
        LocalDate periodFirst = billingPeriod.withDayOfMonth(1);
        int daysInMonth = periodFirst.lengthOfMonth();
        int chargeableDays = (int) (periodEnd.toEpochDay() - periodStart.toEpochDay() + 1);
        if (chargeableDays < 0 || chargeableDays > daysInMonth) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid chargeable days for billing month");
        }
        BigDecimal proratedRent = calculateProratedRent(monthlyRent, daysInMonth, chargeableDays);
        BigDecimal grossTotal = proratedRent.add(utilityTotal == null ? BigDecimal.ZERO : utilityTotal);
        String invNo = "INV-" + periodFirst.getYear() + String.format("%02d", periodFirst.getMonthValue())
                + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        return invoiceRepository.save(new Invoice(
                UUID.randomUUID(),
                landlordId,
                boardingHouseId,
                roomId,
                contractId,
                tenantAccountId,
                demo,
                invNo,
                periodFirst,
                periodStart,
                periodEnd,
                (short) daysInMonth,
                (short) chargeableDays,
                grossTotal));
    }

    @Transactional
    public Invoice issueInvoice(UUID landlordId, UUID invoiceId, LocalDate dueDate) {
        Invoice inv = invoiceRepository.findByIdAndLandlordId(invoiceId, landlordId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invoice not found"));
        if (!"DRAFT".equals(inv.getInvoiceStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only DRAFT invoices can be issued");
        }
        String qrRef = "SBH" + inv.getId().toString().replace("-", "").substring(0, 12).toUpperCase();
        String snapshot = "{\"invoiceNumber\":\"" + inv.getInvoiceNumber()
                + "\",\"originalGrossTotal\":" + inv.getOriginalGrossTotal()
                + ",\"vietqrReference\":\"" + qrRef + "\"}";
        inv.issue(LocalDate.now(), dueDate != null ? dueDate : LocalDate.now().plusDays(5), qrRef, snapshot);
        return invoiceRepository.save(inv);
    }

    @Transactional
    public Invoice requireOwnedInvoice(UUID landlordId, UUID invoiceId) {
        return invoiceRepository.findByIdAndLandlordId(invoiceId, landlordId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invoice not found"));
    }

    @Transactional
    public Invoice saveInvoice(Invoice invoice) {
        return invoiceRepository.save(invoice);
    }

    @Transactional
    public InvoiceAdjustment saveAdjustment(InvoiceAdjustment adjustment) {
        return adjustmentRepository.save(adjustment);
    }

    @Transactional(readOnly = true)
    public List<Invoice> listInvoices(UUID landlordId, UUID boardingHouseId) {
        return invoiceRepository.findAllByBoardingHouseIdAndLandlordIdOrderByBillingPeriodDesc(boardingHouseId, landlordId);
    }
}
