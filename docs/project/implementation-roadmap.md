# Smart Boarding House — Implementation Roadmap & Review Gates

Lộ trình phát triển tuân thủ nghiêm ngặt thứ tự **4 Phases** với các cổng kiểm duyệt (**Review Gates**). Không một dòng code tính năng nào được phép vượt rào triển khai trước khi Kiến trúc và Database Schema được phê duyệt.

---

## Cổng Kiểm duyệt (Phase Review Gates)

| Phase | Trọng tâm | Tài liệu / Sản phẩm Đầu ra | Điều kiện Vượt Cổng (Exit Criteria) |
| :--- | :--- | :--- | :--- |
| **Phase 1** | **MVP Scope, Business Rules & State Machines** | `docs/business/01..05.md` | 6 mô-đun MVP nhất quán; `Dispute` tách khỏi `MeterReading`; `InvoiceStatus` tách khỏi `InvoicePaymentStatus`; 22 quy tắc & 20 kịch bản `AT` không mâu thuẫn. |
| **Phase 2** | **System Architecture & Sensitive Data** | `docs/architecture/01..06.md` | Chốt chiến lược cô lập Multi-tenancy, lưu ảnh gốc MinIO/S3 kèm `SHA-256`, bất biến Financial Snapshot, Adapter cho Vision AI & VietQR. |
| **Phase 3** | **PostgreSQL ERD & Flyway Migrations** | `docs/database/01..04.md`, `V1__init_schema.sql` | ERD chuẩn hóa hỗ trợ đa `MeterInstallation`/kỳ; dùng `ddl-auto=validate`; Flyway chạy sạch trên PostgreSQL trắng cùng toàn bộ Partial Unique / GiST / Check constraints. |
| **Phase 4** | **Walking Skeleton & 4 Vertical Slices** | Mã nguồn Backend + Frontend + CI + Tests | Triển khai tuần tự từng Milestone (`M0` → `M1` → `M2` → `M3` → `M4`), vượt qua Unit + Integration + Acceptance Tests ở mỗi chặng trước khi sang chặng kế tiếp. |

---

## Chi tiết Danh mục Công việc theo Milestones (GitHub Backlog Structure)

### Phase 2 — System Architecture & Sensitive Data Decisions
* **Issue P2-1:** Thiết kế System Context, Container & Modular Monolith Component Boundaries (`docs/architecture/01..03.md`).
* **Issue P2-2:** Thiết kế Bảo mật Xác thực, Phân quyền & Cô lập dữ liệu Multi-tenancy (`docs/architecture/04-security-and-multitenancy.md`).
* **Issue P2-3:** Thiết kế Lưu trữ Ảnh gốc MinIO/S3 (`SHA-256`, Presigned URL) & Cổng tích hợp Vision AI / VietQR Adapter (`docs/architecture/05-storage-and-integrations.md`).
* **Issue P2-4:** Chiến lược Giao dịch Tài chính, Khóa chống Race Condition, Giám sát & Triển khai (`docs/architecture/06-deployment-design.md`).

### Phase 3 — PostgreSQL Database Design & Flyway
* **Issue P3-1:** Chuẩn hóa Sơ đồ ERD & Từ điển dữ liệu (`docs/database/01-erd.md`, `02-data-dictionary.md`).
* **Issue P3-2:** Đặc tả Ràng buộc Toàn vẹn, Partial Unique Indexes, GiST Exclusion & Quyền Append-only `AuditLog` (`docs/database/03-constraints-and-indexes.md`).
* **Issue P3-3:** Viết & Kiểm chứng Flyway `V1__init_schema.sql` và Hướng dẫn Migration (`docs/database/04-migration-guide.md`).

### Phase 4 / Milestone 0 — Walking Skeleton & CI Infrastructure
* **Issue M0-1:** Thiết lập `docker-compose.yml` (`PostgreSQL` + `MinIO` kèm Healthcheck, Volumes) và `.env.example`.
* **Issue M0-2:** Khởi tạo khung Spring Boot (`Java 21`, `ddl-auto=validate`, Flyway, Global Exception Handler, Structured Logging, Security & Storage Interfaces) + Khung Frontend React/TypeScript.
* **Issue M0-3:** Thiết lập GitHub Actions CI tự động build, chạy test và xác thực Flyway migration trên PostgreSQL sạch.

### Phase 4 / Milestone 1 — Auth, Property, Room & Contract Lifecycle
* **Issue M1-1:** Xác thực JWT/Session cho `LANDLORD` & `TENANT` và Bộ lọc cô lập truy vấn Multi-tenancy (`AT-17`).
* **Issue M1-2:** Quản lý Khu trọ (`BoardingHouse`), Phòng (`RoomStatus`), Danh mục Đồng hồ (`Meter`) & Biểu giá (`UtilityTariff`).
* **Issue M1-3:** Quản lý Người thuê, Hợp đồng (`Move-in`, `Renewal`, `Move-out`), Biên bản Bàn giao (`Handover`) & Sổ giao dịch Tiền cọc cơ bản (`AT-01`, `AT-02`, `AT-04`, `AT-16`).

### Phase 4 / Milestone 2 — Meter Installation, Photo Upload & Vision AI
* **Issue M2-1:** Nghiệp vụ Lắp đặt & Thay thế Đồng hồ giữa kỳ (`MeterInstallation` đa phân đoạn — `AT-05`).
* **Issue M2-2:** Kiểm tra chất lượng ảnh trên HTML5 Canvas + Upload ảnh gốc lên MinIO kèm kiểm chứng `SHA-256` & cấp quyền truy cập ảnh riêng tư (`AT-17`).
* **Issue M2-3:** Tích hợp Vision AI Adapter, Kiểm tra bất thường sản lượng (Cold-start / số 0), Luồng duyệt Maker–Checker & Gửi Khiếu nại độc lập (`AT-06`, `AT-07`, `AT-08`).

### Phase 4 / Milestone 3 — Immutable Invoicing, VietQR, Ledgers & Audit
* **Issue M3-1:** Động cơ tính Hóa đơn tháng lẻ (ngày dương lịch thực tế), tuân thủ giá điện *Thông tư 60/2025/TT-BCT*, đối chiếu Hóa đơn tổng EVN & đóng băng Financial Snapshot (`AT-03`, `AT-09`, `AT-10`).
* **Issue M3-2:** Sinh mã VietQR, Đối soát Webhook HMAC chống trùng, `TenantPaymentReport`, `PaymentAllocation` thanh toán từng phần & `CreditLedger` theo Người thuê (`AT-11`, `AT-12`, `AT-13`, `AT-19`).
* **Issue M3-3:** Quy trình Khiếu nại 2 tầng (7 ngày + ngoại lệ), Phiếu điều chỉnh `InvoiceAdjustment`, Quyết toán Tiền cọc cuối kỳ & Bảo vệ cứng bảng `AuditLog` (`AT-14`, `AT-15`, `AT-18`).

### Phase 4 / Milestone 4 — Isolated 1-Click Recruiter Demo & Hardening
* **Issue M4-1:** Xây dựng dữ liệu mẫu cô lập (`is_demo = true`), 1-Click Login cho Landlord/Tenant Demo & Trình giả lập thanh toán VietQR chỉ dành riêng cho Demo (`AT-20`).
* **Issue M4-2:** Kiểm thử chấp nhận tổng thể (End-to-End Acceptance, Cross-tenant Security Audit & Financial Balance Verification).
