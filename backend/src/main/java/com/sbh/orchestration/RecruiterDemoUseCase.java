package com.sbh.orchestration;

import com.sbh.billing.Invoice;
import com.sbh.contract.Contract;
import com.sbh.contract.ContractService;
import com.sbh.identity.AuthService;
import com.sbh.identity.User;
import com.sbh.maintenance.MaintenanceService;
import com.sbh.property.BoardingHouse;
import com.sbh.property.BoardingHouseService;
import com.sbh.property.LandlordDirectoryService;
import com.sbh.property.Room;
import com.sbh.property.RoomService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use-case "Dùng thử nhanh 1-Click" cho Nhà tuyển dụng (M6 - [M4-01]):
 * Tạo một tài khoản Chủ trọ Demo cô lập hoàn toàn (`is_demo = true`, bảo vệ bằng Composite FK ở PostgreSQL)
 * kèm sẵn 1 Khu trọ, 2 Phòng, 1 Hợp đồng đang ở (có sổ cọc 3tr), 1 Hóa đơn đang chờ thanh toán VietQR
 * và 1 Yêu cầu sửa chữa khẩn cấp để nhà tuyển dụng trải nghiệm ngay mà không cần nhập liệu.
 */
@Service
public class RecruiterDemoUseCase {

    private final AuthService authService;
    private final LandlordDirectoryService landlordDirectoryService;
    private final BoardingHouseService boardingHouseService;
    private final RoomService roomService;
    private final ContractService contractService;
    private final ContractLifecycleUseCase contractLifecycleUseCase;
    private final BillingPaymentUseCase billingPaymentUseCase;
    private final MaintenanceService maintenanceService;

    public RecruiterDemoUseCase(
            AuthService authService,
            LandlordDirectoryService landlordDirectoryService,
            BoardingHouseService boardingHouseService,
            RoomService roomService,
            ContractService contractService,
            ContractLifecycleUseCase contractLifecycleUseCase,
            BillingPaymentUseCase billingPaymentUseCase,
            MaintenanceService maintenanceService) {
        this.authService = authService;
        this.landlordDirectoryService = landlordDirectoryService;
        this.boardingHouseService = boardingHouseService;
        this.roomService = roomService;
        this.contractService = contractService;
        this.contractLifecycleUseCase = contractLifecycleUseCase;
        this.billingPaymentUseCase = billingPaymentUseCase;
        this.maintenanceService = maintenanceService;
    }

    @Transactional
    public DemoSessionResponse startLandlordDemo(String deviceFingerprint) {
        String shortId = UUID.randomUUID().toString().substring(0, 8);
        String demoEmail = "demo-" + shortId + "@sbh.demo";

        User user = authService.createUser(demoEmail, "DemoPass123!", User.SystemRole.LANDLORD, true);
        landlordDirectoryService.createProfile(user.getId(), "Chu Tro Demo (" + shortId + ")", "0900000000", true);
        AuthService.AuthSessionResult session = authService.issueNewSession(user, deviceFingerprint);

        BoardingHouse bh = boardingHouseService.create(
                user.getId(),
                new BoardingHouseService.CreateBoardingHouseCommand(
                        "DEMO-" + shortId.toUpperCase(),
                        "Nha Tro Thong Minh Demo",
                        "123 Nguyen Van Linh, Da Nang",
                        null, null, "Da Nang",
                        (short) 25, (short) 5,
                        BoardingHouse.ProrationMethod.ACTUAL_CALENDAR_DAYS,
                        "0900000000"));

        Room room1 = roomService.createRoom(
                user.getId(), bh.getId(),
                new RoomService.CreateRoomCommand("P101", "Tang 1", new BigDecimal("3000000"), (short) 2));
        roomService.createRoom(
                user.getId(), bh.getId(),
                new RoomService.CreateRoomCommand("P102", "Tang 1", new BigDecimal("2800000"), (short) 2));

        ContractService.TenantAccountView tenant = contractService.createTenant(
                user.getId(),
                new ContractService.CreateTenantCommand("Nguyen Van Demo", "0912345678", "048200099999", null));

        LocalDate today = LocalDate.now();
        Contract draft = contractService.createDraftContract(
                user.getId(),
                new ContractService.CreateContractCommand(
                        room1.getId(),
                        tenant.tenantAccountId(),
                        "HD-DEMO-" + shortId.toUpperCase(),
                        today.withDayOfMonth(1),
                        today.plusMonths(12),
                        new BigDecimal("3000000"),
                        new BigDecimal("3000000"),
                        "ACTUAL_CALENDAR_DAYS",
                        "STUDENT_WORKER_SHARED"));

        Contract active = contractLifecycleUseCase.activateContract(
                user.getId(),
                draft.getId(),
                new ContractLifecycleUseCase.ActivateContractCommand(
                        OffsetDateTime.now().minusDays(5),
                        new BigDecimal("3000000"),
                        "{\"keys\":2,\"airConditioner\":\"OK\"}",
                        "Ban giao nhan phong Demo"));

        LocalDate periodFirst = today.withDayOfMonth(1);
        Invoice invoice = billingPaymentUseCase.createAndIssueMonthlyInvoice(
                user.getId(),
                active.getId(),
                periodFirst,
                periodFirst,
                periodFirst.withDayOfMonth(periodFirst.lengthOfMonth()),
                new BigDecimal("3000000"),
                new BigDecimal("450000"),
                today.plusDays(5));

        MaintenanceService.MaintenanceResponse mr = maintenanceService.createRequest(
                user.getId(),
                new MaintenanceService.CreateMaintenanceCommand(
                        active.getId(),
                        "ROOM",
                        "ELECTRICAL",
                        "Cong tac den phong P101 chap chon",
                        "Bat den co tieng tach nhe, can kiem tra gap",
                        "Sau 18h chieu",
                        "EMERGENCY"));

        return new DemoSessionResponse(
                session.accessToken(),
                demoEmail,
                true,
                bh.getId(),
                room1.getId(),
                active.getId(),
                invoice.getId(),
                mr.request().getId());
    }

    public record DemoSessionResponse(
            String accessToken,
            String demoEmail,
            boolean isDemo,
            UUID boardingHouseId,
            UUID occupiedRoomId,
            UUID activeContractId,
            UUID pendingInvoiceId,
            UUID emergencyMaintenanceId) {
    }
}
