# 06 — Observability, Deployment Topology & Phase 2 Approval Gate

Tài liệu này quy định kiến trúc Ghi log che giấu PII, chuẩn mã lỗi `RFC 7807`, đối soát sổ cái ban đêm chỉ đọc, kiến trúc triển khai và tổng hợp **Các Quyết định Kỹ thuật Mở (Deliverable 18)** cùng **Đánh giá Cổng Phê duyệt Phase 2 (Section 9)**.

---

## 1. Ghi Log, Truy vết & Bảo vệ Dữ liệu Cá nhân trong Log (`BR-37`, `ARCH-07`)

1. **Truy vết Đầu-Cuối (`X-Correlation-Id`):** Mọi HTTP request, tác vụ Outbox AI và đợt chạy Polling thanh toán đều sinh hoặc kế thừa `correlation_id` gắn vào SLF4J `MDC`, truyền thẳng xuống cột `correlation_id` trong bảng `audit_logs`.
2. **Che giấu Bí mật & PII trong Log và `AuditLog`:**
   * Nghiêm cấm ghi ra log ứng dụng: mật khẩu, JWT, Refresh Cookie, `SEPAY_WEBHOOK_KEY`, `CASSO_CHECKSUM_KEY`, khóa S3/MinIO, khóa API Vision AI, số CCCD đầy đủ và địa chỉ chi tiết.
   * Trong bảng `audit_logs`: Không lưu dư thừa thông tin cá nhân không liên quan; nếu thao tác sửa đổi trường định danh nhạy cảm (như số CCCD), `old_value_json` và `new_value_json` chỉ lưu chuỗi đã che (`********1234`) kèm mã băm đối chứng.
3. **Bảo vệ Bất biến ở Tầng Quyền Database:** Tài khoản PostgreSQL runtime của ứng dụng Spring Boot bị thu hồi quyền `UPDATE, DELETE, TRUNCATE` trên bảng `audit_logs` (chỉ có quyền `SELECT, INSERT`), kết hợp Trigger từ chối sửa/xóa trên các bảng sổ cái `credit_ledger` và `deposit_transactions`.

---

## 2. Xử lý Lỗi Chuẩn `RFC 7807 ProblemDetail` & Đối soát Sổ cái Đêm

* **Chuẩn trả lỗi:** Tập trung qua `@RestControllerAdvice` trả JSON theo `RFC 7807` (`type`, `title`, `status`, `detail`, `errorCode`, `correlationId`), không bao giờ lộ Stack Trace hay chi tiết bảng SQL.
* **Đối soát Kế toán Đêm Chỉ Đọc (`NightlyFinancialIntegrityJob` — `ARCH-06`):**
  * Chạy lúc `02:00 AM` hàng ngày trên kết nối Read-Only Transaction: kiểm tra `TotalSettled == CashAllocated + CreditApplied`, `OutstandingBalance == GrossTotal - TotalSettled`, và `CachedCreditBalance == SUM(CreditLedger.signed_amount)`.
  * Nếu phát hiện bất kỳ sai số nào `!= 0`, nâng trạng thái `Feature Health (ledgerIntegrity)` sang `DEGRADED` và phát log cảnh báo `CRITICAL` — **tuyệt đối không tự động sửa đè hay chèn bút toán ngầm**.

---

## 3. Kiến trúc Triển khai Local & Production

```mermaid
flowchart LR
    subgraph LocalCI["Local Dev & GitHub Actions CI (Docker Compose)"]
        Vite["React + TS SPA (:5173)"]
        BootDev["Spring Boot 4.1.3 (:8080, Java 21 Virtual Threads)"]
        PgDev[("PostgreSQL 16 (:5432 + Volume + Healthcheck)")]
        MinioDev[("MinIO (:9000 S3 API / :9001 Console + Private Bucket)")]

        Vite --> BootDev
        BootDev --> PgDev
        BootDev --> MinioDev
    end

    subgraph Prod["Production Environment"]
        Proxy["Nginx / Cloud Reverse Proxy (TLS 1.3, Rate Limit, Static SPA)"]
        BootProd["Spring Boot 4.1.3 Container (Non-root JRE 21, profile=prod)"]
        PgProd[("Managed PostgreSQL 16 (Daily Backup + PITR WAL)")]
        S3Prod[("Private S3 / R2 / MinIO Bucket (Object Versioning ON)")]

        Proxy --> BootProd
        BootProd --> PgProd
        BootProd --> S3Prod
    end
```

---

## 4. Các Quyết định Kỹ thuật Mở Cần Xác nhận Trước/Trong Phase 3–4 (Deliverable 18)

Các điểm dưới đây đã có phương án kiến trúc an toàn và không làm cản trở việc thiết kế ERD ở Phase 3, nhưng được ghi nhận minh bạch để chủ hệ thống lựa chọn cấu hình triển khai thực tế:

