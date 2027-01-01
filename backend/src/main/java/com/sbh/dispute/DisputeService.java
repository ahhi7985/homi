package com.sbh.dispute;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Dịch vụ xử lý Khiếu nại (module Dispute).
 */
@Service
public class DisputeService {

    private final DisputeRepository disputeRepository;

    public DisputeService(DisputeRepository disputeRepository) {
        this.disputeRepository = disputeRepository;
    }

    @Transactional
    public Dispute submitDispute(
            UUID landlordId,
            UUID tenantAccountId,
            UUID targetInvoiceId,
            UUID targetMeterReadingId,
            boolean isLateRequest,
            String disputedComponent,
            String tenantReason,
            String lateJustification,
            UUID submittedBy) {
        String tier = isLateRequest ? "EXCEPTIONAL_LATE" : "STANDARD";
        if (isLateRequest && (lateJustification == null || lateJustification.isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "lateJustification is required for EXCEPTIONAL_LATE");
        }
        return disputeRepository.save(new Dispute(
                UUID.randomUUID(),
                landlordId,
                tenantAccountId,
                targetInvoiceId,
                targetMeterReadingId,
                tier,
                disputedComponent,
                tenantReason,
                lateJustification,
                submittedBy));
    }

    @Transactional
    public Dispute resolveDispute(UUID landlordId, UUID disputeId, String decisionStatus, String decisionReason, UUID reviewerId) {
        Dispute dispute = disputeRepository.findByIdAndLandlordId(disputeId, landlordId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Dispute not found"));
        dispute.resolve(decisionStatus, decisionReason, reviewerId);
        return disputeRepository.save(dispute);
    }
}
