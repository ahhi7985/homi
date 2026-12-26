# 02 — Detailed Business Specification (Đặc tả Nghiệp vụ Chi tiết — Source of Truth)

Tài liệu này bảo toàn đầy đủ toàn bộ nghiệp vụ đã phê duyệt cho hệ thống **Smart Boarding House** (quy mô mục tiêu: khu trọ 5–30 phòng).

---

## 1. Phân loại Chính sách & Phạm vi Hệ thống
1. **Confirmed MVP Requirements:** Toàn bộ 6 mô-đun cốt lõi, cấu trúc sổ cái `CreditLedger` & `DepositTransaction`, tách lịch sử lắp đặt đồng hồ `MeterInstallation`, tách chứng từ `InvoiceAdjustment`, đối soát `PaymentAllocation`, vòng đời `Dispute` độc lập, và `AuditLog` chỉ ghi thêm.
2. **Recommended Default Policies (Mặc định hệ thống cài sẵn — Chủ trọ cấu hình được):**
   * Tiền phòng tháng lẻ chia theo **số ngày dương lịch thực tế của tháng** (`28/29/30/31` ngày), tính gộp ngày nhận & ngày trả (`inclusive`), làm tròn `HALF_UP` đến `1 VND`.
   * Cửa sổ khiếu nại chuẩn: **7 ngày dương lịch** tính từ thời điểm hóa đơn được công bố & thông báo (`published_at`), kèm luồng ngoại lệ (`EXCEPTIONAL_LATE`) sau 7 ngày.
   * Maker–Checker: Ảnh chỉ số do `TENANT` chụp luôn yêu cầu `LANDLORD` duyệt; ảnh do `LANDLORD` chụp đạt `AI_VERIFIED` tự động chuyển `APPROVED` (khi bật cấu hình tự chốt).
   * Tự động áp dụng số dư `CreditLedger` của người thuê vào hóa đơn `ISSUED` kế tiếp.
3. **Policies Requiring Landlord Configuration:** Phương thức biểu giá điện theo hồ sơ đăng ký với Điện lực địa phương; mức phạt chấm dứt hợp đồng sớm trước hạn; mức phí dịch vụ vận hành khu vực chung (`SERVICE_FEE`).

---

## 2. Mô hình Khái niệm Nghiệp vụ Cốt lõi (Core Domain Concepts)

* **Tài sản & Đo đếm:**
  * `BoardingHouse` (Khu trọ thuộc sở hữu của 1 `LANDLORD`) → `Room` (Phòng trọ với `RoomStatus` độc lập).
  * `Meter` (Thiết bị đồng hồ điện/nước vật lý, mã serial, trạng thái thiết bị) ↔ `MeterInstallation` (Nhiệm kỳ lắp đặt của một `Meter` tại một `Room` với `installed_at`, `initial_reading`, `removed_at`, `final_reading`, ảnh bằng chứng 2 đầu) → `MeterReading` (Các lần ghi số gắn với `meter_installation_id`).
* **Khách thuê & Hợp đồng:**
  * `Tenant` & `TenantAccount` (Hồ sơ tài khoản khách thuê trong phạm vi một `LANDLORD`, là chủ sở hữu số dư `CreditLedger`).
  * `Contract` (Hợp đồng thuê gắn `Room` – `Tenant`, hỗ trợ gia hạn qua `previous_contract_id`, kèm danh sách người ở cùng `ContractOccupant` phục vụ tính định mức điện sinh hoạt) & `Handover` (Biên bản bàn giao `Move-in` / `Move-out` đính kèm chỉ số đồng hồ thời điểm giao nhận).
* **Hóa đơn, Điều chỉnh & Sổ cái Tài chính:**
  * `UtilityTariff` (Biểu giá điện/nước có hiệu lực theo thời gian) & `MasterUtilityBill` (Hóa đơn tổng nhà cung cấp EVN/Nước hàng tháng của cả khu trọ để đối chiếu trần thu hợp pháp và tách điện khu vực chung).
  * `Invoice` & `InvoiceLine` (Hóa đơn kỳ chứa đầy đủ **Financial Snapshot** bất biến) + `InvoiceAdjustment` (Chứng từ điều chỉnh tăng/giảm cho hóa đơn đã phát sinh thanh toán).
  * `TenantPaymentReport` (Thông báo khách khai đã chuyển khoản) ≠ `PaymentTransaction` (Giao dịch tiền thực đã xác thực) → `PaymentAllocation` (Bút toán phân bổ tiền từ giao dịch thực vào từng hóa đơn).
  * `CreditLedger` (Sổ cái số dư có của `TenantAccount`) ≠ `DepositTransaction` (Sổ giao dịch tiền đặt cọc gắn với `Contract`).
  * `Dispute` (Hồ sơ khiếu nại độc lập khỏi trạng thái `MeterReading`) & `AuditLog` (Nhật ký kiểm toán bất biến).

