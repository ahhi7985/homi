# 06 — Observability, Deployment Topology & Final Phase 2 Approval Gate

Tài liệu này tổng hợp chuẩn vận hành (Logging che giấu PII, mã lỗi `RFC 7807`, đối soát đêm chỉ đọc), kiến trúc triển khai, **Sổ đăng ký Quyết định Kỹ thuật Mở (Required Document 18)** và **Đánh giá Cổng Phê duyệt Cuối cùng của Phase 2 (Mục 16)**.

---

## 1. Ghi Log, Truy vết & Bảo vệ Bí mật / PII (`BR-37`, `ARCH-09`, `ARCH-10`)
* **Mã truy vết `X-Correlation-Id`:** Gắn vào SLF4J `MDC` cho mọi HTTP request, job Outbox và đợt chạy Polling, ghi thẳng xuống cột `correlation_id` của bảng `audit_logs`.
* **Cấm tuyệt đối ghi Log dữ liệu nhạy cảm:** Không bao giờ ghi ra log hoặc lưu văn bản rõ trong `audit_logs`: mật khẩu, Access JWT, Refresh Token, khóa API SePay / Casso `app_secret` / Checksum Key, khóa S3/MinIO, khóa Vision AI, hay số CCCD đầy đủ.
* **Bảo vệ sổ cái ở tầng quyền PostgreSQL:** Tài khoản DB runtime của ứng dụng bị thu hồi quyền `UPDATE, DELETE, TRUNCATE` trên `audit_logs` (chỉ có `SELECT, INSERT`), kèm Trigger bảo vệ append-only trên `audit_logs`, `credit_ledger` và `deposit_transactions`.

---

## 2. Đối soát Kế toán Đêm Chỉ Đọc (`NightlyFinancialIntegrityJob` — `ARCH-08`)
* Chạy trên Read-Only Transaction lúc `02:00 AM` hàng ngày kiểm chứng độc lập toàn bộ hóa đơn và ví khách thuê:
  1. `AdjustedObligation == OriginalGrossTotal + PostedDebitNotes - PostedCreditNotes`
  2. `TotalSettled == CashAllocated + CreditApplied`
  3. `OutstandingBalance == MAX(AdjustedObligation - TotalSettled, 0)` và `ExcessSettlement == MAX(TotalSettled - AdjustedObligation, 0)`
  4. `CachedCreditBalance == SUM(CreditLedger.signed_amount) >= 0`
* Nếu phát hiện bất kỳ sai lệch nào khác `0`, chuyển `Feature Health (ledgerIntegrity)` sang `DEGRADED` và bắn cảnh báo `CRITICAL` — **cấm tuyệt đối job tự động sửa đè lịch sử giao dịch**.

---

## 3. Sổ đăng ký Quyết định Kỹ thuật Mở Còn lại (Required Document 18)

| Mã | Quyết định Cấu hình / Vận hành | Thiết kế Mặc định An toàn Đã Khóa | Thời điểm Chốt & Mức độ Ảnh hưởng |
| :--- | :--- | :--- | :--- |
| **`TD-01`** | **Nhà cung cấp Vision AI thực tế khi vận hành Production** | Cô lập hoàn toàn sau `VisionAiPort`, xóa sạch EXIF và không gửi PII (`ARCH-09`). Mặc định phát triển/CI dùng `DeterministicVisionAdapter` + cấu hình mở cho Gemini/OpenAI/OCR nội địa. | Chốt trước **Milestone 2** (0% ảnh hưởng tới PostgreSQL ERD ở Phase 3). |
| **`TD-02`** | **Cổng tự động chính (`primary_provider`) mặc định cho tài khoản ngân hàng Chủ trọ** | Hỗ trợ đầy đủ cả **SePay API v2** và **Casso Flow Open API V3** (cùng đối soát thủ công); mỗi tài khoản ngân hàng chỉ bật 1 cổng tự động chính tại một thời điểm (`BR-27`). | Cấu hình theo từng Chủ trọ ở **Milestone 3** (Schema Phase 3 hỗ trợ chung). |
| **`TD-03`** | **Quy trình lưu trữ & xoay khóa `AES-256-GCM` (`key_version`) cho số CCCD** | Trường mã hóa lưu kèm tiền tố `key_version` để giải mã đa phiên bản khi xoay khóa qua biến môi trường / Secret Manager. | Bắt buộc chốt quy trình vận hành backup khóa trước khi golive **Production**. |
| **`TD-04`** | **Tần suất chạy Polling đồng bộ bù giao dịch ngân hàng** | Mặc định `10 phút/lần` chạy nền kèm giới hạn tốc độ Client `<= 1 req/s` và nút *"Đồng bộ bù"* thủ công. | Tinh chỉnh qua `application.yml` ở **Milestone 3**. |

---

## 4. Kiểm định 15 Tiêu chí Cổng Đóng Phase 2 (Section 16 — Final Phase 2 Approval Gate)

