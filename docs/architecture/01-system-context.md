# 01 — Final Technology Decisions & System Context Architecture (C4 Level 1)

Tài liệu này chốt **phiên bản công nghệ chính xác (`P0-01` — Deliverable 1)** dựa trên lịch hỗ trợ bảo mật thực tế và định nghĩa **Sơ đồ Ngữ cảnh Hệ thống C4 Level 1 (Deliverable 2)** cho **Smart Boarding House**.

---

## 1. Quyết định Chốt Phiên bản Công nghệ (`P0-01` — Pinned Technology Stack)

### 1.1. Phân tích Vòng đời Hỗ trợ Spring Boot (Verified `spring.io` Support Calendar — Tháng 12/2026)
| Dòng phiên bản | Phiên bản cuối / Hiện hành | Hạn kết thúc Hỗ trợ OSS Miễn phí | Đánh giá Kiến trúc & Bảo mật | Quyết định |
| :--- | :--- | :--- | :--- | :---: |
| **Spring Boot `3.5.x`** | `3.5.16` (Spring Framework 6.2) | **Đã kết thúc ngày 25/06/2026** *(chỉ còn hỗ trợ thương mại trả phí)* | Không còn nhận bản vá lỗ hổng bảo mật (CVE) công khai miễn phí; rủi ro bảo mật cho hệ thống xử lý thanh toán & dữ liệu cá nhân. | **Loại bỏ** |
| **Spring Boot `4.0.x`** | `4.0.x` (Spring Framework 7.0) | **Kết thúc ngày 31/12/2026** | Sắp hết vòng đời hỗ trợ OSS chỉ trong vài ngày tới. | **Loại bỏ** |
| **Spring Boot `4.1.x`** | **`4.1.3`** (Spring Framework 7.0) | **Hỗ trợ OSS đến 31/07/2027** | Dòng ổn định đã qua nhiều bản vá (`patch .3`), tương thích hoàn chỉnh với Java 21 LTS, Spring Modulith 2.1, Hibernate 7 và Flyway. | **CHỌN CHÍNH THỨC** |
| **Spring Boot `4.2.x`** | `4.2.1` (Spring Framework 7.1) | Hỗ trợ OSS đến 31/12/2027 | Vừa phát hành GA cuối tháng 11/2026; một số thư viện vệ tinh cần thêm thời gian ổn định ở các bản vá đầu. | Lộ trình nâng cấp Q2/2027 |

### 1.2. Ma trận Tương thích Phiên bản Thư viện (Pinned Dependency Matrix)

| Thành phần | Phiên bản Chốt | Quản lý bởi | Lý do Kỹ thuật & Tương thích |
| :--- | :--- | :--- | :--- |
| **Java Runtime** | **`Java 21 LTS`** (Temurin `21.0.x`) | Toolchain | Hỗ trợ đầy đủ Virtual Threads (`spring.threads.virtual.enabled=true`) cho I/O polling/upload mà không cần mô hình Reactive phức tạp. |
| **Application Framework** | **`Spring Boot 4.1.3`** | Parent BOM | Nền tảng Spring Framework `7.0.x`, Jakarta EE 11, vá bảo mật OSS tích cực đến hết 07/2027. |
| **Modular Boundaries** | **`Spring Modulith 2.1.1`** + **`ArchUnit 1.3.0`** | Modulith BOM | Tương thích trực tiếp Spring Boot 4.1; cưỡng chế ranh giới 9 domain modules ngay trong lúc chạy `mvn test` (`P2-02`). |
| **Security & JWT** | **`Spring Security 7.0.x`** (`oauth2-resource-server`) | Spring Boot BOM | Dùng `NimbusJwtEncoder` / `NimbusJwtDecoder` chính chủ của Spring Security thay cho thư viện `jjwt` bên thứ ba để tránh rủi ro lệch phản chiếu Jakarta khi nâng cấp. |
| **ORM & Persistence** | **`Hibernate ORM 7.x`** (`ddl-auto=validate`) | Spring Boot BOM | Khớp chuẩn với PostgreSQL 16 JSONB, kiểu `BigDecimal` -> `NUMERIC`, khóa dòng `PESSIMISTIC_WRITE`. |
| **Database & Migration** | **`PostgreSQL 16.x`** + **`Flyway 11.x`** (`flyway-database-postgresql`) | Spring Boot BOM | Quản lý 100% vòng đời schema SQL, hỗ trợ `Partial Unique Index` và `btree_gist` Exclusion Constraints. |
| **Object Storage SDK** | **`AWS SDK for Java v2 S3` (`2.29.x`: `s3`, `s3-presigner`)** | Explicit Pin | Làm việc đồng nhất 100% với cả **MinIO Local (`pathStyleAccessEnabled=true`)** lẫn **AWS S3 / Cloudflare R2 Production** mà không vướng xung đột OkHttp ngầm của `minio-java` SDK. |
| **Testing Stack** | **`JUnit 5`** + **`Testcontainers 1.20.x`** (`postgresql`, `minio`) | Spring Boot BOM | Kiểm thử tích hợp trực tiếp trên PostgreSQL 16 và MinIO container thực trên GitHub Actions CI. |

