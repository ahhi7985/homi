package com.sbh.property;

import com.sbh.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API cho Khu trọ & Phòng trọ — chỉ dành cho vai trò `LANDLORD` (@PreAuthorize).
 * Controller mỏng: chỉ validate DTO và gọi Service, tuyệt đối không chứa logic nghiệp vụ hay Repository.
 */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('LANDLORD')")
public class PropertyController {

    private final BoardingHouseService boardingHouseService;
    private final RoomService roomService;

    public PropertyController(BoardingHouseService boardingHouseService, RoomService roomService) {
        this.boardingHouseService = boardingHouseService;
        this.roomService = roomService;
    }

    @PostMapping("/boarding-houses")
    public ResponseEntity<BoardingHouseResponse> createBoardingHouse(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateBoardingHouseRequest req) {
        CurrentUser user = CurrentUser.from(jwt);
        BoardingHouse created = boardingHouseService.create(
                user.userId(),
                new BoardingHouseService.CreateBoardingHouseCommand(
                        req.code(), req.name(), req.addressLine(),
                        req.ward(), req.district(), req.provinceCity(),
                        req.billingDay(), req.dueDayOffset(), req.prorationMethod(),
                        req.emergencyContactPhone()));
        return ResponseEntity.status(HttpStatus.CREATED).body(BoardingHouseResponse.from(created));
    }

    @GetMapping("/boarding-houses")
    public List<BoardingHouseResponse> listBoardingHouses(@AuthenticationPrincipal Jwt jwt) {
        return boardingHouseService.listMine(CurrentUser.from(jwt).userId()).stream()
                .map(BoardingHouseResponse::from)
                .toList();
    }

    @GetMapping("/boarding-houses/{id}")
    public BoardingHouseResponse getBoardingHouse(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return BoardingHouseResponse.from(boardingHouseService.getMine(CurrentUser.from(jwt).userId(), id));
    }

    @PutMapping("/boarding-houses/{id}")
    public BoardingHouseResponse updateBoardingHouse(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateBoardingHouseRequest req) {
        BoardingHouse updated = boardingHouseService.updateMine(
                CurrentUser.from(jwt).userId(),
                id,
                new BoardingHouseService.UpdateBoardingHouseCommand(
                        req.name(), req.addressLine(),
                        req.ward(), req.district(), req.provinceCity(),
                        req.billingDay(), req.dueDayOffset(), req.prorationMethod(),
                        req.emergencyContactPhone()));
        return BoardingHouseResponse.from(updated);
    }

    @PostMapping("/boarding-houses/{houseId}/rooms")
    public ResponseEntity<RoomResponse> createRoom(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID houseId,
            @Valid @RequestBody CreateRoomRequest req) {
        Room created = roomService.createRoom(
                CurrentUser.from(jwt).userId(),
                houseId,
                new RoomService.CreateRoomCommand(
                        req.code(), req.floorLabel(), req.baseMonthlyRent(), req.maxOccupants()));
        return ResponseEntity.status(HttpStatus.CREATED).body(RoomResponse.from(created));
    }

    @GetMapping("/boarding-houses/{houseId}/rooms")
    public List<RoomResponse> listRooms(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID houseId,
            @RequestParam(required = false) Room.RoomStatus status) {
        return roomService.listRooms(CurrentUser.from(jwt).userId(), houseId, status).stream()
                .map(RoomResponse::from)
                .toList();
    }

    @PutMapping("/rooms/{roomId}")
    public RoomResponse updateRoom(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID roomId,
            @Valid @RequestBody UpdateRoomRequest req) {
        Room updated = roomService.updateRoom(
                CurrentUser.from(jwt).userId(),
                roomId,
                new RoomService.UpdateRoomCommand(req.floorLabel(), req.baseMonthlyRent(), req.maxOccupants()));
        return RoomResponse.from(updated);
    }

    @PatchMapping("/rooms/{roomId}/status")
    public RoomResponse changeRoomStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID roomId,
            @Valid @RequestBody ChangeRoomStatusRequest req) {
        Room updated = roomService.changeManualStatus(CurrentUser.from(jwt).userId(), roomId, req.status());
        return RoomResponse.from(updated);
    }

    public record CreateBoardingHouseRequest(
            @NotBlank @Size(max = 32) String code,
            @NotBlank @Size(max = 150) String name,
            @NotBlank @Size(max = 300) String addressLine,
            @Size(max = 100) String ward,
            @Size(max = 100) String district,
            @Size(max = 100) String provinceCity,
            @Min(1) @Max(28) Short billingDay,
            @Min(1) @Max(30) Short dueDayOffset,
            BoardingHouse.ProrationMethod prorationMethod,
            @Size(max = 30) String emergencyContactPhone) {
    }

    public record UpdateBoardingHouseRequest(
            @NotBlank @Size(max = 150) String name,
            @NotBlank @Size(max = 300) String addressLine,
            @Size(max = 100) String ward,
            @Size(max = 100) String district,
            @Size(max = 100) String provinceCity,
            @Min(1) @Max(28) Short billingDay,
            @Min(1) @Max(30) Short dueDayOffset,
            BoardingHouse.ProrationMethod prorationMethod,
            @Size(max = 30) String emergencyContactPhone) {
    }

    public record CreateRoomRequest(
            @NotBlank @Size(max = 32) String code,
            @Size(max = 32) String floorLabel,
            @NotNull @DecimalMin("0") BigDecimal baseMonthlyRent,
            @Min(1) @Max(20) Short maxOccupants) {
    }

    public record UpdateRoomRequest(
            @Size(max = 32) String floorLabel,
            @NotNull @DecimalMin("0") BigDecimal baseMonthlyRent,
            @Min(1) @Max(20) Short maxOccupants) {
    }

    public record ChangeRoomStatusRequest(@NotNull Room.RoomStatus status) {
    }

    public record BoardingHouseResponse(
            UUID id,
            String code,
            String name,
            String addressLine,
            String ward,
            String district,
            String provinceCity,
            short billingDay,
            short dueDayOffset,
            BoardingHouse.ProrationMethod prorationMethod,
            String emergencyContactPhone,
            BoardingHouse.Status status,
            Instant createdAt) {

        static BoardingHouseResponse from(BoardingHouse bh) {
            return new BoardingHouseResponse(
                    bh.getId(), bh.getCode(), bh.getName(), bh.getAddressLine(),
                    bh.getWard(), bh.getDistrict(), bh.getProvinceCity(),
                    bh.getBillingDay(), bh.getDueDayOffset(), bh.getProrationMethod(),
                    bh.getEmergencyContactPhone(), bh.getStatus(), bh.getCreatedAt());
        }
    }

    public record RoomResponse(
            UUID id,
            UUID boardingHouseId,
            String code,
            String floorLabel,
            BigDecimal baseMonthlyRent,
            short maxOccupants,
            Room.RoomStatus status,
            Instant createdAt) {

        static RoomResponse from(Room r) {
            return new RoomResponse(
                    r.getId(), r.getBoardingHouseId(), r.getCode(), r.getFloorLabel(),
                    r.getBaseMonthlyRent(), r.getMaxOccupants(), r.getStatus(), r.getCreatedAt());
        }
    }
}
