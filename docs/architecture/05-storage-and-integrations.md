# 05 — Private Image Storage & External Integrations Architecture

Tài liệu này đặc tả kiến trúc lưu trữ ảnh bằng chứng gốc ngoài PostgreSQL (MinIO / S3) và kiến trúc Adapter cô lập cho **Vision AI** cùng **VietQR Payment Provider**.

---

## 1. Kiến trúc Lưu trữ Ảnh Bằng chứng Riêng tư (Mục 2.2)

### 1.1. Nguyên tắc Tuyệt đối: Zero BLOB / Base64 trong PostgreSQL
* PostgreSQL **chỉ lưu bảng `image_metadata`**, tuyệt đối không lưu dữ liệu nhị phân ảnh.
* Môi trường Local / Development sử dụng **MinIO** (tương thích 100% giao thức AWS S3 API v4); môi trường Production chuyển sang **AWS S3 / Cloudflare R2 / MinIO Cluster** chỉ bằng cách đổi biến môi trường cấu hình endpoint & credentials mà không sửa một dòng code nào.

### 1.2. Đặc tả Metadata Hình ảnh & Bất biến Bằng chứng Gốc
Mỗi bản ghi `ImageMetadata` lưu trữ đầy đủ:
* `id` (`UUID`), `landlord_id` (`UUID` — phục vụ kiểm tra cô lập thuê bao nhanh).
* `image_key` (Đường dẫn khóa bất biến trên bucket: `{env}/landlords/{landlordId}/{purpose}/{yyyy-MM}/{uuid}-orig.{ext}`).
* `image_sha256` (Chuỗi hex 64 ký tự tính trực tiếp tại Backend từ luồng byte gốc).
* `content_type` (`image/jpeg`, `image/png`, `image/webp`), `file_size` (bytes).
* `uploaded_at`, `uploaded_by` (`User.id`).
* `purpose` (`METER_READING`, `METER_INSTALLATION`, `METER_REMOVAL`, `DAMAGE_EVIDENCE`, `TENANT_PAYMENT_PROOF`, `MASTER_UTILITY_BILL`).
* `image_variant` (`ORIGINAL` | `PROCESSED_ROI`) và `parent_original_image_id` (nullable; nếu hệ thống tạo ảnh cắt khung `PROCESSED_ROI` để gửi AI thì bản cắt này lưu thành khóa riêng và trỏ về ảnh `ORIGINAL` — **không bao giờ ghi đè lên khóa `ORIGINAL`**).
* `related_meter_reading_id` (hoặc khóa tham chiếu nghiệp vụ tương ứng).

### 1.3. Thực thi 7 Yêu cầu Bảo mật Hình ảnh Bắt buộc

| STT | Yêu cầu | Giải pháp Kỹ thuật Cưỡng chế |
| :--- | :--- | :--- |
| **1 & 2** | **Bảo toàn ảnh gốc, cấm ghi đè** | Mỗi lần upload sinh `UUID` mới trong `image_key`; Adapter `ObjectStoragePort` không cung cấp hàm `overwrite(existingKey)` cho tầng nghiệp vụ; ảnh cắt/tăng sáng luôn lưu ở khóa `-roi` tách biệt. |
| **3** | **Tính `SHA-256` tại Backend** | Sử dụng `DigestInputStream` (`MessageDigest.getInstance("SHA-256")`) bọc trực tiếp trên luồng byte upload tại Spring Boot trước khi đẩy sang MinIO/S3; không tin tưởng mã hash do Client tự gửi lên. |
| **4 & 7** | **Cấm truy cập công khai & Kiểm tra quyền trước khi trả ảnh** | Bucket MinIO/S3 bật `Block Public Access` hoàn toàn. Client muốn xem ảnh phải gọi `GET /api/v1/images/{imageId}/access-url`; Backend kiểm tra `OwnershipGuard` (Chủ trọ sở hữu khu trọ đó hoặc Người thuê sở hữu hợp đồng gắn với ảnh đó) rồi mới cấp quyền đọc. |
| **5** | **Đường dẫn truy cập tạm thời an toàn** | Sau khi xác thực quyền, Backend ký **Presigned GET URL** có thời hạn ngắn (`TTL = 300 giây / 5 phút`), khóa cứng HTTP method `GET` và đúng `image_key`. *(Lưu ý kỹ thuật Docker: Cấu hình `public-presign-endpoint` riêng với `internal-s3-endpoint` để chữ ký Host header của S3 v4 hợp lệ khi trình duyệt người dùng truy cập qua `localhost:9000` hoặc domain CDN).* |
| **6** | **Kiểm tra chặt định dạng & dung lượng** | Giới hạn Multipart upload `<= 10 MB`; kiểm tra **Magic Bytes đầu file** (`FF D8 FF` cho JPEG, `89 50 4E 47` cho PNG, `RIFF....WEBP` cho WebP) thay vì chỉ tin vào đuôi tên file hay header `Content-Type` do Client khai báo. |