* **Lưu ý nâng cấp (Upgrade Considerations):** Khi nâng cấp từ `4.1.3` lên `4.2.x` vào giữa năm 2027 (trước mốc 31/07/2027), giữ nguyên cấu hình chuẩn Spring Security Lambda DSL, `NimbusJwtDecoder` và AWS S3 SDK v2 giúp việc nâng cấp chỉ là bước bump minor BOM không phá vỡ mã nguồn nghiệp vụ.

---

## 2. Sơ đồ Ngữ cảnh Hệ thống — C4 Level 1 (Deliverable 2)

Phân tách minh bạch vai trò của **Tài khoản Ngân hàng Nhận tiền** (nơi phát sinh dòng tiền thật), **Nhà cung cấp Thông báo/Lịch sử Giao dịch** (SePay / Casso qua cả Webhook lẫn API Polling), **Vision AI** và **Kho Lưu trữ Ảnh Riêng tư**:

```mermaid
flowchart TB
    Landlord["Landlord (Chu nha tro 5-30 phong)"]
    Tenant["Tenant (Nguoi thue chinh & Nguoi o cung duoc cap quyen)"]
    DemoViewer["Recruiter / Evaluator (1-Click Isolated Demo)"]

    SBH["Smart Boarding House System (Rental, Photo Metering, Regulated Billing & Financial Ledgers)"]

    BankCore["Receiving Bank & NAPAS247 Network (Tai khoan ngan hang cua Chu tro nhan chuyen khoan VietQR)"]
    PaymentAggregator["Bank Transaction Notification & Polling Provider (SePay / Casso API & Webhook)"]
    VisionAI["External Vision AI Provider (EXIF-Stripped Meter Digit Recognition)"]
    ObjectStorage["S3-Compatible Private Object Storage (MinIO Dev / Cloud S3 Prod)"]

    Landlord -->|"Quan ly khu tro, hop dong, duyet chi so, phat hanh hoa don, doi soat thu cong (HTTPS)"| SBH
    Tenant -->|"Chup anh cong to, xem hoa don & anh goc, bao chuyen khoan, gui khieu nai (HTTPS)"| SBH
    DemoViewer -->|"Trai nghiem Landlord/Tenant Demo co lap (HTTPS)"| SBH

    Tenant -->|"Quet ma VietQR chuyen tien thuc qua App Ngan hang"| BankCore
    BankCore -->|"Dong bo bien dong so du tai khoan Chu tro"| PaymentAggregator
    PaymentAggregator -->|"1. Day Webhook giao dich moi (HTTPS POST)"| SBH
    SBH -->|"2. Chu dong Polling lich su giao dich bu khi mat ket noi (HTTPS GET)"| PaymentAggregator

    SBH -->|"Gui byte anh cong to da xoa EXIF & nhan ket qua OCR (HTTPS)"| VisionAI
    SBH -->|"Luu anh goc bat bien & ky Presigned GET URL 5 phut (S3 API)"| ObjectStorage
```