| STT | Tiêu chí Cổng Phê duyệt Cuối cùng (Section 16) | Kết quả | Minh chứng Trong Tài liệu |
| :-: | :--- | :---: | :--- |
| 1 | Các phiên bản thư viện tương thích 100% qua BOM (`Spring Boot 4.1.3`, `Modulith 2.1.3`, `Security 7.1.3`, `Hibernate 7.4.15.Final`, `Flyway 12.4.0`, `Testcontainers 2.0.5`, `AWS SDK BOM 2.61.7`, `ArchUnit 1.5.1`) | **PASS** | `01-system-context.md` (Mục 1) |
| 2 | Tích hợp Casso (nâng lên **Casso Flow Open API V3** OAuth2/JWT) và SePay (API v2) đúng năng lực thực tế | **PASS** | `05-storage-and-integrations.md` (Mục 3.1, 3.2) |
| 3 | Tách 4 định danh giao dịch & xử lý chống cộng tiền trùng xuyên cổng (`MANUAL_REVIEW`, không khớp mờ tự động) | **PASS** | `05-storage-and-integrations.md` (Mục 3.3) & `BR-27` |
| 4 | 9 Business Modules + 1 Technical `media` Module + `LandlordBankAccount` thuộc `payment` có ranh giới sở hữu rõ ràng | **PASS** | `03-component-design.md` (Mục 1) |
| 5 | Đồ thị phụ thuộc hoàn toàn không có chu trình (Acyclic DAG) nhờ `orchestration` layer & `DisputeQueryPort` | **PASS** | `03-component-design.md` (Mục 1.2, 1.3) |
| 6 | Toàn bộ 38 Quy tắc Nghiệp vụ khớp chuẩn với Phase 1 Baseline | **PASS** | `docs/business/04-business-rules.md` |
| 7 | Khôi phục ngưỡng tin cậy AI mặc định `0.95`, bỏ rollover cơ học và bỏ trần cold-start chưa duyệt | **PASS** | `BR-11`, `BR-15`, `02`, `03`, `05` |
| 8 | Toàn bộ mô tả cưỡng chế Database hợp lệ kỹ thuật (không gán sai `CHECK` cho phép cộng xuyên dòng) | **PASS** | `03-component-design.md` (Mục 2.2) & `04-business-rules.md` |
| 9 | Kiểm tra trần `MasterUtilityBill` an toàn đồng thời bằng khóa dòng `FOR UPDATE` | **PASS** | `03-component-design.md` (Mục 2.2 - 7.3) & `BR-23` |
| 10 | Phương trình kế toán `InvoiceAdjustment` (`AdjustedObligation`, `OutstandingBalance`, `ExcessSettlement`) chính xác qua cả 3 ví dụ A, B, C | **PASS** | `03-component-design.md` (Mục 3) & `BR-35` |
| 11 | Sổ cái `CreditLedger` và `DepositTransaction` tách biệt, khóa dòng chống tính trùng / tiêu trùng | **PASS** | `BR-29`..`BR-32` & `07-sequence-diagrams.md` |
| 12 | Outbox AI có `lease_expires_at` thu hồi khi worker sập & dọn ảnh mồ côi `UPLOADING -> DELETING -> DELETED` an toàn đua + bảo vệ IAM/Versioning phía S3 | **PASS** | `05-storage-and-integrations.md` (Mục 1 & 2) |
| 13 | Cập nhật đầy đủ *Luật 91/2025/QH15*, *NĐ 356/2025/NĐ-CP* & *NĐ 392/2026/NĐ-CP* (tách cơ sở pháp lý, chuẩn hóa điều kiện báo cáo 72h & lưu hồ sơ 5 năm, DPIA 60 ngày) | **PASS** | `04-security-and-multitenancy.md` (Mục 3) |
| 14 | Bảo mật xác thực hoàn chỉnh (băm `SHA-256` Refresh Token, xoay vòng & phát hiện dùng lại hủy cả family, xoay khóa `kid`, chống CSRF cho Cookie, Rate-limit login) | **PASS** | `04-security-and-multitenancy.md` (Mục 1) |
| 15 | Toàn bộ 12 Sequence Diagrams cốt lõi + 8 Sequence Diagrams Bảo trì và bảng Traceability (38 BR + 12 MR -> 20 AT + 15 MR-AT) nhất quán 100% | **PASS** | `07`, `08`, `04-business-rules.md` & `06-maintenance-addendum-v1.1.md` |
| 16 | Bounded context `com.sbh.maintenance` mở rộng M1 giữ nguyên 6 mô-đun MVP, không tạo chu trình phụ thuộc, cảnh báo an toàn điện `EMERGENCY`, tách rời `RoomStatus` và cấm tự động phát sinh nợ khách thuê (`MR-01`..`MR-12`) | **PASS** | `docs/business/06-maintenance-addendum-v1.1.md` & `docs/architecture/08-maintenance-architecture.md` |

### Kết luận Cổng Tái Phê duyệt (Phase 2 Re-Approval Gate): **`APPROVED FOR PHASE 3`**
*(Chờ xác nhận của con người trước khi bắt đầu thiết kế PostgreSQL ERD và Flyway Migrations).*
