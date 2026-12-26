# 02 — Container Architecture (C4 Level 2)

Tài liệu này mô tả các khối thực thi (Containers) cấu thành hệ thống **Smart Boarding House**, giao thức kết nối và ranh giới mạng giữa môi trường Client, Backend, Database và Object Storage.

---

## 1. Lựa chọn Kiến trúc: Modular Monolith
Đối với bài toán quản lý nhà trọ 5–30 phòng với yêu cầu khắt khe về **tính nhất quán giao dịch tài chính** (`Contract <-> Room`, `PaymentAllocation <-> Invoice <-> CreditLedger`), kiến trúc **Modular Monolith trên Spring Boot 3 (Java 21)** kết hợp **PostgreSQL** là lựa chọn kỹ thuật tối ưu nhất:
* Cho phép sử dụng **ACID Database Transactions** và khóa dòng bi quan (`SELECT ... FOR UPDATE`) ngay trong cùng một tiến trình mà không dính độ phức tạp và rủi ro lệch tiền của Distributed Transactions / Saga xuyên nhiều Microservices.
* Ranh giới giữa các mô-đun bên trong vẫn được tách bạch nghiêm ngặt để dễ kiểm thử độc lập và dễ bảo trì lâu dài.

---

## 2. Sơ đồ Kiến trúc Container (Container Diagram)

```mermaid
flowchart TB
    subgraph ClientBoundary["Client Tier (Browser on Mobile / Desktop)"]
        SPA["React + TypeScript SPA (UI, Camera Overlay & HTML5 Canvas Blur/Glare Check)"]
    end

    subgraph ServerBoundary["Application & Data Tier (Private Docker / Cloud Network)"]
        API["Spring Boot 3 / Java 21 API (Modular Monolith: Auth, Property, Contract, Metering, Billing, Payment, Audit)"]
        DB[("PostgreSQL 16 Database (Normalized Schema, Ledgers, Snapshots, Flyway Managed)")]
        MinIO[("MinIO / S3 Object Storage (Private Bucket: Original Meter & Evidence Photos)")]
    end

    subgraph ExternalBoundary["External Third-Party Services"]
        VisionAPI["Vision AI Provider API (Gemini / OpenAI Vision / OCR)"]
        WebhookProvider["VietQR Bank Webhook Service (SePay / Casso / Sandbox)"]
    end

    SPA -->|"1. JSON REST API & Multipart Image Upload (HTTPS + Bearer JWT)"| API
    SPA -->|"2. Tai anh xem truc tiep qua Short-lived Presigned GET URL (HTTPS)"| MinIO

    API -->|"3. JDBC / HikariCP (ACID Transactions, Row Locks, Flyway Validate)"| DB
    API -->|"4. S3 SDK PutObject & GeneratePresignedUrl (Internal / TLS)"| MinIO
    API -->|"5. Gui anh & nhan ket qua OCR co cau truc (HTTPS)"| VisionAPI
    WebhookProvider -->|"6. POST /api/v1/webhooks/payments kem HMAC-SHA256 Signature"| API
```

---

## 3. Trách nhiệm Kỹ thuật của Từng Container

### 3.1. `React + TypeScript SPA` (Frontend Web Application)
* **Vai trò:** Cung cấp giao diện vận hành cho `LANDLORD` (Dashboard phòng, duyệt ảnh 1 chạm, phát hành hóa đơn, quyết toán cọc) và giao diện di động tối giản cho `TENANT` (khung ngắm chụp công tơ, xem hóa đơn kèm ảnh gốc, mã VietQR, gửi khiếu nại).
* **Tiền kiểm chất lượng ảnh tại Client:** Sử dụng `HTML5 Canvas` tính nhanh độ sắc nét (phương sai Laplacian) và tỷ lệ điểm ảnh cháy sáng ngay trên thiết bị trong `< 50ms` để nhắc người dùng chụp lại nếu ảnh quá mờ, giúp giảm tải băng thông và chi phí gọi Vision AI.
* **Nguyên tắc bảo mật:** Giao diện ẩn/hiện nút bấm trên SPA chỉ phục vụ trải nghiệm người dùng (UX), **tuyệt đối không được coi là hàng rào bảo mật**.

### 3.2. `Spring Boot 3 / Java 21 API` (Backend Application)
* **Vai trò:** Trung tâm thực thi toàn bộ 22 quy tắc nghiệp vụ (`BR-01` – `BR-22`), xác thực người dùng, kiểm tra quyền sở hữu tài nguyên (Multi-tenant Authorization), tính toán tài chính bằng `BigDecimal`, băm `SHA-256` ảnh gốc, điều phối giao dịch DB và ghi `AuditLog`.
* **Quản lý Schema:** Chạy Flyway tự động khi khởi động để kiểm soát phiên bản cấu trúc bảng; cấu hình Hibernate cố định ở `spring.jpa.hibernate.ddl-auto=validate` (từ chối khởi động nếu Entity lệch với bảng SQL của Flyway).
* **Tác vụ nền nhẹ (`Spring @Scheduled`):** Chạy job hàng ngày quét các hóa đơn quá ngày `due_date` và hợp đồng sắp chạm `end_date` để tạo thông báo nhắc nhở mà không làm biến đổi cột trạng thái lưu trữ.

### 3.3. `PostgreSQL 16 Database` (Relational & Financial Store)
* **Vai trò:** Lưu trữ toàn bộ dữ liệu nghiệp vụ, metadata hình ảnh (`image_key`, `image_sha256`), Snapshot hóa đơn đã phát hành, sổ cái `CreditLedger`, `DepositTransaction`, `PaymentAllocation` và `AuditLog`.
* **Đảm bảo toàn vẹn ở tầng vật lý:** Sử dụng `Partial Unique Index`, `GiST Exclusion Constraint` (`btree_gist`), `FOREIGN KEY`, `CHECK` nội dòng và phân quyền DB Role chống sửa/xóa bảng `audit_logs`.
* **Không lưu trữ nhị phân nặng:** Cấm tuyệt đối lưu ảnh dưới dạng `BYTEA` / `BLOB` hay chuỗi `Base64` trong các bảng PostgreSQL.

### 3.4. `MinIO / S3-Compatible Object Storage` (Evidence Store)
* **Vai trò:** Lưu trữ bất biến (Write-Once-Read-Many ở tầng ứng dụng) toàn bộ tệp ảnh chụp công tơ gốc, ảnh hiện trạng hư hỏng tài sản, ảnh hóa đơn điện tổng EVN và ảnh chứng từ thanh toán.
* **Cô lập mạng:** Bucket luôn cấu hình `Private`. Quyền tải lên (`PutObject`) chỉ dành cho Backend API; quyền xem ảnh của người dùng cuối chỉ thực hiện sau khi Backend kiểm tra quyền sở hữu và cấp đường dẫn đọc tạm thời ngắn hạn (`Presigned GET URL`, hết hạn sau 5 phút) hoặc stream qua cổng kiểm soát.