---

## 3. Đặc tả Chi tiết các Quy trình Nghiệp vụ Trọng tâm

### 3.1. Quản lý Lắp đặt, Thay thế Đồng hồ & Ghi số 4 Lớp
1. **Chuỗi liên kết chuẩn:** `Room (1) -> (N) MeterInstallation (N) <- (1) Meter`, và `MeterInstallation (1) -> (N) MeterReading`.
2. **Thay đồng hồ hỏng giữa kỳ:**
   * Đóng lượt lắp đặt cũ `INST-1`: chụp ảnh mặt số cuối (ví dụ `1.600 kWh`, đầu kỳ là `1.000 kWh` → chặng 1 tiêu thụ `600 kWh`), ghi ngày tháo & lý do, chuyển `INST-1 -> CLOSED`.
   * Mở lượt lắp đặt mới `INST-2` với đồng hồ mới: chụp ảnh mặt số đầu (`0 kWh`), chuyển `INST-2 -> ACTIVE`. Cuối kỳ chụp số `150 kWh` → chặng 2 tiêu thụ `150 kWh`.
   * Tổng sản lượng kỳ = `600 + 150 = 750 kWh`. Vì tính đơn điệu (`reading >= previous`) chỉ áp dụng **bên trong cùng một `MeterInstallation`**, chỉ số `0` của đồng hồ mới hoàn toàn hợp lệ.
   * *Điều kiện đảm bảo độ chính xác:* Bắt buộc có ảnh gốc + `SHA-256` đã `APPROVED` ở cả mốc đóng đồng hồ cũ lẫn mốc mở đồng hồ mới; cảnh báo nếu khoảng cách thời gian giữa tháo cũ và lắp mới vượt ngưỡng (tránh bỏ sót điện đấu tắt không qua công tơ); tách đúng theo mốc `Handover` nếu có đổi khách thuê xen giữa kỳ.
3. **Pipeline Đọc số 4 Lớp & Maker–Checker:**
   * *Lớp 1 (Client):* Đo độ mờ (Laplacian Variance) và lóa sáng trên Canvas trước khi tải lên.
   * *Lớp 2 (Storage & Vision AI):* Lưu ảnh gốc bất biến lên MinIO/S3, băm `SHA-256` tại Backend; gọi Vision AI qua Adapter nhận `raw_ai_reading` và `confidence_score`.
   * *Lớp 3 (Validation):* Chỉ đạt `AI_VERIFIED` khi `confidence >= 0.95` (ngưỡng mặc định MVP, có thể cấu hình), không sửa tay, `reading >= previous_reading_snapshot`, sản lượng `> 0` (khi phòng `OCCUPIED`), và không vượt ngưỡng bất thường (`<= 2.5x` trung bình 3 kỳ `APPROVED` gần nhất; nếu chưa đủ 3 kỳ lịch sử thì bỏ qua phép so sánh `2.5x`). Mọi trường hợp còn lại (kể cả chỉ số nhỏ hơn kỳ trước hoặc tiêu thụ bằng `0` khi khách về quê) đều chuyển vào `PENDING_REVIEW`.
   * *Lớp 4 (Maker–Checker):* Ảnh do `TENANT` gửi luôn phải được `LANDLORD` duyệt mới lên `APPROVED`. Mọi thao tác sửa số khác `raw_ai_reading` bắt buộc nhập lý do vào `AuditLog`.

