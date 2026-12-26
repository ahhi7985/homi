# 06 — Logging, Error Handling, Monitoring & Deployment Architecture

Tài liệu này quy định tiêu chuẩn vận hành hệ thống (Observability, Error Handling) và kiến trúc triển khai từ môi trường Local Docker Compose đến Production cho **Smart Boarding House**.

---

## 1. Chiến lược Ghi Log, Truy vết & Bảo vệ Dữ liệu Nhạy cảm (Logging Strategy)

1. **Mã Truy vết Xuyên suốt (`X-Correlation-Id`):**
   * Một `ServletFilter` ở đầu chuỗi request đọc header `X-Correlation-Id` (hoặc tự sinh `UUID` mới nếu chưa có), gắn vào `MDC` (Mapped Diagnostic Context) của SLF4J và trả lại trong Response Header.
   * Cùng mã `correlation_id` này được truyền thẳng xuống bảng **`audit_logs`** (`BR-22`), giúp truy ngược chính xác từ một dòng chỉnh sửa tiền trong Database ra toàn bộ log kỹ thuật của HTTP request đó.
2. **Che giấu Dữ liệu Nhạy cảm (`PII & Secret Masking`):**
   * Nghiêm cấm ghi ra log: mật khẩu, JWT token, Refresh cookie, `WEBHOOK_HMAC_SECRET`, khóa truy cập S3/MinIO, API key của Vision AI, hoặc số CCCD đầy đủ của người thuê (chỉ log 3 số cuối nếu cần debug).

---

## 2. Xử lý Lỗi Chuẩn hóa (`RFC 7807 ProblemDetail`)

Ứng dụng sử dụng một `@RestControllerAdvice` tập trung trả về định dạng chuẩn **RFC 7807 (`application/problem+json`)** với bảng mã lỗi nghiệp vụ tường minh, tuyệt đối không để lộ Stack Trace, tên bảng SQL hay cấu trúc nội bộ ra phía Client:

| Tình huống Lỗi | HTTP Status | Mã `errorCode` tiêu biểu | Hành vi Hệ thống |
| :--- | :---: | :--- | :--- |
| Dữ liệu đầu vào sai cú pháp / định dạng ảnh không hợp lệ | `400 / 415` | `VALIDATION_ERROR`, `UNSUPPORTED_IMAGE_FORMAT` | Trả danh sách trường lỗi cụ thể để UI hiển thị ngay bên dưới ô nhập. |
| Chưa đăng nhập hoặc JWT hết hạn / sai chữ ký Webhook | `401` | `UNAUTHORIZED`, `INVALID_WEBHOOK_SIGNATURE` | Yêu cầu làm mới token hoặc từ chối xử lý Webhook giả mạo. |
| Truy cập tài nguyên thuộc khu trọ/người thuê khác | `403 / 404` | `RESOURCE_NOT_FOUND` | Trả `404` cho tài nguyên theo UUID để chống dò quét sự tồn tại của dữ liệu thuê bao khác (`BR-21`). |
| Vi phạm máy trạng thái hoặc quy tắc nghiệp vụ bất biến | `409 Conflict` | `ROOM_NOT_AVAILABLE`, `OPEN_DISPUTE_BLOCKS_ISSUANCE`, `ACTIVE_METER_ALREADY_EXISTS`, `IMMUTABLE_ISSUED_INVOICE` | Rollback toàn bộ Transaction, trả thông báo tiếng Việt rõ nguyên nhân nghiệp vụ. |
| Xung đột đồng thời / Lỗi hạ tầng ngoài dự kiến | `500 / 503` | `INTERNAL_ERROR` | Log đầy đủ kèm `correlation_id` ở mức `ERROR` phía Server; trả thông báo an toàn kèm `correlationId` cho Client. |

---

## 3. Giám sát Sức khỏe & Đối soát Nội bộ (Monitoring & Health Checks)

* **Readiness & Liveness Probes (`Spring Boot Actuator`):**
  * `/actuator/health/liveness`: Xác nhận JVM và Web Server hoạt động bình thường.
  * `/actuator/health/readiness`: Kiểm tra kết nối thực tế tới **PostgreSQL** (`SELECT 1`) và kiểm tra sự tồn tại của bucket riêng tư trên **MinIO / S3**. Chỉ mở `/actuator/health` cho hạ tầng kiểm tra, khóa mọi endpoint Actuator nhạy cảm khác.
* **Kiểm tra Nhất quán Tài chính Định kỳ (Financial Integrity Sanity Check):**
  * Một tác vụ kiểm toán đọc (read-only) chạy hàng đêm đối chiếu bất biến:
    1. Với mọi `Invoice (ISSUED)`: `paid_amount == SUM(active PaymentAllocations) + SUM(applied CreditLedger entries)`.
    2. Với mọi `TenantAccount`: `cached_credit_balance == SUM(signed CreditLedger entries)`.
  * Nếu phát hiện bất kỳ độ lệch nào khác `0`, ghi log cảnh báo mức `CRITICAL` ngay lập tức để kiểm tra.

---

## 4. Kiến trúc Triển khai (Local Development vs Production Deployment)

```mermaid
flowchart LR
    subgraph LocalDev["Local Development & CI (Docker Compose)"]
        DevFrontend["Vite Dev Server / React Build (:5173)"]
        DevBackend["Spring Boot App (:8080, profile=dev)"]
        DevPG[("PostgreSQL 16 Container (:5432 + Volume)")]
        DevMinIO[("MinIO Container (:9000 API / :9001 Console + Volume)")]

        DevFrontend --> DevBackend
        DevBackend --> DevPG
        DevBackend --> DevMinIO
    end

    subgraph ProdEnv["Production Target (Single VPS / Cloud Container Platform)"]
        ReverseProxy["Nginx / Cloud Load Balancer (HTTPS TLS 1.3, Rate Limit, Static SPA)"]
        ProdBackend["Spring Boot Container (profile=prod, Non-root JVM 21)"]
        ProdPG[("Managed PostgreSQL 16 (Automated Daily Backups & WAL)")]
        ProdS3[("Private S3 / R2 / MinIO Bucket (Versioning Enabled)")]

        ReverseProxy --> ProdBackend
        ProdBackend --> ProdPG
        ProdBackend --> ProdS3
    end
```

### Quy tắc Quản lý Cấu hình & Bí mật (Configuration & Secrets Hygiene)
1. **12-Factor Environment Variables:** Toàn bộ chuỗi kết nối DB, tài khoản MinIO/S3, `JWT_SECRET`, `VISION_AI_API_KEY`, `WEBHOOK_HMAC_SECRET` đều đọc từ biến môi trường.
2. **Fail-Fast khi Thiếu Secret ở Production:** Ở profile `prod`, ứng dụng từ chối khởi động ngay lập tức nếu `JWT_SECRET` hoặc `WEBHOOK_HMAC_SECRET` bị bỏ trống hoặc dùng giá trị mẫu của môi trường `dev`.
3. **Sao lưu & Phục hồi (Backup Strategy):**
   * PostgreSQL: Sao lưu định kỳ hàng ngày (`pg_dump` / Managed Automated Snapshot) để bảo vệ sổ cái tài chính.
   * Object Storage: Bật `Bucket Versioning` trên Production để bảo vệ tuyệt đối kho ảnh bằng chứng công tơ trước mọi thao tác xóa nhầm ở tầng hạ tầng.
