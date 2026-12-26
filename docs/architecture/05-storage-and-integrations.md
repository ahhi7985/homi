# 05 — Image Storage, Outbox Vision AI, Payment Dual-Ingestion & Electricity Compliance

Tài liệu này giải quyết dứt điểm 4 hạng mục kiến trúc cốt lõi trước khi thiết kế Database: **Lưu trữ Ảnh có Khóa ngoại Chặt & Thu hồi Ảnh mồ côi (`P1-01`, `P1-03`, `P2-03` — Deliverable 8)**, **Xử lý Vision AI Bất đồng bộ qua PostgreSQL Transactional Outbox (`P1-01` — Deliverable 9)**, **Kiến trúc Đối soát Thanh toán Tách 5 Thành phần Webhook + Polling cho SePay & Casso (`P0-02` — Deliverable 10)**, và **Động cơ Tuân thủ Pháp lý & Định mức Giá Điện (`P0-03` — Deliverable 12)**.

---

## 1. Lưu trữ Ảnh Bằng chứng, Liên kết Khóa ngoại & Dọn Ảnh Mồ côi (Deliverable 8)

### 1.1. Kiểm tra Ảnh tại Client chỉ mang tính Gợi ý UX (`P2-03`)
* Công cụ kiểm tra độ mờ (Laplacian) và độ lóa trên `HTML5 Canvas` của React SPA được định nghĩa rõ là **Advisory UX Helper** (kèm nút *"Vẫn tải ảnh này lên"* phòng trường hợp mặt kính đồng hồ cũ bị ố vàng làm thuật toán cảnh báo nhầm, và không cam kết cứng ngưỡng `< 50ms` trên mọi dòng điện thoại giá rẻ).
* **Backend là chốt chặn có thẩm quyền duy nhất:** Kiểm tra kích thước (`<= 10 MB`), kiểm tra Magic Bytes (`JPEG / PNG / WebP`), xóa EXIF khi gửi AI, và tính `SHA-256` từ luồng byte gốc.

### 1.2. Liên kết `ImageMetadata` có Cưỡng chế Khóa ngoại (`P1-03`)
Loại bỏ cách thiết kế đa hình lỏng lẻo `owner_type + owner_id` (vốn không thể đặt `FOREIGN KEY` chuẩn trong PostgreSQL). Qua so sánh 2 phương án:
* *Approach A (Typed Foreign Keys trực tiếp từ thực thể nghiệp vụ + bảng nối có kiểu cho quan hệ 1-N)* vs *Approach B (Bảng attachment dùng chung chứa 6 cột FK nullable + `CHECK num_nonnulls`)*.
* **Quyết định chọn Approach A:** Bảng `image_metadata` đóng vai trò kho đăng ký tệp ảnh chuẩn (`id PK`, `landlord_id NOT NULL FK`, `image_key UNIQUE`, `image_sha256 CHAR(64)`, `content_type`, `file_size`, `uploaded_by FK`, `uploaded_at`, `storage_status` [`UPLOADING` | `COMMITTED`], `image_variant` [`ORIGINAL` | `PROCESSED_ROI`], `parent_original_image_id FK`). Các bảng nghiệp vụ trỏ trực tiếp bằng **`FOREIGN KEY ... ON DELETE RESTRICT`**:
  * `meter_readings.original_image_id NOT NULL` (+ `roi_image_id` nullable)
  * `meter_installations.initial_image_id NOT NULL` & `final_image_id` nullable
  * `deposit_transactions.evidence_image_id` (bắt buộc `NOT NULL` qua `CHECK` khi `tx_type = 'DEDUCTION_DAMAGE'`)
  * `tenant_payment_reports.proof_image_id` & `master_utility_bills.bill_image_id`
  * `handover_images(handover_id FK, image_id FK ON DELETE RESTRICT)` và `dispute_images(dispute_id FK, image_id FK ON DELETE RESTRICT)` cho biên bản nhiều ảnh.
  * **Lợi ích:** PostgreSQL chặn cứng ở tầng vật lý mọi lệnh xóa bất kỳ ảnh nào đã gắn với bằng chứng nghiệp vụ (`BR-10`).

