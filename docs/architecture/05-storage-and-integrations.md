# 05 — Technical Media Module, Lease-Safe Outbox, Casso V3 / SePay & Electricity Quota

Tài liệu này đặc tả chi tiết **Vòng đời Lưu trữ & Dọn Ảnh Mồ côi An toàn Đồng thời của Module `media` (Mục 5.1, 9.2, 9.3 — Required Document 9)**, **Hàng đợi Outbox Có Thu hồi Lease Khi Worker Sập (Mục 9.1 — Required Document 8)**, **Kiến trúc Tích hợp Casso Flow Open API V3 + SePay v2 & Chống Trùng Xuyên Cổng (Mục 4 — Required Document 7)**, và **Kiến trúc Minh chứng Kê khai Định mức Điện (Mục 6.4 — Required Document 12)**.

---

## 1. Module Kỹ thuật `media`, Tính Bất biến Phía Storage & Dọn Ảnh Mồ côi Chống Đua (Mục 5.1, 9.2, 9.3)

### 1.1. Bảo vệ Tính Bất biến Thực sự ở Tầng Hạ tầng MinIO / S3 (Mục 9.3)
Việc không viết hàm `overwrite()` trong Java interface `ObjectStoragePort` chỉ là bảo vệ ở tầng code ứng dụng, chưa đủ đảm bảo bất biến trên đĩa. Kiến trúc yêu cầu cấu hình bảo vệ trực tiếp phía Object Storage:
1. **Private Bucket & Block Public Access 100%:** Cấm mọi truy cập nặc danh.
2. **Ghi có điều kiện (`Conditional Object Creation`):** Mọi lệnh `PutObject` của ảnh bằng chứng dùng khóa `UUID` duy nhất kèm điều kiện **`If-None-Match: "*"`** — S3/MinIO từ chối ngay ở tầng giao thức nếu khóa đã tồn tại. Khi Client retry cùng một lượt upload hợp lệ, Backend kiểm tra khớp mã băm `SHA-256` của đối tượng đã lên thay vì ghi đè.
3. **Phân tách Quyền IAM Tối thiểu (`Least-Privilege Storage Policy`):** Tài khoản S3/MinIO dùng cho luồng Web API runtime chỉ được cấp `s3:PutObject` và `s3:GetObject`, **không có quyền `s3:DeleteObject` trên các đối tượng bằng chứng đã chốt**; quyền xóa đối tượng mồ côi chỉ giới hạn nghiêm ngặt cho tiến trình dọn dẹp theo trạng thái `DELETING`.
4. **Bucket Versioning & Object Lock:** Bật `Bucket Versioning` trên môi trường Production (và hỗ trợ `S3 Object Lock` chế độ Governance/Compliance nơi nhà cung cấp hỗ trợ) để bảo vệ vĩnh viễn ảnh gốc (`ORIGINAL`), luôn lưu tách rời khỏi ảnh vùng cắt (`PROCESSED_ROI`).

### 1.2. Máy Trạng thái Lưu trữ Ảnh & Dọn Ảnh Mồ côi An toàn Đồng thời (Mục 9.2)
Bảng `image_metadata` (thuộc module `media`) quản lý cột `storage_status` với 4 trạng thái khóa chặt để **không bao giờ xảy ra Race Condition giữa một luồng đang Commit muộn và một luồng đang Xóa ảnh mồ côi**:

`UPLOADING` → `COMMITTED` *(thành công gắn vào nghiệp vụ)* **HOẶC** `UPLOADING` → `DELETING` → `DELETED` *(thu hồi ảnh mồ côi quá hạn)*

1. **`Tx0` (Khởi tạo Lease tải lên):** Ghi dòng `image_metadata` với `storage_status = 'UPLOADING'` và `upload_lease_expires_at = NOW() + INTERVAL '24 hours'`.
2. **Upload S3 ngoài DB Tx:** Tải byte lên MinIO/S3 với `If-None-Match: "*"` và tính `SHA-256` trên Backend.
3. **`Tx1` (Chốt bằng chứng có khóa dòng):** `SELECT * FROM image_metadata WHERE id = ? FOR UPDATE`. **Chỉ cho phép chuyển sang `COMMITTED` nếu `storage_status == 'UPLOADING'`** (nếu đã bị chuyển sang `DELETING`/`DELETED` do quá hạn 24h thì từ chối an toàn, không tạo khóa ngoại trỏ vào ảnh đang xóa!).
4. **Quy trình 6 bước của `OrphanStorageCleanupJob`:**
   * *Bước 1 & 2:* Chạy `SELECT * FROM image_metadata WHERE storage_status = 'UPLOADING' AND upload_lease_expires_at < NOW() LIMIT 50 FOR UPDATE SKIP LOCKED`.
   * *Bước 3:* Kiểm tra xác nhận không có bất kỳ bản ghi nghiệp vụ `COMMITTED` nào tham chiếu tới `image_id` (được bảo vệ kép bởi `FOREIGN KEY ... ON DELETE RESTRICT`).
   * *Bước 4:* Cập nhật `storage_status = 'DELETING'`, ghi `cleanup_claimed_by`, `cleanup_claimed_at` và **COMMIT khóa chiếm quyền xóa** (từ giây này không một `Tx1` trễ nào có thể dùng ảnh này nữa).
   * *Bước 5:* Gọi S3/MinIO xóa đối tượng vật lý ngoài DB Transaction.
   * *Bước 6:* Cập nhật `storage_status = 'DELETED'` và `deleted_at = NOW()`.

