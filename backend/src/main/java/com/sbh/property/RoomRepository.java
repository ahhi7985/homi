package com.sbh.property;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository truy vấn Phòng trọ — luôn lọc theo `landlordId` và `boardingHouseId`.
 */
public interface RoomRepository extends JpaRepository<Room, UUID> {
    List<Room> findAllByBoardingHouseIdAndLandlordIdOrderByCodeAsc(UUID boardingHouseId, UUID landlordId);
    List<Room> findAllByBoardingHouseIdAndLandlordIdAndStatusOrderByCodeAsc(
            UUID boardingHouseId, UUID landlordId, Room.RoomStatus status);
    Optional<Room> findByIdAndLandlordId(UUID id, UUID landlordId);
    boolean existsByBoardingHouseIdAndCodeIgnoreCase(UUID boardingHouseId, String code);
}