### 1.3. Cơ chế Upload 2 Pha & Phục hồi / Dọn Ảnh Mồ côi An toàn (`P1-01` — `ARCH-03`)
Giải quyết triệt để lỗi *"Upload MinIO thành công nhưng Transaction lưu PostgreSQL bị rớt giữa chừng tạo ra file mồ côi"*:
1. **Pha đăng ký trước (`Tx0` cực ngắn):** Trước khi đẩy byte lên MinIO, Backend sinh `UUID` và `image_key`, ghi trước 1 dòng `image_metadata` với `storage_status = 'UPLOADING'` và `orphan_eligible_after = NOW() + INTERVAL '24 hours'`.
2. **Pha tải tệp (Ngoài DB Transaction):** Stream byte ảnh gốc lên MinIO đồng thời tính `SHA-256`.
3. **Pha chốt bằng chứng (`Tx1` — có Retry tối đa 2 lần nếu lỗi kết nối DB tạm thời):** Cập nhật `image_metadata` sang `storage_status = 'COMMITTED'` (lưu `image_sha256`, `file_size`), tạo `MeterReading (SUBMITTED)` trỏ FK vào `image_id`, và chèn job vào bảng `ai_processing_outbox` **trong cùng một Transaction**.
4. **Job Dọn Ảnh Mồ côi An toàn (`OrphanStorageCleanupJob` chạy 1 lần/ngày):**
   * Chỉ xét các dòng `image_metadata` vẫn kẹt ở `storage_status = 'UPLOADING'` quá **24 giờ** (và đối chiếu chéo không có bất kỳ bảng nghiệp vụ nào tham chiếu tới `id`, cộng thêm `ON DELETE RESTRICT` bảo vệ).
   * Thực hiện `DeleteObject` trên MinIO rồi xóa dòng `UPLOADING` hết hạn; các file S3 không khớp bất kỳ dòng `COMMITTED` nào và có tuổi file `> 24 giờ` mới được thu hồi — đảm bảo **0% nguy cơ xóa nhầm bằng chứng thật**.

---

## 2. Xử lý Vision AI Bất đồng bộ qua PostgreSQL Transactional Outbox (`P1-01` — Deliverable 9)

Không giữ kết nối HikariCP trong lúc chờ AI và không cần cài đặt Kafka:
1. **Bảng hàng đợi bền vững `ai_processing_outbox`:** Ghi cùng `Tx1` với `MeterReading (SUBMITTED)`, gồm `id`, `meter_reading_id UNIQUE`, `status` (`PENDING`, `PROCESSING`, `COMPLETED`, `FAILED_FALLBACK`), `attempt_count`, `max_attempts` (mặc định `3`), `next_run_at`, `last_error`.
2. **Worker Nội bộ (`VisionAiOutboxWorker` trên Virtual Threads):**
   * *Bước Claim ngắn:* `SELECT * FROM ai_processing_outbox WHERE status = 'PENDING' AND next_run_at <= NOW() ORDER BY next_run_at ASC LIMIT 5 FOR UPDATE SKIP LOCKED` → đổi sang `PROCESSING` và đóng Transaction ngay.
   * *Bước Gọi AI (Ngoài DB Transaction):* Tải byte ảnh gốc từ MinIO, xóa sạch EXIF Metadata (`ARCH-07`), gọi `VisionAiPort.recognizeDigits(...)` với timeout `8s`.
   * *Bước Lưu Kết quả (`Tx2` ngắn):* Khóa dòng `MeterInstallation`, kiểm tra nếu `MeterReading` vẫn đang ở `SUBMITTED` (đảm bảo tính Idempotent nếu Chủ trọ đã vào duyệt tay trước đó!), chạy bộ kiểm tra `BR-11` (đơn điệu) + `BR-15` (Cold-start / sản lượng `= 0`) + `BR-16` (Maker–Checker), chuyển trạng thái đọc số sang `AI_VERIFIED` / `APPROVED` / `PENDING_REVIEW`, đánh dấu Outbox `COMPLETED`.
   * *Bước Retry & Fallback Vĩnh viễn:* Nếu lỗi mạng / `429` / `5xx`, tăng `attempt_count` với Exponential Backoff (`15s`, `60s`, `180s`). Sau lần thử thứ `3` vẫn thất bại, đánh dấu Outbox `FAILED_FALLBACK` và chuyển `MeterReading` sang **`PENDING_REVIEW`** kèm ghi chú lý do để Chủ trọ duyệt bằng mắt thường — không làm kẹt hóa đơn các phòng khác.

