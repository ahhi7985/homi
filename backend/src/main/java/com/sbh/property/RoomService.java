package com.sbh.property;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Service quản lý Phòng & Máy trạng thái RoomStatus (BR-02, BR-03, BR-05):
 * - Tạo phòng mới luôn ở trạng thái `AVAILABLE`.
 * - Thao tác đổi trạng thái thủ công chỉ cho phép chuyển qua lại giữa `AVAILABLE <-> MAINTENANCE`.
 * - Cấm đổi tay sang `OCCUPIED` hoặc rời khỏi `OCCUPIED` (chỉ được đổi nguyên tử qua Hợp đồng Move-in/Move-out).
 */
@Service
public class RoomService {

    private final PropertyOwnershipFacade ownershipFacade;
    private final LandlordRepository landlordRepository;
    private final RoomRepository roomRepository;

    public RoomService(
            PropertyOwnershipFacade ownershipFacade,
            LandlordRepository landlordRepository,
            RoomRepository roomRepository) {
        this.ownershipFacade = ownershipFacade;
        this.landlordRepository = landlordRepository;
        this.roomRepository = roomRepository;
    }

    @Transactional
    public Room createRoom(UUID userId, UUID boardingHouseId, CreateRoomCommand cmd) {
        PropertyOwnershipFacade.OwnedBoardingHouse owned =
                ownershipFacade.requireOwnedBoardingHouse(userId, boardingHouseId);

        String normalizedCode = cmd.code().trim().toUpperCase();
        if (roomRepository.existsByBoardingHouseIdAndCodeIgnoreCase(owned.boardingHouseId(), normalizedCode)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Room code already exists in this boarding house");
        }

        Room room = new Room(
                UUID.randomUUID(),
                owned.landlordId(),
                owned.boardingHouseId(),
                owned.isDemo(),
                normalizedCode,
                (cmd.floorLabel() == null || cmd.floorLabel().isBlank()) ? null : cmd.floorLabel().trim(),
                cmd.baseMonthlyRent(),
                cmd.maxOccupants() != null ? cmd.maxOccupants() : (short) 4,
                Instant.now());
        return roomRepository.save(room);
    }

    @Transactional(readOnly = true)
    public List<Room> listRooms(UUID userId, UUID boardingHouseId, Room.RoomStatus statusFilter) {
        PropertyOwnershipFacade.OwnedBoardingHouse owned =
                ownershipFacade.requireOwnedBoardingHouse(userId, boardingHouseId);

        if (statusFilter != null) {
            return roomRepository.findAllByBoardingHouseIdAndLandlordIdAndStatusOrderByCodeAsc(
                    owned.boardingHouseId(), owned.landlordId(), statusFilter);
        }
        return roomRepository.findAllByBoardingHouseIdAndLandlordIdOrderByCodeAsc(
                owned.boardingHouseId(), owned.landlordId());
    }

    @Transactional
    public Room updateRoom(UUID userId, UUID roomId, UpdateRoomCommand cmd) {
        Room room = requireOwnedRoom(userId, roomId);
        room.updateDetails(
                (cmd.floorLabel() == null || cmd.floorLabel().isBlank()) ? null : cmd.floorLabel().trim(),
                cmd.baseMonthlyRent(),
                cmd.maxOccupants() != null ? cmd.maxOccupants() : room.getMaxOccupants(),
                Instant.now());
        return roomRepository.save(room);
    }

    @Transactional
    public Room changeManualStatus(UUID userId, UUID roomId, Room.RoomStatus targetStatus) {
        Room room = requireOwnedRoom(userId, roomId);

        // Chặn đổi tay sang OCCUPIED hoặc ép phòng đang OCCUPIED về trống/bảo trì (BR-02, BR-05)
        if (targetStatus == Room.RoomStatus.OCCUPIED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Room cannot be manually set to OCCUPIED; activate a rental contract instead");
        }
        if (room.getStatus() == Room.RoomStatus.OCCUPIED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Occupied room cannot change status manually; complete move-out handover first");
        }

        room.changeStatus(targetStatus, Instant.now());
        return roomRepository.save(room);
    }

    private Room requireOwnedRoom(UUID userId, UUID roomId) {
        Landlord landlord = landlordRepository.findByUserId(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Landlord profile not found"));
        return roomRepository.findByIdAndLandlordId(roomId, landlord.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));
    }

    public record CreateRoomCommand(String code, String floorLabel, BigDecimal baseMonthlyRent, Short maxOccupants) {
    }

    public record UpdateRoomCommand(String floorLabel, BigDecimal baseMonthlyRent, Short maxOccupants) {
    }
}
