# 05 — Business Acceptance Tests (Kịch bản Kiểm thử Chấp nhận Nghiệp vụ)

Tài liệu này định nghĩa **20 kịch bản kiểm thử chấp nhận (`AT-01` – `AT-20`)** bao phủ toàn bộ quy tắc nghiệp vụ cốt lõi, các máy trạng thái và các trường hợp biên tài chính – bảo mật. Mọi Milestone ở Phase 4 chỉ được coi là hoàn thành khi vượt qua các kịch bản tương ứng dưới đây.

---

## Nhóm A: Phòng, Hợp đồng, Bàn giao & Tính tiền Tháng lẻ (`M1`, `M2`)

### `AT-01` — Kích hoạt Move-in đồng bộ nguyên tử trạng thái Phòng & chặn trùng Hợp đồng (`BR-01`, `BR-02`, `BR-04`)
* **Given:** Phòng `P101` đang `AVAILABLE`, đã gắn đủ `MeterInstallation` điện & nước đang `ACTIVE`. Hợp đồng `CTR-01` ở trạng thái `DRAFT` (`01/03/2027` – `28/02/2028`), đã có `DepositTransaction (INITIAL_COLLECTION)` và 2 bản ghi `MOVE_IN_HANDOVER` ở trạng thái `APPROVED`.
* **When:** `LANDLORD` kích hoạt `CTR-01`, sau đó cố gắng kích hoạt thêm hợp đồng `CTR-02` có ngày bắt đầu `15/06/2027` trên cùng phòng `P101`.
* **Then:** `CTR-01` chuyển sang `ACTIVE` và `P101` chuyển sang `OCCUPIED` trong cùng 1 Transaction; yêu cầu kích hoạt `CTR-02` bị từ chối ở cả tầng Service và Database constraint.

### `AT-02` — Chặn kích hoạt Hợp đồng khi Phòng đang `MAINTENANCE` hoặc thiếu chỉ số bàn giao (`BR-03`, `BR-04`, `BR-20`)
* **Given:** Phòng `P102` đang ở trạng thái `MAINTENANCE` (hoặc hợp đồng `DRAFT` chưa có ảnh chỉ số `MOVE_IN_HANDOVER` cho đồng hồ nước).
* **When:** `LANDLORD` bấm kích hoạt hợp đồng cho `P102`.
* **Then:** Hệ thống từ chối chuyển sang `ACTIVE` với mã lỗi nghiệp vụ rõ ràng; `RoomStatus` giữ nguyên.

### `AT-03` — Tính tiền phòng tháng lẻ theo Ngày dương lịch thực tế & cách ly điện/nước lúc bàn giao (`BR-17`, `BR-18`, `BR-19`)
* **Given:** Tháng `03/2027` có `31` ngày (hoặc tháng `02/2028` năm nhuận có `29` ngày). Giá thuê `P101` là `3.000.000 VND/tháng`. Từ `01/03` đến `16/03` phòng trống và thợ sửa dùng hết `6 kWh` điện (từ `500` lên `506`). Ngày `17/03`, khách nhận phòng chốt `MOVE_IN_HANDOVER = 506 kWh`. Ngày `31/03` chốt kỳ đạt `566 kWh`.
* **When:** Hệ thống khởi tạo hóa đơn kỳ `2027-03` ở trạng thái `DRAFT`.
* **Then:** Số ngày tính tiền phòng là `31 - 17 + 1 = 15 ngày`; tiền phòng = `3.000.000 / 31 * 15` làm tròn `HALF_UP` thành **`1.451.613 VND`**; sản lượng điện tính cho khách đúng bằng `566 - 506 = 60 kWh` (không bị tính `6 kWh` lúc phòng trống). Nếu `LANDLORD` chỉnh tiền phòng trên bản `DRAFT` thành `1.450.000 VND` mà để trống `reason`, hệ thống từ chối lưu; khi nhập đủ `reason`, hệ thống lưu và ghi `AuditLog`.

### `AT-04` — Gia hạn hợp đồng bảo toàn lịch sử giá cũ & kết chuyển tiền cọc (`BR-07`, `BR-31`)
* **Given:** Hợp đồng `CTR-01` (`3.000.000 VND/tháng`, cọc `3.000.000 VND`) sắp hết hạn.
* **When:** `LANDLORD` thực hiện gia hạn sang năm mới với giá thuê `3.300.000 VND/tháng` và thu thêm `300.000 VND` tiền cọc.
* **Then:** Hệ thống tạo bản ghi `CTR-02` (`previous_contract_id = CTR-01`, `agreed_rent = 3.300.000`), giữ nguyên `CTR-01.agreed_rent = 3.000.000`; ghi `RENEWAL_CARRYOVER_OUT (-3.000.000)` ở `CTR-01`, `RENEWAL_CARRYOVER_IN (+3.000.000)` và `ADDITIONAL_COLLECTION (+300.000)` ở `CTR-02`; chuyển `CTR-01 -> ENDED` và `CTR-02 -> ACTIVE` khi sang kỳ mới.