---

## 3. Kiến trúc VietQR, Webhook + Polling & Đối soát Thanh toán (`P0-02` — Deliverable 10)

Hệ thống tách rời 5 trách nhiệm hoàn toàn độc lập, tuyệt đối không gộp chung VietQR với Webhook và không giả định mọi nhà cung cấp đều dùng HMAC-SHA256:

```mermaid
flowchart LR
    QR["1. VietQrGenerator (EMVCo NAPAS247 Payload Builder)"]
    BankAcc["2. LandlordBankAccount (Tai khoan Ngan hang nhan tien)"]
    BankTx["3. Bank Transaction Source ( Core Banking Ledger )"]

    subgraph Ingestion["4. Dual-Mode Provider Notification & Polling Adapters"]
        SePayWH["SePayWebhookAdapter (Auth: Header Apikey)"]
        SePayPoll["SePayPollingAdapter (GET /v2/transactions, Bearer, 3 req/s limit, since_id)"]
        CassoWH["CassoV2WebhookAdapter (Auth: X-Casso-Signature HMAC-SHA512)"]
        CassoPoll["CassoPollingAdapter (GET /v2/transactions, Apikey/OAuth2, fromDate)"]
        ManualIn["ManualReconciliationInput (Landlord Cash / Statement Entry)"]
    end

    Recon["5. Central PaymentReconciliationService (Raw Event Log -> Dedup -> Match -> Lock -> Allocate -> CreditLedger)"]

    QR -.->|"Khach quet ma chuyen khoan"| BankAcc
    BankAcc --> BankTx
    BankTx --> SePayWH
    BankTx --> SePayPoll
    BankTx --> CassoWH
    BankTx --> CassoPoll

    SePayWH --> Recon
    SePayPoll --> Recon
    CassoWH --> Recon
    CassoPoll --> Recon
    ManualIn --> Recon
```

### 3.1. Đối chiếu Thông số Kỹ thuật Thực tế của SePay và Casso (Đã xác minh tài liệu hiện hành)

| Tiêu chí Kỹ thuật | Nhà cung cấp **SePay** (`sepay.vn` API v2) | Nhà cung cấp **Casso** (`casso.vn` Webhook V2 & API v2) |
| :--- | :--- | :--- |
| **Xác thực Webhook (`Webhook Auth`)** | Header `Authorization: Apikey <SEPAY_WEBHOOK_KEY>` (so sánh hằng thời gian `MessageDigest.isEqual` qua HTTPS). *Không dùng HMAC mặc định.* | Header `X-Casso-Signature: t=<timestamp>,v1=<hex>` ký bằng **`HMAC-SHA512`** trên chuỗi `t + "." + sortedJsonKeysAtoZ(data)` kèm kiểm tra chống phát lại `|now - t| <= 300s` *(hỗ trợ `secure-token` cho bản cũ)*. |
| **Định danh Giao dịch Chống trùng** | `(provider='SEPAY', accountNumber, external_tx_id = String.valueOf(id))` + lưu `referenceCode` ngân hàng (`FT...`). | `(provider='CASSO', bankSubAccId, external_tx_id = tid / id)`. |
| **Cơ chế Retry của Cổng Webhook** | Yêu cầu trả `200 OK` kèm `{"success": true}` trong `< 30s`; nếu lỗi sẽ tự retry **7 lần theo dãy Fibonacci (~33 phút)**. | Tự động retry khi không nhận được `2xx`; cần trả `200 OK` nhanh ngay sau khi lưu/đối soát idempotent. |
| **API Lịch sử Giao dịch (`Polling Adapter`)** | `GET https://userapi.sepay.vn/v2/transactions` với `Authorization: Bearer <TOKEN>`, hỗ trợ con trỏ **`since_id`**, `transaction_date_from/to`, `per_page <= 100`. | `GET https://oauth.casso.vn/v2/transactions` với `Authorization: Apikey <KEY>` hoặc `Bearer <OAuth2>`, phân trang `fromDate`, `page`, `pageSize`, `sort=ASC`. |
| **Giới hạn Tốc độ (`Rate Limits`)** | Giới hạn nghiêm ngặt **3 requests / giây / IP**; quá tải trả `HTTP 429` kèm header `Retry-After` / `x-sepay-userapi-retry-after`. | Giới hạn theo gói tài khoản; khuyến nghị dùng Webhook làm luồng chính, Polling định kỳ (mỗi 5–15 phút hoặc bấm nút *"Đồng bộ bù"*) làm luồng vét giao dịch sót. |

