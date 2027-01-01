package com.sbh.property;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository truy vấn Phòng trọ — luôn lọc theo `landlordId` và `boardingHouseId`.
 */
public interface RoomRepository extends JpaRepository<Room, UUID> {
    List<Room> findAllByBoardingHouseIdAndLandlordIdOrderByCodeAsc(UUID boardingHouseId, UUID landlordId);
    List<Room> findAllByBoardingHouseIdAndLandlordIdAndStatusOrderByCodeAsc(
            UUID boardingHouseId, UUID landlordId, Room.RoomStatus status);
    Optional<Room> findByIdAndLandlordId(UUID id, UUID landlordId);
    boolean existsByBoardingHouseIdAndCodeIgnoreCase(UUID boardingHouseId, String code);

    /**
     * Khóa hàng phòng (SELECT ... FOR UPDATE) theo thứ tự khóa chuẩn (Room -> Contract)
     * để chống 2 giao dịch kích hoạt hợp đồng đụng nhau trên cùng 1 phòng.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Room r WHERE r.id = :roomId AND r.landlordId = :landlordId")
    Optional<Room> findByIdAndLandlordIdForUpdate(@Param("roomId") UUID roomId, @Param("landlordId") UUID landlordId);
}