---

## 2. Kiến trúc Adapter cho Vision AI (`VisionAiPort`)

### 2.1. Tách biệt Giao diện Cổng (Hexagonal Port)
Logic nghiệp vụ trong module `metering` chỉ giao tiếp qua interface chuẩn:
* **Input:** Luồng byte ảnh đồng hồ + loại đồng hồ (`ELECTRICITY` / `WATER`) + số chữ số kỳ vọng (`max_digits`).
* **Output (`VisionRecognitionResult`):** `recognizedDigits` (chuỗi số), `overallConfidence` (`0.00` – `1.00`), `uncertainDigitIndexes`, `detectedIssue` (`NONE`, `BLURRY`, `GLARE`, `ROTATING_WHEEL`, `NOT_A_METER`, `PROVIDER_UNAVAILABLE`).

### 2.2. Các Adapter Triển khai & Cơ chế Chịu lỗi (Graceful Degradation)
1. **`MultimodalLlmVisionAdapter` (Production / Staging):** Gọi API mô hình thị giác (ví dụ Gemini Vision / OpenAI Vision) với JSON Schema ép kiểu đầu ra nghiêm ngặt, đặt `ConnectTimeout = 3s`, `ReadTimeout = 8s`.
2. **`DeterministicDemoVisionAdapter` (Local Test & Demo Fallback):** Cho phép chạy kiểm thử tự động và Demo ổn định ngay cả khi môi trường không cấu hình API Key bên ngoài.
3. **Không làm gián đoạn vận hành:** Nếu Adapter gặp lỗi mạng, rate-limit `429` hoặc timeout, Adapter bắt ngoại lệ và trả về `PROVIDER_UNAVAILABLE (confidence = 0.0)` — `MeterReadingWorkflowService` tự động lưu bản ghi vào trạng thái `PENDING_REVIEW` kèm ảnh gốc để Chủ trọ duyệt bằng mắt thường.

---

## 3. Kiến trúc Adapter Thanh toán VietQR & Webhook (`VietQrPaymentPort`)

### 3.1. Sinh Mã VietQR Chuẩn Napas247
* Khi hóa đơn chuyển sang `ISSUED` (hoặc sau khi trừ một phần thanh toán), hệ thống sinh mã tham chiếu ngắn gọn, duy nhất, không dấu: `SBH{InvoiceShortCode}` (ví dụ `SBH2704P101A`).
* `VietQrPaymentPort` tạo chuỗi payload chuẩn EMVCo / VietQR động chứa: Mã BIN ngân hàng của Chủ trọ, Số tài khoản nhận, **Số tiền còn phải thu (`outstanding_amount`)**, và Nội dung chuyển khoản chứa `vietqr_reference`.

### 3.2. Xác thực Webhook & Chống Trùng Tuyệt đối
1. **Cô lập nhà cung cấp:** Hỗ trợ Adapter cho cổng đọc biến động số dư phổ biến tại Việt Nam (như SePay / Casso) và `DemoWebhookSimulatorAdapter` (chỉ mở trong phạm vi `is_demo = true`).
2. **Xác thực nguồn gọi:** Kiểm tra chữ ký `HMAC-SHA256` trên raw request body bằng khóa bí mật riêng của Webhook (`WEBHOOK_HMAC_SECRET`); từ chối `401 Unauthorized` và ghi cảnh báo bảo mật nếu sai chữ ký.
3. **Khóa Idempotency 3 thành phần:** Sử dụng `(provider, destination_bank_account, external_tx_id)` làm khóa duy nhất cấp Database (`BR-15`). Nếu cổng thanh toán retry cùng một giao dịch, hệ thống nhận diện trùng khóa và trả ngay `200 OK` mà không thực hiện phân bổ tiền lần thứ hai.