### 3.2. Chuỗi Xử lý Chuẩn của `PaymentReconciliationService`
1. **Authentication & Normalization:** Mỗi cổng có `WebhookAuthenticator` và `PollingClient` riêng biệt chuyển dữ liệu về chuẩn `NormalizedIncomingBankTx` (chỉ nhận chiều tiền vào `transferType == IN`).
2. **Preserve Original Event:** Lưu nguyên văn JSON gốc vào bảng `incoming_payment_events` để phục vụ kiểm toán khi cổng thanh toán thay đổi format.
3. **Deduplication (`BR-27`):** Kiểm tra khóa duy nhất `(provider, destination_bank_account, external_tx_id)` — dù giao dịch đến từ Webhook lần 1, Webhook retry lần 3 hay Polling quét lại cuối ngày cũng chỉ xử lý **đúng 1 lần duy nhất**.
4. **Matching & Canonical Locking (`BR-28` – `BR-30`):** Bóc tách `vietqr_reference` từ nội dung chuyển khoản. Nếu không khớp hóa đơn `ISSUED` nào → lưu `PaymentTransaction (UNMATCHED)` để Chủ trọ gán tay. Nếu khớp → khóa dòng theo đúng thứ tự `PaymentTransaction -> Invoice -> TenantAccount`, tạo `PaymentAllocation`, cập nhật `InvoicePaymentStatus` (`PARTIALLY_PAID` / `PAID`) và chuyển phần dư (nếu có) vào `CreditLedger`.
5. **Cách ly Tuyệt đối:** `TenantPaymentReport` không bao giờ đi vào cổng tạo `PaymentTransaction` (`BR-26`); trình giả lập thanh toán Demo chỉ chạy trong module `demo` cho khu trọ `is_demo = true` (`BR-38`).

---

## 4. Kiến trúc Tuân thủ Pháp lý & Tính Định mức Giá Điện (`P0-03` — Deliverable 12)

Căn cứ **Luật Điện lực 2024**, **Thông tư 60/2025/TT-BCT** (Điều 12, hiệu lực 02/12/2025) và **Nghị định 133/2026/NĐ-CP** (Điều 13):

### 4.1. Không Chia Định mức Mù quáng theo Tổng `ContractOccupant`
Hệ thống bổ sung bộ thuộc tính pháp lý bắt buộc trên Hợp đồng / Cấu hình điện của Phòng:
* `occupancy_category`: `HOUSEHOLD` (Hộ gia đình thuê độc lập) | `STUDENT_WORKER_SHARED` (Sinh viên, người lao động thuê ở) | `UNCONFIGURED`.
* `electricity_supply_contract_type`:
  * `DIRECT_UTILITY_CONTRACT`: Phòng/hộ thuê ký hợp đồng mua điện trực tiếp với EVN (Chủ trọ không thu lại tiền điện trên hóa đơn nhà trọ).
  * `LANDLORD_MASTER_METER_RESIDENTIAL`: Chủ trọ đứng tên 01 hợp đồng điện sinh hoạt tổng tại địa chỉ nhà trọ và thu lại theo công tơ nhánh từng phòng.
  * `NON_RESIDENTIAL_OTHER`: Mặt bằng kinh doanh/loại hình khác theo hợp đồng điện lực thực tế.
