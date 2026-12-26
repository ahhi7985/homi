# 04 — Flyway Migration, Privileges & Seed Data Guide

Tài liệu này quy định quy trình quản lý phiên bản Database bằng **Flyway `12.4.0`**, phân tách quyền tài khoản PostgreSQL, chiến lược dữ liệu mẫu (Seed Data) và bộ kịch bản kiểm chứng Migration cho **Smart Boarding House**.

---

## 1. Quy tắc Sắt về Quản lý Schema bằng Flyway (Mục 3.3)

1. **Flyway là Nguồn Sự thật Duy nhất của Schema:**
   * Cấu hình Spring Boot bắt buộc đặt cứng ở mọi profile (`dev`, `test`, `prod`):
     ```yaml
     spring:
       jpa:
         hibernate:
           ddl-auto: validate
       flyway:
         enabled: true
         locations: classpath:db/migration
     ```
   * **Cấm tuyệt đối** sử dụng `ddl-auto: update`, `create`, hoặc `create-drop`.
2. **Quy ước Đặt tên & Bất biến Migration:**
   * Đặt tại `src/main/resources/db/migration/V{version}__{snake_case_description}.sql` (ví dụ: `V1__init_schema.sql`).
   * Một khi một phiên bản migration đã được merge vào `main`, **tuyệt đối không sửa lại nội dung file đó** (sẽ làm vỡ Flyway checksum); mọi thay đổi về sau phải viết thành file `V2__...`, `V3__...` mới theo nguyên tắc tiến lên (Forward-only, Non-destructive).

---

## 2. Phân tách Quyền Tài khoản PostgreSQL (`Least-Privilege DB Roles` — `BR-37`)

Trong môi trường triển khai chuẩn, sử dụng hai vai trò PostgreSQL tách biệt:
1. **`sbh_migrator` (Schema Owner — chỉ chạy lúc khởi động Flyway):** Có quyền `CREATE`, `ALTER` bảng, index, trigger trong schema `public`.
2. **`sbh_app_runtime` (Tài khoản kết nối HikariCP của ứng dụng Spring Boot):**
   * Được cấp `SELECT, INSERT, UPDATE, DELETE` trên các bảng vận hành thông thường.
   * **Bị thu hồi quyền sửa/xóa trên các bảng sổ cái & nhật ký kiểm toán:**
     ```sql
     REVOKE UPDATE, DELETE, TRUNCATE ON TABLE
         audit_logs,
         credit_ledger,
         deposit_transactions,
         incoming_payment_events,
         maintenance_status_events
     FROM sbh_app_runtime;
     ```
   * *(Ngoài phân quyền Role, `V1__init_schema.sql` còn cài sẵn Trigger `fn_prevent_append_only_mutation()` ở tầng bảng để ngay cả trong môi trường Dev/Test dùng chung 1 tài khoản DB thì mọi lệnh `UPDATE`/`DELETE` trái phép trên 5 bảng này vẫn bị chặn đứng 100% — kiểm chứng `AT-18`).*

---

## 3. Chiến lược Dữ liệu Khởi tạo & Cô lập Demo (Seed Data Strategy)

* **Không trộn dữ liệu Demo vào `V1__init_schema.sql`:** `V1__init_schema.sql` chỉ định nghĩa cấu trúc bảng, ràng buộc và hàm Trigger thuần khiết để môi trường Production khởi tạo hoàn toàn sạch sẽ.
* **Tách biệt Dữ liệu Mẫu 1-Click Recruiter Demo (`M6` — `BR-38`):**
  * Dữ liệu khu trọ mẫu (`is_demo = true`, gồm tài khoản Landlord Demo, Tenant Demo, biểu giá điện 5 bậc *Thông tư 60/2025/TT-BCT* mẫu, lịch sử thay đồng hồ, hóa đơn mẫu và sự cố bảo trì mẫu) chỉ được nạp thông qua `DemoDatasetInitializer` thuộc module `com.sbh.demo` khi bật cờ `sbh.demo.enabled=true` (hoặc thư mục migration phụ `classpath:db/seed-demo` chỉ kích hoạt ở profile `dev`/`demo`).

---

## 4. Hướng dẫn Kiểm chứng Migration & Bộ Test Ràng buộc (`Validation Suite`)

### 4.1. Kiểm chứng Tự động Trên PostgreSQL 16 Thực (Local Docker & GitHub Actions CI)
Mỗi khi thay đổi thư mục `src/main/resources/db/migration/` hoặc `docs/database/`, workflow kiểm chứng chạy tuần tự 3 bước trên một container **`postgres:16-alpine`** trắng mới tinh:
1. Chạy `flyway -url=jdbc:postgresql://localhost:5432/sbh_test migrate` xác nhận `V1__init_schema.sql` thực thi thành công `0` lỗi cú pháp.
2. Chạy `flyway validate` xác nhận checksum và lịch sử `flyway_schema_history`.
3. Chạy kịch bản kiểm thử ràng buộc SQL (`docs/database/verify_v1_constraints.sql`) kiểm tra cả **Luồng Dương (Positive Valid Inserts)** lẫn **Luồng Âm (Negative Constraint Rejection Tests)**:
   * Chấp nhận **2 phân đoạn `MeterInstallation` khác nhau trong cùng 1 phòng và cùng 1 kỳ `YYYY-MM`** (`BR-12`, Mục 3.2).
   * Từ chối gắn `Meter` của Khu trọ A vào `Room` của Khu trọ B (**Composite FK** `BR-08`).
   * Từ chối 2 hợp đồng `ACTIVE` chồng lấn ngày trên cùng 1 phòng (**GiST Exclusion** `BR-01`).
   * Từ chối `UPDATE` hoặc `DELETE` trên bảng `audit_logs` và `credit_ledger` (**Append-Only Trigger** `BR-30`, `BR-37`).
   * Từ chối sửa `original_gross_total` hoặc `DELETE` hóa đơn đã `ISSUED` (**Immutability Trigger** `BR-25`).
   * Từ chối phiếu bảo trì `ROOM` thiếu `room_id` hoặc `COMMON_AREA` lại truyền `room_id` (`MR-02`).