### 3.2. Tính tiền Tháng lẻ (`DEC-01`) & Tuân thủ Pháp lý Giá Điện (`DEC-07`)
1. **Tiền thuê phòng & phí cố định tháng lẻ:**
   * Công thức mặc định: `Prorated Rent = (Monthly Rent / Calendar Days in Billing Month) * Actual Chargeable Days`.
   * Tự động xử lý chính xác tháng 28, 29 (năm nhuận), 30 và 31 ngày. Ngày nhận phòng (`Move-in`) và ngày trả phòng (`Move-out`) đều được tính gộp (`inclusive`: `end - start + 1`; hợp đồng bắt đầu và kết thúc cùng 1 ngày tính `1 ngày`). Nếu khách cũ trả phòng và khách mới nhận phòng trùng trong cùng 1 ngày dương lịch, hệ thống cảnh báo trên bản nháp `DRAFT` để Chủ trọ xác nhận phân bổ không thu trùng ngày đó.
   * Làm tròn tiền tệ dùng `BigDecimal` với quy tắc mặc định `RoundingMode.HALF_UP` đến `1 VND` (hỗ trợ cấu hình làm tròn hàng nghìn `1.000 VND`), lưu quy tắc làm tròn vào Snapshot hóa đơn. Chủ trọ được chỉnh giá trị ở `DRAFT` nhưng bắt buộc ghi `reason` vào `AuditLog`.
2. **Cách ly sản lượng điện/nước tháng lẻ bằng chỉ số bàn giao:**
   * Điện và nước **không bao giờ chia bình quân theo ngày**. Khách vào ngày `17/03` phải có bản ghi `MOVE_IN_HANDOVER` ngày `17/03` và chỉ trả tiền từ chỉ số đó trở đi; khách trả phòng ngày `12/06` chốt bản ghi `MOVE_OUT_HANDOVER` ngày `12/06`. Điện/nước phát sinh trong những ngày phòng trống/sửa chữa thuộc chi phí chủ nhà.
3. **Tuân thủ quy định giá điện nhà trọ Việt Nam (*Luật Điện lực 2024*, *Thông tư 60/2025/TT-BCT*, *Nghị định 133/2026/NĐ-CP*):**
   * Hệ thống hỗ trợ các phương thức tính giá: `REGULATED_RENTAL_ELECTRICITY` (cấp định mức bậc thang sinh hoạt 5 bậc theo tỷ lệ **4 người đã xác minh cư trú VÀ đã được kê khai với đơn vị Điện lực = 1 hộ định mức**, hoặc áp giá bán lẻ điện sinh hoạt **Bậc 2** cho toàn bộ sản lượng khi thuê dưới 12 tháng mà chưa kê khai đủ số người), `PROGRESSIVE_TIERED`, `FLAT`, `WATER_FLAT`, `WATER_TIERED`.
   * Hỗ trợ ghi nhận **Hóa đơn điện tổng hàng tháng (`MasterUtilityBill`)**: đối chiếu tổng kWh & tổng tiền EVN thu với tổng kWh & tổng tiền thu các phòng; tính toán phần điện khu vực chung (đèn hành lang, camera, máy bơm) để tách minh bạch thành `SERVICE_FEE` và cảnh báo ngay nếu tổng tiền điện thu người thuê vượt trần hóa đơn EVN.

### 3.3. Đối soát Thanh toán VietQR, Thanh toán Từng phần & `CreditLedger`
1. **Phân tách 3 khái niệm thanh toán:**
   * `TenantPaymentReport`: Lời báo đã chuyển khoản kèm ảnh chụp màn hình từ phía `TENANT` — **không làm thay đổi công nợ hóa đơn**.
   * `PaymentTransaction`: Dòng tiền thực đã xác minh (từ Webhook VietQR hợp lệ chữ ký HMAC hoặc `LANDLORD` xác nhận sao kê/tiền mặt), chống trùng bằng khóa duy nhất **`(provider, destination_bank_account, external_tx_id)`**.
   * `PaymentAllocation`: Bản ghi phân bổ số tiền cụ thể từ `PaymentTransaction` vào một `Invoice` (hỗ trợ nhiều đợt thanh toán nhỏ cộng dồn đến khi `PAID`, hoặc 1 giao dịch lớn phân bổ cho hóa đơn + phần dư chảy sang `CreditLedger`).
2. **Sổ cái `CreditLedger` thuộc về `TenantAccount`:**
   * Khi khách chuyển dư tiền hoặc được giảm trừ sau khiếu nại hóa đơn đã trả, hóa đơn đạt trạng thái `PAID` và khoản dư được ghi dương vào `CreditLedger` của `TenantAccount` (`PAYMENT_OVERPAYMENT_CREDIT` / `INVOICE_ADJUSTMENT_CREDIT`).
   * Khách chuyển sang phòng khác hoặc gia hạn hợp đồng mới vẫn giữ nguyên số dư Credit.
   * Các bút toán sử dụng/hoàn trả (`CREDIT_APPLIED_TO_INVOICE`, `CREDIT_REFUND`, `CREDIT_REVERSAL`) đều khóa dòng bi quan (`SELECT ... FOR UPDATE`) trên tài khoản Credit của khách thuê để chống tiêu trùng 2 lần và đảm bảo số dư không âm.