---

## 2. Transactional Outbox Có Cơ chế Thu hồi Lease Khi Worker Sập (Mục 9.1 — Required Document 8)

Giải quyết triệt để rủi ro một tiến trình worker bị sập nguồn (`OOM` / `SIGKILL`) ngay sau khi vừa chuyển job sang `PROCESSING`:

### Cấu trúc Bảng Hàng đợi `ai_processing_outbox`
* `id` (`UUID`), `meter_reading_id` (`UUID UNIQUE` — khóa chống tạo trùng job cho cùng 1 lần đọc số).
* `idempotency_key` (`VARCHAR UNIQUE`), `status` (`PENDING`, `PROCESSING`, `COMPLETED`, `FAILED_FALLBACK`).
* `worker_claim_id` (`VARCHAR`), `locked_at` (`TIMESTAMPTZ`), **`lease_expires_at` (`TIMESTAMPTZ`)**.
* `attempt_count` (`INT`), `max_attempts` (`INT DEFAULT 3`), `next_run_at` (`TIMESTAMPTZ`), `last_error` (`TEXT`).

### Cơ chế Thu hồi Lease & Chống Ghi Trùng (`Idempotent Reclaim`)
1. **Truy vấn Claim & Reclaim:** Worker lấy các job thỏa mãn:
   `(status = 'PENDING' AND next_run_at <= NOW()) OR (status = 'PROCESSING' AND lease_expires_at < NOW())`
   với `FOR UPDATE SKIP LOCKED`. Khi nhận job, worker gán `status = 'PROCESSING'`, `worker_claim_id = instanceUuid`, `locked_at = NOW()`, **`lease_expires_at = NOW() + INTERVAL '45 seconds'`** (lớn hơn đáng kể so với `ReadTimeout 8s` của Vision AI) và tăng `attempt_count` (nếu `attempt_count > max_attempts` thì chuyển thẳng sang `FAILED_FALLBACK` + đưa `MeterReading` về `PENDING_REVIEW`).
2. **Bảo vệ Idempotent khi Worker khác thu hồi job cũ:** Khi `Tx2` ghi kết quả AI vào DB, nó khóa dòng `MeterInstallation` và kiểm tra điều kiện: **chỉ cập nhật kết quả AI nếu `MeterReading.status == 'SUBMITTED'` VÀ chưa có kết quả chốt**. Nếu worker cũ thực chất đã kịp commit ngay trước khi đứt mạng hoặc Chủ trọ đã vào duyệt tay lên `APPROVED`, worker mới chỉ đánh dấu Outbox `COMPLETED` và thoát ra êm ái — **tuyệt đối không tạo bản ghi đọc số thứ hai hay dòng `AuditLog` trùng lặp**.

---

## 3. Tích hợp Casso Flow Open API V3, SePay v2 & Chống Trùng Xuyên Cổng (Mục 4 — Required Document 7)

### 3.1. Nâng cấp Casso Lên Chuẩn **Casso Flow Open API V3** (Mục 4.1)
Qua kiểm tra tài liệu chính thức của Casso (`casso.vn`), nền tảng cũ `oauth.casso.vn/v2` đã có lộ trình ngừng hỗ trợ. Kiến trúc chốt sử dụng **Casso Flow Open API V3** cho mọi luồng đồng bộ mới:
* **Base Endpoint Polling V3:** `GET https://openapi.casso.vn/flow/v3/transactions` (lọc `fromDate`, `toDate`, `page`, `pageSize`, `sort=ASC`) và `GET /flow/v3/transactions/{id}`.
* **Cơ chế Xác thực API V3:** Sử dụng cặp `app_id` & `app_secret` trên Casso Open Platform để đổi lấy **Bearer JWT Access Token ngắn hạn (~15 phút)** tự động làm mới trong bộ nhớ đệm, gửi qua header `Authorization: Bearer <access_token>` (không viết mới bộ Polling nào bám vào V2 cũ).
* **Xác thực Webhook & Tương thích chuyển tiếp:** Hỗ trợ cấu hình Webhook từ Casso Flow xác thực chữ ký số `X-Casso-Signature: t=<timestamp>,v1=<hex>` (`HMAC-SHA512` trên `t + "." + sortedJsonData`, kiểm tra chống phát lại `|now - t| <= 300s`). Chỉ giữ bộ đọc header `secure-token` dưới dạng cờ tương thích chuyển tiếp tùy chọn nếu Chủ trọ đang có sẵn cấu hình Webhook V2 cũ chưa kịp đổi.

