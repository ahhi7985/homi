package com.sbh.contract;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Cổng truy vấn công khai của module Contract (dùng cho module Maintenance, Billing...).
 * Giúp kiểm tra người thuê hoặc chủ trọ có hợp đồng hợp lệ mà không truy cập trực tiếp Repository.
 */
@Service
public class ContractQueryFacade {

    private final ContractRepository contractRepository;
    private final TenantAccountRepository tenantAccountRepository;

    public ContractQueryFacade(
            ContractRepository contractRepository,
            TenantAccountRepository tenantAccountRepository) {
        this.contractRepository = contractRepository;
        this.tenantAccountRepository = tenantAccountRepository;
    }

    @Transactional(readOnly = true)
    public ActiveContractInfo requireActiveContractForLandlord(UUID landlordId, UUID contractId) {
        Contract c = contractRepository.findByIdAndLandlordId(contractId, landlordId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Contract not found"));
        if (c.getStatus() != Contract.ContractStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Contract must be ACTIVE");
        }
        TenantAccount ta = tenantAccountRepository.findByIdAndLandlordId(c.getTenantAccountId(), landlordId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant account not found"));
        return new ActiveContractInfo(
                c.getId(), c.getLandlordId(), c.getBoardingHouseId(), c.getRoomId(),
                c.getTenantAccountId(), ta.getPrimaryTenantId(), c.isDemo());
    }

    @Transactional
    public BigDecimal adjustTenantCreditBalance(UUID landlordId, UUID tenantAccountId, BigDecimal delta) {
        TenantAccount ta = tenantAccountRepository.findByIdAndLandlordId(tenantAccountId, landlordId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant account not found"));
        BigDecimal next = ta.getCachedCreditBalance().add(delta);
        if (next.compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient tenant credit balance");
        }
        ta.setCachedCreditBalance(next);
        tenantAccountRepository.save(ta);
        return next;
    }

    public record ActiveContractInfo(
            UUID contractId,
            UUID landlordId,
            UUID boardingHouseId,
            UUID roomId,
            UUID tenantAccountId,
            UUID primaryTenantId,
            boolean isDemo) {
    }
}
