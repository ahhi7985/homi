# 01 — Final BOM-Managed Technology Matrix & System Context (C4 Level 1)

Tài liệu này chốt **Ma trận Tương thích Phiên bản Quản lý qua BOM (Mục 3.1 & 3.2 — Required Document 1)** và **Sơ đồ Ngữ cảnh Hệ thống C4 Level 1 (Required Document 3)**.

---

## 1. Ma trận Phiên bản Công nghệ Chuẩn BOM (Mục 3.1 & 3.2)

### Nguyên tắc Quản lý Phiên bản
1. **Không tự ý ghi đè phiên bản trong BOM:** Toàn bộ thư viện thuộc hệ sinh thái Spring, Hibernate, Flyway, PostgreSQL JDBC và Testcontainers đều thừa hưởng trực tiếp từ `spring-boot-dependencies:4.1.3` để tránh xung đột bytecode hoặc lệch phiên bản phụ thuộc bắc cầu.
2. **Quản lý BOM chuyên biệt cho Modulith & AWS SDK:** Import `spring-modulith-bom:2.1.3` (phiên bản tương thích chính thức với Spring Boot `4.1.3`) và `software.amazon.awssdk:bom:2.61.7`.

| Component | Exact Version | Version Source | Compatibility Status | Reason |
| :--- | :--- | :--- | :--- | :--- |
| **Java Runtime** | **`21` (`Temurin 21.0.x LTS`)** | Toolchain | **COMPATIBLE** | Bản LTS dài hạn; hỗ trợ Virtual Threads (`spring.threads.virtual.enabled=true`) cho I/O đồng bộ hiệu năng cao. |
| **Spring Boot** | **`4.1.3`** | `spring-boot-dependencies:4.1.3` | **COMPATIBLE** | Còn hạn vá bảo mật OSS đến **31/07/2027** (`3.5.x` đã hết hạn OSS từ 06/2026; `4.0.x` kết thúc 31/12/2026). |
| **Spring Framework** | **`7.0.11`** | Managed by Spring Boot `4.1.3` BOM | **COMPATIBLE** | Tương thích gốc của Boot `4.1.3`; không khai báo version rời. |
| **Spring Security & OAuth2 Jose** | **`7.1.3`** | Managed by Spring Boot `4.1.3` BOM | **COMPATIBLE** | Cung cấp `NimbusJwtEncoder` / `NimbusJwtDecoder` chuẩn; thay thế cấu hình `7.0.x` cũ để khớp 100% với Boot `4.1.3` BOM. |
| **Hibernate ORM** | **`7.4.15.Final`** | Managed by Spring Boot `4.1.3` BOM | **COMPATIBLE** | Tương thích Jakarta Persistence 3.2, khóa dòng `PESSIMISTIC_WRITE`, kiểu `BigDecimal` và `ddl-auto=validate`. |
| **Flyway (`flyway-core`, `flyway-database-postgresql`)** | **`12.4.0`** | Managed by Spring Boot `4.1.3` BOM | **COMPATIBLE** | Được Boot `4.1.3` BOM quản lý trực tiếp (loại bỏ bản `11.x` cũ); hỗ trợ đầy đủ PostgreSQL 16. |
| **PostgreSQL Server & JDBC Driver** | **Server `16.x` / Driver `42.7.x` (BOM)** | Managed by Spring Boot `4.1.3` BOM | **COMPATIBLE** | Giữ nguyên PostgreSQL 16 cho `GiST Exclusion`, `Partial Unique Index` và `FOR UPDATE SKIP LOCKED`. |
| **Spring Modulith** | **`2.1.3`** | `spring-modulith-bom:2.1.3` | **COMPATIBLE** | Bản vá `2.1.3` phát hành đồng bộ riêng cho Spring Boot `4.1.3` để kiểm chứng ranh giới module. |
| **AWS SDK for Java v2 (`s3`, `s3-presigner`)** | **`2.61.7`** | `software.amazon.awssdk:bom:2.61.7` | **COMPATIBLE** | Bản ổn định mới nhất (12/2026) đã vá bảo mật HTTP client; chạy đồng nhất với MinIO Dev và S3/R2 Prod. |
| **Testcontainers (`junit-jupiter`, `postgresql`)** | **`2.0.5`** | Managed by Spring Boot `4.1.3` BOM | **COMPATIBLE** | Khớp chuẩn với ngăn xếp kiểm thử của Boot `4.1.3` (thay thế bản `1.20.x` cũ). |
| **ArchUnit (`archunit-junit5`)** | **`1.5.1`** | Explicit Test Dependency | **COMPATIBLE** | Hỗ trợ đầy đủ phân tích bytecode Java 21 để cấm logic trong Controller và cấm gọi chéo Repository. |

---

## 2. Sơ đồ Ngữ cảnh Hệ thống — C4 Level 1 (Required Document 3)

```mermaid
flowchart TB
    Landlord["Landlord (Chu nha tro 5-30 phong)"]
    Tenant["Tenant (Nguoi thue chinh & Nguoi o cung theo quyen)"]
    DemoViewer["Recruiter / Evaluator (1-Click Isolated Demo)"]

    SBH["Smart Boarding House System (Rental, Photo Metering, Regulated Billing & Financial Ledgers)"]

    BankCore["Receiving Bank & NAPAS247 Network (Tai khoan ngan hang cua Chu tro nhan chuyen khoan VietQR)"]
    PaymentProviders["Bank Transaction Providers (SePay API v2 & Casso Flow Open API V3 - Webhook + Polling)"]
    VisionAI["External Vision AI Provider (EXIF-Stripped Meter Image -> Digits & Confidence)"]
    ObjectStorage["S3-Compatible Private Object Storage (MinIO Dev / Cloud S3 Prod)"]

    Landlord -->|"Quan ly khu tro, hop dong, duyet chi so, xu ly su co bao tri, phat hanh hoa don, doi soat thu chi (HTTPS)"| SBH
    Tenant -->|"Chup anh cong to, bao hong & theo doi sua chua, xem hoa don & anh goc, bao chuyen khoan, gui khieu nai (HTTPS)"| SBH
    DemoViewer -->|"Trai nghiem Landlord/Tenant Demo co lap (HTTPS)"| SBH

    Tenant -->|"Quet ma VietQR chuyen tien qua App Ngan hang"| BankCore
    BankCore -->|"Bien dong so du tai khoan Chu tro"| PaymentProviders
    PaymentProviders -->|"1. Push Webhook giao dich moi (HTTPS POST)"| SBH
    SBH -->|"2. Polling giao dich bu theo con tro / khung gio (HTTPS GET)"| PaymentProviders

    SBH -->|"Gui byte anh da xoa EXIF & nhan ket qua OCR (HTTPS)"| VisionAI
    SBH -->|"Luu anh goc bat bien & ky Presigned GET URL 5 phut (S3 API)"| ObjectStorage
```
