# 01 — Executive MVP Specification (Tổng quan Dự án 1 Trang)

## 1. Mục tiêu Dự án (Project Objectives)
Xây dựng hệ thống quản lý vận hành và tính tiền thực tế, đáng tin cậy cho các **khu nhà trọ nhỏ (5–30 phòng)** tại Việt Nam:
* **Chấm dứt sai sót ghi điện/nước thủ công:** Ghi số bằng ảnh chụp thực tế kết hợp Vision AI nhận diện, kiểm tra bất thường tự động và cơ chế duyệt chéo (Maker–Checker).
* **Chính xác & Bất biến về Tài chính:** Tính hóa đơn tự động (hỗ trợ tháng lẻ, thay đồng hồ giữa kỳ, thanh toán nhiều đợt, tiền trả dư, quyết toán tiền cọc), đóng băng biểu giá lịch sử và không bao giờ sửa đè/xóa ngầm chứng từ đã phát hành.
* **Minh bạch Pháp lý & Kiểm toán:** Hỗ trợ cấu hình giá điện có cảnh báo tuân thủ quy định pháp luật hiện hành (*Luật Điện lực 2024*, *Thông tư 60/2025/TT-BCT*), lưu giữ ảnh bằng chứng gốc và nhật ký `AuditLog` chỉ ghi thêm (append-only).

---

## 2. Đối tượng Người dùng (Target Users)
1. **Chủ nhà trọ (`LANDLORD`):** Cá nhân/hộ gia đình quản lý từ 1 đến vài khu trọ (mỗi khu 5–30 phòng), cần chốt sổ nhanh mỗi tháng, đối soát chuyển khoản VietQR chính xác và tránh tranh cãi chỉ số với người thuê.
2. **Người thuê trọ (`TENANT`):** Sinh viên, người lao động thuê phòng, cần xem hợp đồng minh bạch, tự chụp ảnh gửi số điện/nước, kiểm tra ảnh gốc mặt đồng hồ trên hóa đơn, thanh toán VietQR và gửi khiếu nại khi có sai sót.
3. **Nhà tuyển dụng / Người đánh giá (`DEMO_VIEWER`):** Trải nghiệm hệ thống tức thì qua chế độ *1-Click Demo* trên tập dữ liệu cô lập hoàn toàn với dữ liệu thật.

---

## 3. Sáu Mô-đun Cốt lõi của MVP (Six Core MVP Modules)
1. **M1 — Quản lý Khu trọ, Phòng, Đồng hồ & Biểu giá:** Thiết lập khu trọ, trạng thái phòng độc lập (`RoomStatus`), quản lý thiết bị đồng hồ (`Meter`) và lịch sử lắp đặt/thay thế tại phòng (`MeterInstallation`), cấu hình biểu giá điện/nước/phí dịch vụ.
2. **M2 — Quản lý Người thuê, Hợp đồng & Bàn giao:** Hồ sơ người thuê, quy trình nhận phòng (`Move-in`), gia hạn hợp đồng kế nhiệm, trả phòng (`Move-out`), chốt chỉ số bàn giao và sổ giao dịch tiền cọc (`DepositTransaction`).
3. **M3 — Ghi số Điện/Nước Thông minh 4 Lớp (Vision AI):** Lọc ảnh mờ/lóa trên trình duyệt → Lưu ảnh gốc MinIO/S3 kèm `SHA-256` & gọi Vision AI → Kiểm tra tính đơn điệu và bất thường sản lượng → Luồng phê duyệt Maker–Checker.
4. **M4 — Phát hành Hóa đơn Bất biến & Đối soát VietQR:** Tính tiền phòng ngày lẻ theo ngày dương lịch thực tế, đóng băng phép tính (`Financial Snapshot`), thanh toán từng phần qua `PaymentAllocation`, xác thực Webhook VietQR chống trùng và sổ số dư có của người thuê (`CreditLedger`).
5. **M5 — Khiếu nại, Điều chỉnh Tài chính & Nhật ký Kiểm toán:** Quản lý vòng đời khiếu nại độc lập (`DisputeStatus` chuẩn 7 ngày + ngoại lệ sau 7 ngày), phiếu điều chỉnh hóa đơn đã trả tiền (`InvoiceAdjustment`), và bảng `AuditLog` bất biến.
6. **M6 — Chế độ 1-Click Recruiter Demo Cô lập:** Đăng nhập trải nghiệm 1 chạm vai trò Chủ trọ mẫu / Người thuê mẫu kèm trình giả lập thanh toán chỉ kích hoạt trong phạm vi dữ liệu Demo.

---

## 4. Ma trận Quyền hạn (Permissions Matrix)

