package com.sbh.property;

import java.time.Instant;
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
    private final RoomRepository roomRepository;

    public PropertyOwnershipFacade(
            LandlordRepository landlordRepository,
            BoardingHouseRepository boardingHouseRepository,
            RoomRepository roomRepository) {
        this.landlordRepository = landlordRepository;
        this.boardingHouseRepository = boardingHouseRepository;
        this.roomRepository = roomRepository;
    }

    @Transactional(readOnly = true)
    public OwnedLandlord requireLandlord(UUID userId) {
        Landlord landlord = landlordRepository.findByUserId(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Landlord profile not found"));
        return new OwnedLandlord(landlord.getId(), landlord.getUserId(), landlord.isDemo());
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

    @Transactional(readOnly = true)
    public OwnedRoom requireOwnedRoom(UUID userId, UUID roomId) {
        OwnedLandlord landlord = requireLandlord(userId);
        Room room = roomRepository.findByIdAndLandlordId(roomId, landlord.landlordId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Room not found or not owned by current landlord"));
        return new OwnedRoom(room.getId(), room.getBoardingHouseId(), room.getLandlordId(),
                room.getStatus(), room.isDemo());
    }

    /**
     * Khóa phòng và chuyển trạng thái sang OCCUPIED khi kích hoạt hợp đồng nhận phòng.
     * Chỉ được gọi từ tầng orchestration trong cùng 1 transaction với Contract.
     */
    @Transactional
    public OwnedRoom lockAndMarkRoomOccupied(UUID landlordId, UUID roomId) {
        Room room = roomRepository.findByIdAndLandlordIdForUpdate(roomId, landlordId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));
        if (room.getStatus() != Room.RoomStatus.AVAILABLE) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Room must be AVAILABLE before activating a contract (current: " + room.getStatus() + ")");
        }
        room.changeStatus(Room.RoomStatus.OCCUPIED, Instant.now());
        roomRepository.save(room);
        return new OwnedRoom(room.getId(), room.getBoardingHouseId(), room.getLandlordId(),
                room.getStatus(), room.isDemo());
    }

    /**
     * Khóa phòng và trả về trạng thái AVAILABLE hoặc MAINTENANCE sau khi hoàn tất bàn giao trả phòng.
     */
    @Transactional
    public OwnedRoom lockAndReleaseRoom(UUID landlordId, UUID roomId, Room.RoomStatus targetStatus) {
        if (targetStatus != Room.RoomStatus.AVAILABLE && targetStatus != Room.RoomStatus.MAINTENANCE) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Post move-out room status must be AVAILABLE or MAINTENANCE");
        }
        Room room = roomRepository.findByIdAndLandlordIdForUpdate(roomId, landlordId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));
        room.changeStatus(targetStatus, Instant.now());
        roomRepository.save(room);
        return new OwnedRoom(room.getId(), room.getBoardingHouseId(), room.getLandlordId(),
                room.getStatus(), room.isDemo());
    }

    public record OwnedLandlord(UUID landlordId, UUID userId, boolean isDemo) {
    }

    public record OwnedBoardingHouse(UUID boardingHouseId, UUID landlordId, boolean isDemo) {
    }

    public record OwnedRoom(
            UUID roomId, UUID boardingHouseId, UUID landlordId, Room.RoomStatus status, boolean isDemo) {
    }
}