### 3.2. Đặc tả Xác thực & Giới hạn Thực tế của **SePay API v2** (Mục 4.2)
* Không giả định mọi giao dịch ngân hàng (như nộp tiền mặt tại quầy không qua kênh online hoặc một số giao dịch nội bộ đặc thù) đều bắn Webhook.
* **SePay Webhook:** Xác thực header `Authorization: Apikey <SEPAY_WEBHOOK_KEY>` hằng thời gian; trả `200 OK` kèm `{"success": true}` trong `< 30s`; chịu được 7 lần retry theo dãy Fibonacci (~33 phút).
* **SePay Polling:** `GET https://userapi.sepay.vn/v2/transactions` (`Authorization: Bearer <TOKEN>`), dùng con trỏ **`since_id`** + cửa sổ thời gian và phân trang `per_page <= 100`, khống chế tốc độ gọi từ phía Client `<= 1 req/s` để tuân thủ tuyệt đối trần **3 requests/giây/IP** (tôn trọng `HTTP 429` & header `Retry-After`).

### 3.3. Tách Biệt 4 Định danh Giao dịch & Chống Cộng Trùng Xuyên Cổng (Mục 4.3 — `BR-27`)
Hệ thống lưu tách bạch 4 trường định danh trên sự kiện và giao dịch thanh toán:
1. `provider_event_id`: Mã sự kiện thông báo riêng của một lần gửi từ cổng thanh toán.
2. `external_tx_id`: Mã bản ghi giao dịch nội bộ của nhà cung cấp đó (`sepay.id` hoặc `casso.id`).
3. `bank_transaction_reference`: Mã tham chiếu gốc của ngân hàng lõi (`referenceCode` / `tid` dạng `FT...`, có thể rỗng ở một số kênh chuyển khoản).
4. `destination_bank_account`: Số tài khoản / VA ngân hàng thực tế nhận tiền của Chủ trọ.

**Chiến lược 4 Lớp Ngăn chặn Cộng tiền Kép Giữa SePay và Casso:**
1. **Một cổng tự động chính mặc định:** Mỗi `LandlordBankAccount` chỉ được kích hoạt **01 nhà cung cấp thu tự động chính (`primary_provider`)** tại một thời điểm; cổng thứ hai (nếu có) chỉ dùng để đối chiếu kiểm tra hoặc chuyển mạch dự phòng có kiểm soát.
2. **Chống trùng tuyệt đối trong cùng nhà cung cấp:** Khóa cứng `UNIQUE(provider, provider_event_id)` trên `incoming_payment_events` và `UNIQUE(provider, destination_bank_account, external_tx_id)` trên `payment_transactions`.
3. **Phát hiện trùng xuyên cổng qua mã ngân hàng gốc:** Khi `bank_transaction_reference` có giá trị ổn định từ ngân hàng, nếu phát hiện một bản ghi từ cổng khác có cùng `(destination_bank_account, bank_transaction_reference)` (hoặc cùng số tài khoản nhận + cùng số tiền + cùng khung giờ giao dịch gần kề khi thiếu mã `FT`), hệ thống **nghiêm cấm tự động cộng tiền/tạo Credit** mà chuyển ngay bản ghi nghi vấn sang trạng thái **`MANUAL_REVIEW`** giữ nguyên payload gốc để Chủ trọ kiểm tra.
4. **Cấm khớp mờ tự động (`No Automatic Fuzzy Allocation`):** Không bao giờ tự động phân bổ tiền dựa trên đoán tên gần giống hay số tiền gần giống khi nội dung chuyển khoản không khớp mã tham chiếu hóa đơn chuẩn xác.

---

## 4. Kiến trúc Minh chứng Kê khai Định mức Điện với Nhà cung cấp (Mục 6.4 — `BR-22`)

Để tránh việc tự động cấp định mức điện sai pháp luật chỉ vì có tên người ở trong `ContractOccupant` hoặc chỉ mới kiểm tra CCCD nội bộ, kiến trúc phân tách rõ 3 tầng dữ liệu trên từng thành viên cư trú và hợp đồng:
1. **Xác minh cư trú nội bộ:** `residency_verified_at` (Chủ trọ đã kiểm tra giấy tờ tạm trú/thường trú).
2. **Minh chứng đã kê khai với Đơn vị Điện lực:** `declared_to_supplier_at` (thời điểm Chủ trọ đã nộp danh sách kê khai người sử dụng điện với Điện lực địa phương) và `electricity_supplier_declaration_reference` (mã hồ sơ / biên nhận kê khai hoặc tài liệu đính kèm).
3. **Trạng thái hưởng định mức (`quota_eligibility_status`):** Chỉ những người ở thỏa mãn đủ điều kiện thời hạn thuê, cư trú VÀ đã được xác nhận kê khai với đơn vị bán lẻ điện mới được cộng `0.25` định mức hộ/người vào phép tính bậc thang *Thông tư 60/2025/TT-BCT*; toàn bộ thông số minh chứng này được chụp cứng vào `calculation_snapshot` của từng hóa đơn.