### 3.4. Khiếu nại 2 Tầng & Hiệu chỉnh Hóa đơn (`InvoiceAdjustment`)
1. **Khiếu nại chuẩn & ngoại lệ (`DEC-05`):**
   * Trong vòng **7 ngày** từ `published_at`: mở `Dispute` loại `STANDARD` (`OPEN`).
   * Sau **7 ngày** từ `published_at`: vẫn cho phép gửi yêu cầu hiệu chỉnh ngoại lệ `EXCEPTIONAL_LATE` (`LATE_REQUESTED`); Chủ trọ bắt buộc xét duyệt chấp nhận hoặc từ chối kèm lý do lưu vào `AuditLog`.
2. **Chiến lược hiệu chỉnh kế toán:**
   * *Hóa đơn `ISSUED` chưa thu đồng nào (`UNPAID`):* Hủy bỏ (`VOIDED`) hoặc thay bằng tờ hóa đơn mới (`SUPERSEDED` + `replaces_invoice_id`).
   * *Hóa đơn `ISSUED` đã thu một phần hoặc thu đủ (`PARTIALLY_PAID` / `PAID`):* **Giữ nguyên hóa đơn gốc ở `ISSUED`** và giữ nguyên các `PaymentTransaction` lịch sử; phát hành chứng từ **`InvoiceAdjustment`** (`CREDIT_NOTE` giảm tiền hoặc `DEBIT_NOTE` thu bổ sung) liên kết chặt với hóa đơn gốc và `Dispute`, tự động hạch toán khoản giảm trừ vào `CreditLedger` (hoặc hoàn tiền theo yêu cầu).

### 3.5. Hợp đồng (Move-in, Renewal, Move-out), `DepositTransaction` & `RoomStatus`
1. **Move-in (8 bước):** Tạo khách thuê → Tạo `Contract (DRAFT)` → Thiết lập giá thuê, cọc, kỳ hạn, người ở cùng → Ghi nhận thu cọc `DepositTransaction (INITIAL_COLLECTION)` → Chụp ảnh chốt số điện/nước `MOVE_IN_HANDOVER (APPROVED)` → Xác nhận điều khoản → Kích hoạt `Contract -> ACTIVE` đồng thời chuyển `Room: AVAILABLE -> OCCUPIED` trong 1 Transaction.
2. **Gia hạn (`Renewal`):** Tạo bản ghi `Contract` mới trỏ `previous_contract_id` về hợp đồng cũ để giữ nguyên lịch sử giá thuê cũ; thực hiện cặp bút toán kết chuyển cọc `RENEWAL_CARRYOVER_OUT` / `RENEWAL_CARRYOVER_IN` trong `DepositTransaction`.
3. **Move-out & Quyết toán Tiền cọc (9 bước):** Ghi nhận yêu cầu trả phòng/đến hạn → Chụp ảnh chốt điện/nước `MOVE_OUT_HANDOVER (APPROVED)` → Lập hóa đơn thanh lý cuối kỳ → Khấu trừ công nợ còn lại và chi phí hư hỏng tài sản (bắt buộc có mô tả + ảnh chụp bằng chứng + xác nhận của `LANDLORD`) qua các bút toán `DepositTransaction` → Hoàn trả cọc dư (`REFUND_TO_TENANT`) hoặc ghi nhận nợ còn thiếu trên hóa đơn cuối nếu cọc không đủ bù → Hoàn tất biên bản bàn giao mặt bằng → Đóng `Contract` (`ENDED` / `TERMINATED`) và chuyển `Room` sang `MAINTENANCE` hoặc `AVAILABLE`.
4. **Ranh giới độc lập:** Tiền cọc (`DepositTransaction`) và số dư có (`CreditLedger`) tuyệt đối không tự động cấn trừ chéo nhau. Phòng đang `MAINTENANCE` hoặc chưa xong biên bản bàn giao `Move-out Handover` không bao giờ được mở `AVAILABLE` hay nhận hợp đồng `ACTIVE` mới.