| Mã | Quyết định Kỹ thuật Mở | Phương án Mặc định Kiến trúc Đã Chuẩn bị | Tác động & Thời điểm Cần Chốt |
| :--- | :--- | :--- | :--- |
| **`TD-01`** | **Nhà cung cấp Vision AI cụ thể khi chạy thật** (Gemini Vision vs OpenAI Vision vs Self-hosted OCR nội địa) | Cô lập hoàn toàn sau `VisionAiPort` kèm bộ xóa EXIF tự động (`ARCH-07`). Nếu chọn Cloud AI đặt máy chủ ngoài Việt Nam và xử lý dữ liệu liên quan cá nhân, đơn vị vận hành thực hiện đánh giá tác động chuyển dữ liệu xuyên biên giới trong 60 ngày theo *NĐ 356/2025/NĐ-CP*. | Chốt trước **Phase 4 / Milestone 2** (không ảnh hưởng Schema Phase 3). |
| **`TD-02`** | **Cổng thông báo biến động ngân hàng đầu tiên triển khai** (SePay vs Casso vs Chỉ đối soát thủ công trước) | Kiến trúc `payment` đã thiết kế tách riêng Adapter cho cả **SePay** (`Apikey` + Polling `since_id` 3 req/s) và **Casso V2** (`HMAC-SHA512` + Polling `/v2/transactions`), kèm đối soát thủ công luôn sẵn sàng. | Chốt trước **Phase 4 / Milestone 3** (bảng DB ở Phase 3 hỗ trợ chung mọi `provider`). |
| **`TD-03`** | **Quản lý khóa mã hóa `AES-256-GCM` cho trường số CCCD (`national_id_number`)** | Nạp khóa mã hóa đối xứng 256-bit kèm phiên bản khóa (`key_version`, hỗ trợ xoay khóa `key rotation`) từ biến môi trường / Secret Manager; cấm lưu khóa trong mã nguồn hay DB. | Cần chốt quy trình sao lưu khóa bí mật trước khi đưa lên **Production**. |
| **`TD-04`** | **Chu kỳ chạy Polling đồng bộ bù giao dịch ngân hàng** | Mặc định chạy nền mỗi **10 phút/lần** (và có nút *"Đồng bộ ngay"* có Rate-limit cho Chủ trọ) đối với khu trọ bật tích hợp SePay/Casso để vừa vét giao dịch sót kịp thời vừa không chạm trần `3 req/s`. | Tinh chỉnh bằng cấu hình `application.yml` ở **Phase 4 / Milestone 3**. |

---

## 5. Đánh giá Cổng Phê duyệt Kiến trúc (Phase 2 Approval Gate Checklist)

| Hạng mục Kiểm tra Cổng Phase 2 | Trạng thái | Tài liệu Chứng minh |
| :--- | :---: | :--- |
| 1. Chốt chính xác phiên bản Framework & thư viện đang còn hạn hỗ trợ OSS (`Spring Boot 4.1.3`, `Spring Modulith 2.1.1`, `Java 21`) | **ĐẠT** | `01-system-context.md` (Mục 1) |
| 2. Tách 5 thành phần thanh toán, hỗ trợ đúng thực tế cả Webhook lẫn Polling của SePay & Casso | **ĐẠT** | `05-storage-and-integrations.md` (Mục 3) & `07-sequence-diagrams.md` (#6, #7) |
| 3. Động cơ định mức & giá điện khớp *Luật Điện lực 2024*, *Thông tư 60/2025/TT-BCT*, không chia mù quáng `ContractOccupants`, không hard-code giá | **ĐẠT** | `05-storage-and-integrations.md` (Mục 4) & `04-business-rules.md` (`BR-22`, `BR-23`) |
| 4. Thống nhất Sổ đăng ký 38 Quy tắc Nghiệp vụ (`BR-01` – `BR-38`) kèm ma trận truy vết đầy đủ | **ĐẠT** | `docs/business/04-business-rules.md` & `05-acceptance-tests.md` |
| 5. Xử lý Vision AI bất đồng bộ có phục hồi qua PostgreSQL Outbox & thu hồi ảnh mồ côi 24h an toàn | **ĐẠT** | `05-storage-and-integrations.md` (Mục 1.3 & 2) |
| 6. Liên kết ảnh bằng chứng dùng Khóa ngoại có kiểu (`ON DELETE RESTRICT`), bảo toàn ảnh gốc | **ĐẠT** | `05-storage-and-integrations.md` (Mục 1.2) |
| 7. Tách biệt rõ 3 thực thể `Tenant`, `User` (login tùy chọn) và `TenantAccount` | **ĐẠT** | `04-security-and-multitenancy.md` (Mục 1) |
| 8. Phương trình đối soát tài chính, quy ước dấu `CreditLedger` và ranh giới khiếu nại chặt chẽ toán học | **ĐẠT** | `03-component-design.md` (Mục 4) |
| 9. Thứ tự khóa dòng xuyên thực thể + sắp xếp `UUID ASC` cùng thực thể + chính sách Retry hoàn chỉnh | **ĐẠT** | `03-component-design.md` (Mục 3) |
| 10. Kiến trúc bảo vệ dữ liệu cá nhân theo *Luật 91/2025/QH15* & *Nghị định 356/2025/NĐ-CP* | **ĐẠT** | `04-security-and-multitenancy.md` (Mục 3) |
| 11. Cưỡng chế ranh giới 9 module bằng `Spring Modulith` + `ArchUnit` & tách Health Probes 3 tầng | **ĐẠT** | `02-container-diagram.md` (Mục 2) & `03-component-design.md` (Mục 2) |
| 12. Trọn bộ C4 (L1, L2, L3) và 12 Sequence Diagrams đồng bộ không mâu thuẫn | **ĐẠT** | `01`, `02`, `03` & `07-sequence-diagrams.md` |