---

## Nhóm B: Đồng hồ, Thay thế Đồng hồ, Vision AI & Khiếu nại Độc lập (`M1`, `M3`, `M5`)

### `AT-05` — Thay đồng hồ hỏng giữa kỳ tính đúng tổng đa phân đoạn không báo lỗi lùi số (`BR-08`, `BR-09`, `BR-10`, `BR-11`, `BR-12`)
* **Given:** Phòng `P101` có lượt lắp đặt đồng hồ điện `INST-1` (`Meter MTR-01`), đầu kỳ `1.000 kWh`. Giữa kỳ đồng hồ hỏng ở `1.600 kWh`.
* **When:** `LANDLORD` thực hiện `Replace Meter`: chụp ảnh chốt `INST-1` ở `1.600 kWh`, đóng `INST-1 (CLOSED)`, gắn đồng hồ mới `MTR-02` mở `INST-2 (ACTIVE)` với ảnh chỉ số đầu `0 kWh`, và cuối kỳ chụp `INST-2` đạt `150 kWh`.
* **Then:** Chỉ số `0 kWh` trên `INST-2` được chấp nhận hợp lệ (không bị báo lùi so với `1.600` của `INST-1`); hóa đơn kỳ đó tổng hợp chính xác `600 + 150 = 750 kWh` kèm tham chiếu tới cả hai lượt lắp đặt và đầy đủ ảnh gốc.

### `AT-06` — Phân quyền Maker–Checker giữa ảnh `LANDLORD` chụp và ảnh `TENANT` chụp (`BR-14`, `BR-16`)
* **Given:** Hai ảnh đồng hồ đều rõ nét (`confidence = 0.96`), sản lượng bình thường (`110 kWh`), không sửa tay: Ảnh 1 do `LANDLORD` gửi (bật tự chốt), Ảnh 2 do `TENANT` gửi.
* **When:** Vision AI xử lý xong cả hai ảnh.
* **Then:** Bản ghi của `LANDLORD` đi qua `AI_VERIFIED` lên thẳng `APPROVED`; bản ghi của `TENANT` dừng lại ở `AI_VERIFIED` và chưa thể dùng xuất hóa đơn cho đến khi `LANDLORD` bấm duyệt lên `APPROVED`.

### `AT-07` — Ảnh dưới ngưỡng tin cậy `0.95`, sửa tay, lùi số hoặc bất thường `> 2.5x` (khi đủ 3 kỳ) / sản lượng bằng `0` bắt buộc vào `PENDING_REVIEW` (`BR-10`, `BR-11`, `BR-15`, `BR-16`, `BR-37`)
* **Given:** Phòng đang `OCCUPIED`. Phát sinh 3 trường hợp: (a) ảnh có `confidence = 0.92` (`< 0.95`); (b) phòng đã có 3 kỳ lịch sử trung bình `100 kWh` nhưng kỳ này tăng vọt lên `300 kWh` (`> 2.5x`), hoặc phòng mới `< 3` kỳ thì phép kiểm tra `2.5x` được bỏ qua; (c) khách về quê tiêu thụ `0 m³` nước.
* **When:** Hệ thống đánh giá tự động từng bản ghi.
* **Then:** Cả 3 trường hợp đều chuyển vào `PENDING_REVIEW` (không tự lên `AI_VERIFIED`). Nếu `LANDLORD` sửa lại con số AI đọc để duyệt `APPROVED`, hệ thống bắt buộc lưu ảnh gốc ban đầu không bị ghi đè, bắt buộc có `reason` và tạo bản ghi `AuditLog` chứa `raw_ai_reading` và `final_reading`.

