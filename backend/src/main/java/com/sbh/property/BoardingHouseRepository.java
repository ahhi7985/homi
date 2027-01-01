package com.sbh.property;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository truy vấn Khu trọ — MỌI hàm đều ràng buộc `landlordId` để chống rò rỉ dữ liệu xuyên Chủ trọ.
 */
public interface BoardingHouseRepository extends JpaRepository<BoardingHouse, UUID> {
    List<BoardingHouse> findAllByLandlordIdOrderByCreatedAtDesc(UUID landlordId);
    Optional<BoardingHouse> findByIdAndLandlordId(UUID id, UUID landlordId);
    boolean existsByLandlordIdAndCodeIgnoreCase(UUID landlordId, String code);
}
