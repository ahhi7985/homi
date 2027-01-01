package com.sbh.property;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Dịch vụ quản lý kho Đồng hồ vật lý (ELECTRICITY / WATER) thuộc module Property.
 */
@Service
public class MeterService {

    private final MeterRepository meterRepository;
    private final PropertyOwnershipFacade ownershipFacade;

    public MeterService(MeterRepository meterRepository, PropertyOwnershipFacade ownershipFacade) {
        this.meterRepository = meterRepository;
        this.ownershipFacade = ownershipFacade;
    }

    @Transactional
    public Meter registerMeter(UUID actorUserId, UUID boardingHouseId, String meterType, String serialNumber, Short maxDigits, String notes) {
        PropertyOwnershipFacade.OwnedBoardingHouse bh = ownershipFacade.requireOwnedBoardingHouse(actorUserId, boardingHouseId);
        if (!"ELECTRICITY".equals(meterType) && !"WATER".equals(meterType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "meterType must be ELECTRICITY or WATER");
        }
        if (meterRepository.existsByBoardingHouseIdAndMeterTypeAndSerialNumberIgnoreCase(
                bh.boardingHouseId(), meterType, serialNumber.trim())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Meter serial number already exists in this boarding house");
        }
        short digits = maxDigits == null ? 5 : maxDigits;
        return meterRepository.save(new Meter(
                UUID.randomUUID(), bh.landlordId(), bh.boardingHouseId(), bh.isDemo(),
                meterType, serialNumber.trim(), digits, notes));
    }

    @Transactional(readOnly = true)
    public List<Meter> listMeters(UUID actorUserId, UUID boardingHouseId) {
        PropertyOwnershipFacade.OwnedBoardingHouse bh = ownershipFacade.requireOwnedBoardingHouse(actorUserId, boardingHouseId);
        return meterRepository.findAllByBoardingHouseIdAndLandlordIdOrderByCreatedAtDesc(bh.boardingHouseId(), bh.landlordId());
    }

    @Transactional(readOnly = true)
    public Meter requireOwnedMeter(UUID landlordId, UUID meterId) {
        return meterRepository.findByIdAndLandlordId(meterId, landlordId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Meter not found"));
    }

    @Transactional
    public void markMeterStatus(UUID landlordId, UUID meterId, String physicalStatus) {
        Meter m = requireOwnedMeter(landlordId, meterId);
        m.setStatus(physicalStatus);
        meterRepository.save(m);
    }
}
