package com.sbh.property;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Cổng kiểm tra quyền sở hữu Khu trọ (Public Facade của module property).
 * Các module khác (billing, contract, metering, maintenance) gọi cổng này để chắc chắn
 * user đang đăng nhập thực sự sở hữu `boardingHouseId` trước khi đọc/ghi dữ liệu (BR-36).
 */
@Service
public class PropertyOwnershipFacade {

    private final LandlordRepository landlordRepository;
    private final BoardingHouseRepository boardingHouseRepository;

    public PropertyOwnershipFacade(
            LandlordRepository landlordRepository,
            BoardingHouseRepository boardingHouseRepository) {
        this.landlordRepository = landlordRepository;
        this.boardingHouseRepository = boardingHouseRepository;
    }

    @Transactional(readOnly = true)
    public OwnedBoardingHouse requireOwnedBoardingHouse(UUID userId, UUID boardingHouseId) {
        Landlord landlord = landlordRepository.findByUserId(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Landlord profile not found"));

        BoardingHouse house = boardingHouseRepository.findByIdAndLandlordId(boardingHouseId, landlord.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Boarding house not found or not owned by current landlord"));

        return new OwnedBoardingHouse(house.getId(), landlord.getId(), house.isDemo());
    }

    public record OwnedBoardingHouse(UUID boardingHouseId, UUID landlordId, boolean isDemo) {
    }
}