### `AT-08` — Khiếu nại độc lập chỉ chặn xuất hóa đơn của phòng đang tranh chấp, các phòng khác vẫn xuất bình thường (`BR-13`, `BR-20`, `BR-21`)
* **Given:** Bản ghi điện kỳ `2027-05` đang ở trạng thái `MeterReadingStatus = APPROVED`, hóa đơn kỳ `2027-05` đang ở `DRAFT`. `TENANT` phát hiện số sai và gửi khiếu nại.
* **When:** Hệ thống tạo bản ghi `Dispute (status = OPEN)` trỏ tới `meter_reading_id`, và `LANDLORD` cố bấm phát hành hóa đơn `DRAFT -> ISSUED`.
* **Then:** `MeterReadingStatus` vẫn giữ là `APPROVED` (không có trạng thái `DISPUTED` trên bảng `MeterReading`), nhưng thao tác phát hành hóa đơn bị chặn cứng vì tồn tại `Dispute` đang `OPEN`. Khi `LANDLORD` chấp nhận `Dispute`, bản ghi đọc số mới (`APPROVED`) được tạo, bản ghi cũ chuyển `APPROVED -> SUPERSEDED`, `Dispute` chuyển `RESOLVED`, lúc này hóa đơn mới được phép phát hành.

---

## Nhóm C: Hóa đơn Bất biến, Pháp lý Giá điện, VietQR & `CreditLedger` (`M4`, `M5`)

### `AT-09` — Bất biến Financial Snapshot khi đổi biểu giá điện/nước kỳ sau (`BR-24`, `BR-25`)
* **Given:** Hóa đơn tháng `04` đã `ISSUED` với biểu giá điện `v1`. Sang tháng `05`, `LANDLORD` cập nhật biểu giá điện lên `v2` cao hơn.
* **When:** Truy vấn lại chi tiết hóa đơn tháng `04` hoặc gọi API sửa trực tiếp tổng tiền hóa đơn tháng `04`.
* **Then:** Hóa đơn tháng `04` hiển thị chính xác 100% bậc giá, đơn giá và thành tiền của biểu giá `v1` từ Snapshot; mọi nỗ lực sửa/xóa trực tiếp hóa đơn `ISSUED` bị từ chối.

### `AT-10` — Kiểm tra tuân thủ điều kiện định mức giá điện *Thông tư 60/2025/TT-BCT* & đối chiếu khóa đồng thời hóa đơn tổng EVN (`BR-22`, `BR-23`)
* **Given:** Phòng có 3 người ở cùng (`ContractOccupant`), trong đó chỉ có `2` người đã xác minh cư trú VÀ đã được Chủ trọ kê khai với đơn vị Điện lực (`declared_to_supplier_at IS NOT NULL`, `quota_eligibility_status = PROPORTIONAL_DECLARATION_QUOTA` → được cấp đúng `2/4 = 0.5` định mức hộ, không chia theo 3 người), hoặc phòng thuê `< 12 tháng` chưa kê khai nhân khẩu (áp giá Bậc 2). Chủ trọ nhập `MasterUtilityBill` từ EVN có tổng tiền `8.500.000 VND`.
* **When:** Hệ thống tính tiền điện từng phòng và tổng hợp toàn khu trọ.
* **Then:** Định mức các bậc của phòng 2 người được nhân đúng hệ số `0.5`; nếu tổng tiền điện dự kiến thu các phòng vượt `8.500.000 VND` của hóa đơn EVN, hệ thống bật cảnh báo vi phạm trần thu hợp pháp và gợi ý tách phần điện đèn hành lang/máy bơm sang `SERVICE_FEE`.

### `AT-11` — Báo cáo của Người thuê (`TenantPaymentReport`) không được làm đổi trạng thái `PAID` (`BR-26`)
* **Given:** Hóa đơn `INV-10` (`2.500.000 VND`) đang ở `ISSUED` và `UNPAID`.
* **When:** `TENANT` bấm *"Tôi đã chuyển khoản"* và tải lên ảnh chụp màn hình giao dịch.
* **Then:** Hệ thống tạo `TenantPaymentReport (SUBMITTED)`, nhưng `INV-10` bắt buộc vẫn giữ `InvoicePaymentStatus = UNPAID` và `paid_amount = 0` cho đến khi có giao dịch xác thực.

### `AT-12` — Thanh toán từng phần 3 đợt & Chống cộng trùng Webhook/Polling (`BR-27`, `BR-28`)
* **Given:** Hóa đơn `INV-11` có tổng phải thu `2.500.000 VND` (`UNPAID`).
* **When:**
  1. Nhận Webhook hợp lệ `TX-01` (`1.000.000 VND`).
  2. Mạng chập chờn khiến cổng thanh toán bắn lặp lại chính Webhook `TX-01` thêm 2 lần nữa.
  3. Nhận tiếp `TX-02` (`1.000.000 VND`) và `TX-03` (`500.000 VND`).
