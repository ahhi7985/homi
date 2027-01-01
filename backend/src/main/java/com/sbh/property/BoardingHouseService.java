package com.sbh.property;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Service quản lý Khu trọ (tạo, xem danh sách, cập nhật cấu hình chốt sổ/chia ngày lẻ).
 * Mọi thao tác đều lấy `landlordId` từ JWT của Chủ trọ đang đăng nhập, không tin ID gửi từ Frontend.
 */
@Service
public class BoardingHouseService {

    private final LandlordRepository landlordRepository;
    private final BoardingHouseRepository boardingHouseRepository;

    public BoardingHouseService(
            LandlordRepository landlordRepository,
            BoardingHouseRepository boardingHouseRepository) {
        this.landlordRepository = landlordRepository;
        this.boardingHouseRepository = boardingHouseRepository;
    }

    @Transactional
    public BoardingHouse create(UUID userId, CreateBoardingHouseCommand cmd) {
        Landlord landlord = requireLandlord(userId);
        String normalizedCode = cmd.code().trim().toUpperCase();
        if (boardingHouseRepository.existsByLandlordIdAndCodeIgnoreCase(landlord.getId(), normalizedCode)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Boarding house code already exists for this landlord");
        }

        BoardingHouse house = new BoardingHouse(
                UUID.randomUUID(),
                landlord.getId(),
                landlord.isDemo(),
                normalizedCode,
                cmd.name().trim(),
                cmd.addressLine().trim(),
                trimOrNull(cmd.ward()),
                trimOrNull(cmd.district()),
                trimOrNull(cmd.provinceCity()),
                cmd.billingDay() != null ? cmd.billingDay() : (short) 25,
                cmd.dueDayOffset() != null ? cmd.dueDayOffset() : (short) 10,
                cmd.prorationMethod() != null ? cmd.prorationMethod() : BoardingHouse.ProrationMethod.ACTUAL_CALENDAR_DAYS,
                trimOrNull(cmd.emergencyContactPhone()),
                Instant.now());
        return boardingHouseRepository.save(house);
    }

    @Transactional(readOnly = true)
    public List<BoardingHouse> listMine(UUID userId) {
        Landlord landlord = requireLandlord(userId);
        return boardingHouseRepository.findAllByLandlordIdOrderByCreatedAtDesc(landlord.getId());
    }

    @Transactional(readOnly = true)
    public BoardingHouse getMine(UUID userId, UUID boardingHouseId) {
        Landlord landlord = requireLandlord(userId);
        return boardingHouseRepository.findByIdAndLandlordId(boardingHouseId, landlord.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Boarding house not found"));
    }

    @Transactional
    public BoardingHouse updateMine(UUID userId, UUID boardingHouseId, UpdateBoardingHouseCommand cmd) {
        BoardingHouse house = getMine(userId, boardingHouseId);
        house.updateDetails(
                cmd.name().trim(),
                cmd.addressLine().trim(),
                trimOrNull(cmd.ward()),
                trimOrNull(cmd.district()),
                trimOrNull(cmd.provinceCity()),
                cmd.billingDay() != null ? cmd.billingDay() : house.getBillingDay(),
                cmd.dueDayOffset() != null ? cmd.dueDayOffset() : house.getDueDayOffset(),
                cmd.prorationMethod() != null ? cmd.prorationMethod() : house.getProrationMethod(),
                trimOrNull(cmd.emergencyContactPhone()),
                Instant.now());
        return boardingHouseRepository.save(house);
    }

    private Landlord requireLandlord(UUID userId) {
        return landlordRepository.findByUserId(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Landlord profile not found"));
    }

    private static String trimOrNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    public record CreateBoardingHouseCommand(
            String code,
            String name,
            String addressLine,
            String ward,
            String district,
            String provinceCity,
            Short billingDay,
            Short dueDayOffset,
            BoardingHouse.ProrationMethod prorationMethod,
            String emergencyContactPhone) {
    }

    public record UpdateBoardingHouseCommand(
            String name,
            String addressLine,
            String ward,
            String district,
            String provinceCity,
            Short billingDay,
            Short dueDayOffset,
            BoardingHouse.ProrationMethod prorationMethod,
            String emergencyContactPhone) {
    }
}