* `registered_occupants_count`: Chỉ đếm số thành viên trong `ContractOccupant` đã thỏa điều kiện **kê khai cư trú (tạm trú/thường trú) hợp lệ để đăng ký định mức với đơn vị điện lực**, kèm thời điểm `registration_verified_at`.
* `quota_eligibility_status`:
  1. `INDEPENDENT_HOUSEHOLD_QUOTA` (`quota_factor = 1.0` hộ — áp dụng khi đủ điều kiện hộ gia đình độc lập hoặc thuê `>= 12 tháng` đã đăng ký định mức hộ riêng).
  2. `PROPORTIONAL_DECLARATION_QUOTA` (`quota_factor = registered_occupants_count * 0.25` — cứ **4 người đủ điều kiện kê khai = 1 định mức hộ**, `1 người = 0.25`, `2 người = 0.50`, `3 người = 0.75`, `4 người = 1.00`, áp dụng nhân với độ rộng từng bậc của biểu giá điện sinh hoạt 5 bậc hiện hành).
  3. `UNDECLARED_UNDER_12M_TIER_2` (Khi hợp đồng `< 12 tháng` và Chủ trọ không kê khai được đầy đủ số người sử dụng điện: áp dụng đơn giá bán lẻ điện sinh hoạt **Bậc 2** cho toàn bộ sản lượng đo đếm của phòng theo đúng Khoản 5 Điều 12 *Thông tư 60/2025/TT-BCT*).
  4. `REQUIRES_LANDLORD_VERIFICATION` (Trạng thái mặc định khi tạo mới chưa khai báo — hệ thống **không tự đoán chính sách pháp lý**, bắt buộc Chủ trọ chọn và xác nhận phương thức khớp với hồ sơ đăng ký tại Điện lực trước khi xuất hóa đơn điện).

### 4.2. Biểu giá Đánh Phiên bản Theo Ngày & Kiểm soát Trần Hóa đơn Tổng
1. **Không Hard-code Giá Điện:** Toàn bộ bậc thang (hiện hành là 5 bậc sinh hoạt), đơn giá từng bậc và thuế suất VAT được lưu trong bảng `utility_tariffs` có `version_no`, `effective_from`, `effective_to` và `legal_decision_ref`. Khi Nhà nước điều chỉnh giá bán lẻ điện, Chủ trọ chỉ thêm phiên bản biểu giá mới với ngày hiệu lực mới mà không phải sửa code và không ảnh hưởng hóa đơn cũ.
2. **Kiểm soát Trần Thu Hợp pháp & Tách Điện Khu vực Chung (`BR-23`):**
   * Bảng `master_utility_bills` lưu tổng kWh và tổng số tiền (gồm VAT) trên hóa đơn điện lực tổng hằng tháng của khu trọ kèm ảnh hóa đơn EVN.
   * Hệ thống kiểm tra tổng tiền điện thu của tất cả các phòng dưới cùng công tơ tổng: nếu vượt tổng tiền hóa đơn EVN thì cảnh báo đỏ nguy cơ vi phạm hành chính (phạt 20–30 triệu VNĐ + hoàn trả kèm lãi theo *Nghị định 133/2026/NĐ-CP*).
   * Phần điện chênh lệch của khu vực dùng chung (`master_kwh - SUM(room_kwh)`: đèn hành lang, camera an ninh, máy bơm nước chung) được bóc tách minh bạch để Chủ trọ hạch toán vào phí dịch vụ vận hành cố định (`SERVICE_FEE`) theo thỏa thuận hợp đồng thay vì tự ý nâng giá `đ/kWh`.