* **Then:** Sau bước 1 & 2, `TX-01` chỉ được ghi nhận đúng 1 lần (`paid = 1.000.000`, `PARTIALLY_PAID`), 2 request Webhook trùng trả `200 OK` không làm tăng số dư. Sau `TX-02` vẫn là `PARTIALLY_PAID` (`2.000.000`). Chỉ sau `TX-03` hóa đơn mới chuyển sang `PAID` (`2.500.000`).

### `AT-13` — Thanh toán thừa chuyển vào `CreditLedger` thuộc `TenantAccount` & Chống tiêu trùng (`BR-28`, `BR-29`, `BR-30`)
* **Given:** Khách thuê An ở phòng `P101` có hóa đơn `2.000.000 VND`, chuyển khoản `2.500.000 VND`. Sau đó An đổi sang thuê phòng `P203` của cùng Chủ trọ và có hóa đơn mới `1.800.000 VND`.
* **When:** Hệ thống đối soát khoản `2.500.000 VND`, rồi phát hành hóa đơn mới ở phòng `P203` (đồng thời giả lập 2 luồng đồng thời cùng cố gắng trừ khoản Credit `500.000 VND` đó).
* **Then:** Hóa đơn cũ ở `P101` có trạng thái `PAID` (không phải `OVERPAID`), `CreditLedger` của An tăng `+500.000 VND`. Khi sang `P203`, `500.000 VND` tự động trừ vào hóa đơn `1.800.000 VND` đúng 1 lần duy nhất nhờ khóa dòng (`PARTIALLY_PAID`, còn phải thu VietQR `1.300.000 VND`), luồng tranh chấp thứ hai không thể tiêu âm số dư Credit.

### `AT-14` — Điều chỉnh hóa đơn ĐÃ THU TIỀN (`PAID` & `PARTIALLY_PAID`) qua `InvoiceAdjustment` & Luồng ngoại lệ sau 7 ngày (`BR-34`, `BR-35`)
* **Given:** (Kịch bản A) Hóa đơn `INV-12A` (`OriginalGrossTotal = 2.500.000 VND`) đã thu đủ `2.500.000 VND` (`PAID`); (Kịch bản B) Hóa đơn `INV-12B` (`2.500.000 VND`) mới thu một phần `1.000.000 VND` (`PARTIALLY_PAID`); (Kịch bản C) Hóa đơn `INV-12C` (`2.000.000 VND`, `PAID`) phát hiện thu thiếu `300.000 VND`. Ngày thứ 10 sau `published_at` (`> 7 ngày`), phát sinh yêu cầu hiệu chỉnh.
* **When:** Hệ thống xử lý `Dispute (LATE_REQUESTED -> ACCEPTED)` và phê duyệt `InvoiceAdjustment` (`CREDIT_NOTE -500.000 VND` cho A & B; `DEBIT_NOTE +300.000 VND` cho C).
* **Then:** Tất cả hóa đơn gốc đều bảo toàn `OriginalGrossTotal` và lịch sử `PaymentAllocation`. Ở (A): `AdjustedObligation = 2.000.000`, `ExcessSettlement = 500.000` được kết chuyển đúng 1 lần thành `+500.000 VND` trong `CreditLedger`. Ở (B): `AdjustedObligation = 2.000.000`, `OutstandingBalance` giảm còn `1.000.000 VND` và **`ExcessSettlement = 0` (tuyệt đối không sinh Credit 500k ảo)**. Ở (C): `DEBIT_NOTE +300.000 VND` ghi nhận khoản phải thu bổ sung độc lập mà không tự ý lật trạng thái `PAID` lịch sử của `INV-12C`.

---

## Nhóm D: Trả phòng, Quyết toán Cọc, Bảo mật Đa thuê bao & Demo (`M2`, `M5`, `M6`)