| Nhóm Nghiệp vụ | Quyền của `LANDLORD` (Trong khu trọ sở hữu) | Quyền của `TENANT` (Trong hợp đồng của mình) |
| :--- | :--- | :--- |
| **Khu trọ, Phòng, Biểu giá** | Tạo, cập nhật, đổi trạng thái bảo trì phòng, cấu hình biểu giá & nhập hóa đơn điện tổng EVN. | Chỉ xem thông tin phòng và biểu giá áp dụng cho hợp đồng của mình. |
| **Đồng hồ & Ghi chỉ số** | Lắp/thay đồng hồ (`MeterInstallation`), chụp ảnh ghi số, sửa số có lý do, phê duyệt/từ chối chỉ số. | Chụp ảnh gửi chỉ số kỳ mới cho phòng mình đang thuê; xem toàn bộ lịch sử chỉ số & ảnh gốc của mình. |
| **Hợp đồng & Tiền cọc** | Tạo, kích hoạt, gia hạn, thanh lý hợp đồng; ghi nhận thu/khấu trừ hư hỏng (kèm ảnh)/hoàn tiền cọc. | Xem hợp đồng, lịch sử biến động tiền cọc và biên bản quyết toán cọc của mình. |
| **Hóa đơn & Thanh toán** | Chỉnh nháp `DRAFT` (có lý do), phát hành, hủy hóa đơn chưa thu, duyệt thu tiền mặt/sao kê thủ công, hoàn tiền Credit. | Xem hóa đơn & ảnh đồng hồ, quét VietQR, gửi báo cáo đã chuyển khoản (`TenantPaymentReport`), xem số dư `CreditLedger`. |
| **Khiếu nại & Điều chỉnh** | Xem xét khiếu nại chuẩn & ngoại lệ, chấp nhận/từ chối có lý do, phát hành `InvoiceAdjustment`. | Gửi khiếu nại trong 7 ngày hoặc gửi yêu cầu hiệu chỉnh ngoại lệ sau 7 ngày kèm bằng chứng. |

---

## 5. Các Tính năng Ngoài Phạm vi MVP (Out-of-Scope)
* Sàn thương mại điện tử đăng tin rao vặt / tìm kiếm phòng trọ công khai.
* Hệ thống nhắn tin chat trực tuyến (real-time messaging) giữa chủ trọ và người thuê.
* Tích hợp phần cứng công tơ điện tử thông minh IoT (tập trung vào đồng hồ cơ phổ thông).
* Hệ thống kế toán doanh nghiệp đa tài khoản phức tạp (ERP General Ledger) hoặc báo cáo BI nâng cao.
* Cơ chế tự động phát hành hóa đơn bằng chỉ số ước tính (`ESTIMATED`) chưa qua ảnh chụp thực tế.

---

## 6. Luồng Vận hành Chính (Main System Workflows)
1. **Khởi tạo & Nhận phòng:** Thiết lập Khu trọ & Biểu giá → Tạo Phòng & gắn `MeterInstallation` → Lập `Contract` + Thu cọc (`DepositTransaction`) + Chụp ảnh chốt số `MOVE_IN_HANDOVER` → Kích hoạt Hợp đồng (`ACTIVE`) & khóa Phòng (`OCCUPIED`).
2. **Chốt số Hàng tháng & Thay đồng hồ:** Chụp ảnh công tơ → Vision AI đọc số & kiểm tra bất thường → `LANDLORD` duyệt `APPROVED` (nếu thay đồng hồ hỏng giữa kỳ: đóng `MeterInstallation` cũ có ảnh chốt cuối, mở `MeterInstallation` mới từ số đầu mới và cộng gộp các đoạn sản lượng).
3. **Hóa đơn & Thanh toán:** Gom tiền thuê + dịch vụ + điện/nước `APPROVED` → Phát hành `ISSUED` (tự cấn trừ `CreditLedger` nếu có) → Nhận Webhook VietQR / Thu thủ công qua `PaymentTransaction` & `PaymentAllocation` (hỗ trợ trả góp nhiều lần; tiền thừa chảy vào `CreditLedger`).
4. **Khiếu nại, Điều chỉnh & Trả phòng:** Xử lý `Dispute` độc lập (nếu hóa đơn đã `PAID` bị sai thì giữ hóa đơn gốc và lập `InvoiceAdjustment` hoàn vào `CreditLedger`) → Khi trả phòng: chốt ảnh chỉ số cuối, đối trừ tiền cọc minh bạch, hoàn tất bàn giao mới giải phóng phòng sang `MAINTENANCE` hoặc `AVAILABLE`.