### `AT-15` — Quyết toán Tiền cọc chi tiết, Tường lửa Deposit/Credit & Trường hợp nợ vượt quá tiền cọc (`BR-06`, `BR-10`, `BR-31`, `BR-32`)
* **Given:** Hợp đồng giữ cọc `3.000.000 VND`. Lúc trả phòng phát sinh điện nước cuối `500.000`, tiền phòng ngày lẻ `300.000`, hư hỏng tài sản `200.000` (có ảnh bằng chứng).
* **When:** Thực hiện quyết toán `DepositTransaction`.
* **Then:** Sổ cọc ghi rõ `-800.000` cấn trừ hóa đơn cuối, `-200.000` hư hỏng, `-2.000.000` hoàn trả cho khách (số dư cọc về `0`). *Biến thể:* Nếu hư hỏng lên tới `2.800.000` (tổng nợ `3.600.000 > 3.000.000` cọc), cọc trừ tối đa `3.000.000` (`hoàn cọc = 0`), phần thiếu `600.000 VND` được lưu lại làm công nợ chưa thu trên hóa đơn cuối, không tự động lấy `CreditLedger` đắp vào nếu không được chỉ định, và sau khi xong biên bản bàn giao mặt bằng phòng vẫn được chuyển sang `MAINTENANCE` / `AVAILABLE`.

### `AT-16` — Hợp đồng hết hạn nhưng khách chưa bàn giao mặt bằng (`BR-05`, `BR-06`, `BR-33`)
* **Given:** Hợp đồng có `end_date = 30/06`, hôm nay là `02/07` nhưng chưa thực hiện biên bản `Move-out Handover` và chưa chốt chỉ số cuối.
* **When:** `LANDLORD` cố chuyển trạng thái phòng sang `AVAILABLE` hoặc ký hợp đồng `ACTIVE` cho khách mới.
* **Then:** Hệ thống chặn thao tác mở phòng trống; phòng giữ nguyên `OCCUPIED` và hợp đồng hiển thị cờ cảnh báo suy dẫn `isOverstayPendingHandover = true`.

### `AT-17` — Cô lập Multi-tenant, Bảo vệ thông tin tài chính trước Người ở cùng & Chặn truy cập ảnh riêng tư (`BR-08`, `BR-36`)
* **Given:** `Landlord A` sở hữu Khu trọ 1 (có ảnh đồng hồ `IMG-1`); `Landlord B` sở hữu Khu trọ 2; `Tenant X` thuê phòng `P101`, `Tenant Y` thuê phòng `P102` cùng Khu trọ 1.
* **When:** `Landlord B` hoặc `Tenant Y` gọi API xem chi tiết phòng `P101`, hóa đơn của `P101` hoặc xin URL xem ảnh `IMG-1`.
* **Then:** Backend từ chối toàn bộ (`403 Forbidden` hoặc `404 Not Found` không lộ sự tồn tại tài nguyên); bucket MinIO/S3 không cho phép truy cập trực tiếp không qua xác thực.

### `AT-18` — Cưỡng chế tính bất biến & tối thiểu hóa PII của bảng `AuditLog` từ tầng Database (`BR-37`)
* **Given:** Một dòng `AuditLog` đã được ghi khi sửa tay chỉ số điện.
* **When:** Mã nguồn ứng dụng (sử dụng tài khoản DB runtime của Spring Boot) cố thực thi câu lệnh `UPDATE` hoặc `DELETE` trên bảng `audit_logs`.
* **Then:** PostgreSQL từ chối thực thi ngay ở tầng quyền hạn DB / Trigger bảo vệ.

### `AT-19` — Xử lý đảo giao dịch thanh toán (`Payment Reversal`) khi tiền dư đã tạo Credit (`BR-28`, `BR-30`)
* **Given:** Giao dịch `2.500.000 VND` được gán nhầm vào hóa đơn `2.000.000 VND` (hóa đơn thành `PAID` và sinh `+500.000 VND` vào `CreditLedger`).
* **When:** `LANDLORD` thực hiện đảo giao dịch (`REVERSED`) kèm lý do bắt buộc.
* **Then:** Trong 1 Transaction: phân bổ `2.000.000 VND` bị gỡ đưa hóa đơn về `UNPAID`, đồng thời bút toán `+500.000 VND` trong `CreditLedger` bị thu hồi bằng bút toán `CREDIT_REVERSAL (-500.000 VND)` và ghi `AuditLog`.

### `AT-20` — Cô lập tuyệt đối chế độ 1-Click Recruiter Demo với luồng Thanh toán Thật (`BR-38`)
* **Given:** Hệ thống đang chạy đồng thời khu trọ thật của `Landlord A` và khu trọ mẫu (`is_demo = true`) của tài khoản Recruiter Demo.
* **When:** Người dùng gọi endpoint *"Giả lập thanh toán VietQR 1 chạm"* truyền vào `invoice_id` của khu trọ thật (`is_demo = false`).
* **Then:** Backend từ chối thẳng thừng (`403 Forbidden`); trình giả lập thanh toán chỉ có hiệu lực trên các bản ghi thuộc phạm vi Demo cô lập.
