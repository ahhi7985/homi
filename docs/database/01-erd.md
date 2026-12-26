# 01 — PostgreSQL 16 Entity-Relationship Design (ERD)

Tài liệu này định nghĩa mô hình cơ sở dữ liệu quan hệ chuẩn hóa trên **PostgreSQL 16** cho hệ thống **Smart Boarding House**, tuân thủ tuyệt đối 38 Quy tắc Nghiệp vụ cốt lõi (`BR-01` – `BR-38`), 12 Quy tắc Bảo trì (`MR-01` – `MR-12`) và kiến trúc **10 Business Bounded Contexts + 1 Shared Technical `media` Module**.

---

## 1. Quyết định Chuẩn hóa Mô hình (Normalization Decisions — Mục 3.1)

Thay vì biến mọi khái niệm nghiệp vụ thành bảng rời một cách máy móc, lược đồ được chuẩn hóa ở dạng **3NF** kết hợp **Snapshot bất biến có kiểm soát** cho dữ liệu tài chính lịch sử:

1. **Hợp nhất `Landlord` vào `users` (`system_role = 'LANDLORD'`):** Chủ trọ không có vòng đời hồ sơ tách rời khỏi tài khoản đăng nhập hệ thống; thông tin tài khoản ngân hàng nhận tiền được tách chuẩn vào `landlord_bank_accounts` (module `payment`) và thông tin cơ sở trọ nằm ở `boarding_houses` (module `property`).
2. **Tách rõ 3 bảng `users` – `tenants` – `tenant_accounts` (`P1-04`, `BR-29`):**
   * `users`: Danh tính xác thực đăng nhập (`Optional` cho người ở ghép).
   * `tenants`: Hồ sơ nhân thân & cư trú thực tế thuộc phạm vi quản lý của từng Chủ trọ (`landlord_id`).
   * `tenant_accounts`: Chủ thể công nợ tài chính duy nhất `(landlord_id, primary_tenant_id)` làm chủ sổ cái `credit_ledger`.
3. **Chuẩn hóa `BillingPeriod` thành định danh chuẩn `CHAR(7)` (`YYYY-MM`) kèm `[period_start, period_end]`:** Không tạo bảng `billing_periods` toàn cục cứng nhắc vì mỗi khu trọ có `billing_day` khác nhau và hợp đồng nhận/trả phòng giữa tháng có khoảng ngày tính tiền riêng (`[17/03, 31/03]`). Cưỡng chế định dạng bằng `CHECK (billing_period ~ '^[0-9]{4}-(0[1-9]|1[0-2])$')`.
4. **Chuẩn hóa `UtilityTariff` thành 2 bảng `utility_tariffs` + `utility_tariff_tiers`:** Cho phép biểu diễn đồng nhất cả giá phẳng 1 bậc (`FLAT`) lẫn biểu giá bậc thang 5 bậc của Nhà nước (`REGULATED_RENTAL_ELECTRICITY`) mà không phải đổi cấu trúc bảng khi Nhà nước điều chỉnh số bậc.
5. **Tách `meters` (Thiết bị vật lý) và `meter_installations` (Nhiệm kỳ lắp đặt tại phòng):** Cho phép nhiều phân đoạn đồng hồ cùng đóng góp sản lượng hợp lệ vào một kỳ hóa đơn khi thay đồng hồ hỏng giữa tháng (`BR-08`, `BR-09`, `BR-12`).
6. **Tổng số bảng vật lý chuẩn hóa:** **31 bảng** (gồm 26 bảng thực thể chính/sổ cái và 5 bảng liên kết đa-nhiều có kiểu tới kho bằng chứng `image_metadata` để đảm bảo khóa ngoại `ON DELETE RESTRICT` 100%).

---

## 2. Sơ đồ Thực thể Liên kết Tổng thể (Mermaid `erDiagram`)

### 2.1. Phân hệ Xác thực, Tài sản, Hợp đồng, Đồng hồ & Bảo trì (`auth`, `media`, `property`, `contract`, `metering`, `maintenance`)

```mermaid
erDiagram
    users ||--o{ refresh_tokens : "has_sessions"
    users ||--o{ boarding_houses : "owns_as_landlord"
    users ||--o{ tenants : "manages_directory"
    users |o--o{ tenants : "optional_login"
    users ||--o{ image_metadata : "uploads_or_owns"

    boarding_houses ||--o{ rooms : "contains"
    boarding_houses ||--o{ meters : "inventories"
    boarding_houses ||--o{ utility_tariffs : "configures"
    boarding_houses ||--o{ master_utility_bills : "records_evn_caps"
    utility_tariffs ||--|{ utility_tariff_tiers : "defines_blocks"

    tenants ||--o{ tenant_accounts : "primary_billing_party"
    rooms ||--o{ contracts : "leased_under"
    tenant_accounts ||--o{ contracts : "financially_binds"
    contracts |o--o| contracts : "renews_previous"
    contracts ||--|{ contract_occupants : "lists_residents"
    tenants ||--o{ contract_occupants : "occupies_as"
    contracts ||--o{ handovers : "records_move_in_out"
    contracts ||--o{ deposit_transactions : "tracks_deposit_ledger"

    rooms ||--o{ meter_installations : "hosts_meter"
    meters ||--o{ meter_installations : "installed_via"
    meter_installations ||--o{ meter_readings : "produces_readings"
    meter_readings ||--o| ai_processing_outbox : "queues_ocr"

    boarding_houses ||--o{ maintenance_requests : "receives_incidents"
    rooms |o--o{ maintenance_requests : "optional_room_scope"
    contracts ||--o{ maintenance_requests : "authorized_by"
    maintenance_requests ||--|{ maintenance_status_events : "logs_transitions"
    maintenance_requests ||--o{ maintenance_work_logs : "logs_repairs"
    maintenance_requests ||--o{ maintenance_costs : "records_operational_costs"
```

### 2.2. Phân hệ Hóa đơn, Đối soát Thanh toán, Sổ cái Credit, Khiếu nại & Kiểm toán (`billing`, `payment`, `dispute`, `audit`)

```mermaid
erDiagram
    contracts ||--o{ invoices : "billed_monthly"
    rooms ||--o{ invoices : "for_room"
    tenant_accounts ||--o{ invoices : "charged_to"
    invoices |o--o| invoices : "supersedes_unpaid"
    invoices ||--|{ invoice_lines : "breaks_down"
    meter_installations |o--o{ invoice_lines : "utility_segment"
    maintenance_costs |o--o| invoice_lines : "approved_damage_transfer"

    invoices ||--o{ invoice_adjustments : "adjusted_by_notes"
    invoices ||--o{ tenant_payment_reports : "reported_by_tenant"

    users ||--o{ landlord_bank_accounts : "receives_transfers"
    landlord_bank_accounts |o--o{ payment_transactions : "settles_into"
    incoming_payment_events |o--o| payment_transactions : "normalizes_to"

    payment_transactions ||--o{ payment_allocations : "allocates_cash"
    invoices |o--o{ payment_allocations : "receives_allocation"
    invoice_adjustments |o--o{ payment_allocations : "settles_debit_note"

    tenant_accounts ||--o{ credit_ledger : "owns_credit_entries"
    invoices |o--o{ credit_ledger : "applies_or_generates"
    invoice_adjustments |o--o{ credit_ledger : "credits_excess"
    payment_transactions |o--o{ credit_ledger : "credits_overpayment"

    tenant_accounts ||--o{ disputes : "submits"
    invoices |o--o{ disputes : "disputes_bill"
    meter_readings |o--o{ disputes : "disputes_reading"

    image_metadata ||--o{ meter_readings : "proves_reading"
    image_metadata ||--o{ deposit_transactions : "proves_damage"
    image_metadata ||--o{ handover_images : "proves_handover"
    image_metadata ||--o{ dispute_images : "supports_dispute"
    image_metadata ||--o{ maintenance_request_media : "proves_incident"
    image_metadata ||--o{ maintenance_work_log_media : "proves_repair_work"
    image_metadata ||--o{ maintenance_cost_media : "proves_cost_receipt"
```

---

## 3. Phân quyền Sở hữu Bảng & Chiến lược Bảo toàn Dữ liệu Lịch sử

### 3.1. Bảng Ánh xạ Quyền Ghi Độc quyền Theo Bounded Context
| Bounded Context | Các Bảng Vật lý Sở hữu Ghi Độc quyền | Số bảng |
| :--- | :--- | :---: |
| **`1. auth`** | `users`, `refresh_tokens` | 2 |
| **`media` (Tech)** | `image_metadata` | 1 |
| **`2. property`** | `boarding_houses`, `rooms`, `meters`, `utility_tariffs`, `utility_tariff_tiers`, `master_utility_bills` | 6 |
| **`3. contract`** | `tenants`, `tenant_accounts`, `contracts`, `contract_occupants`, `handovers`, `handover_images`, `deposit_transactions` | 7 |
| **`4. metering`** | `meter_installations`, `meter_readings`, `ai_processing_outbox` | 3 |
| **`5. billing`** | `invoices`, `invoice_lines`, `invoice_adjustments` | 3 |
| **`6. payment`** | `landlord_bank_accounts`, `incoming_payment_events`, `tenant_payment_reports`, `payment_transactions`, `payment_allocations`, `credit_ledger` | 6 |
| **`7. dispute`** | `disputes`, `dispute_images` | 2 |
| **`10. maintenance` (M1)** | `maintenance_requests`, `maintenance_status_events`, `maintenance_work_logs`, `maintenance_costs`, `maintenance_request_media`, `maintenance_work_log_media`, `maintenance_cost_media`, `in_app_notifications`, `notification_outbox` | 9 |
| **`8. audit`** | `audit_logs` | 1 |
| **Tổng cộng** | *(Bao gồm 35 bảng chuẩn hóa gọn gàng: 28 bảng nghiệp vụ/hàng đợi + 7 bảng gắn kết media/cư trú)* | **40** *(chi tiết đầy đủ ở `02-data-dictionary.md`)* |

### 3.2. Chiến lược Bảo toàn Lịch sử Tuyệt đối (`Historical Data Preservation`)
1. **Chính sách Khóa ngoại `ON DELETE RESTRICT`:** Toàn bộ khóa ngoại trỏ vào `users`, `boarding_houses`, `rooms`, `meters`, `meter_installations`, `contracts`, `tenants`, `tenant_accounts`, `invoices`, `payment_transactions` và `image_metadata` đều dùng `ON DELETE RESTRICT` (cấm tuyệt đối `ON DELETE CASCADE` trên dữ liệu nghiệp vụ và tài chính!). Chỉ các bảng con phụ thuộc vòng đời bản nháp như `invoice_lines` (khi xóa nháp) hoặc bảng nối hình ảnh khi chưa chốt mới bị kiểm soát bởi Service/Trigger.
2. **Năm Bảng Sổ cái & Sự kiện Append-Only (Cấm `UPDATE` / `DELETE` bằng Trigger):** `audit_logs`, `credit_ledger`, `deposit_transactions`, `incoming_payment_events`, `maintenance_status_events`.
3. **Ẩn danh hóa tuân thủ Luật BVDLCN (*Luật 91/2025/QH15*):** Khi khách thuê hết thời hạn lưu trữ pháp lý và yêu cầu xóa dữ liệu cá nhân, hệ thống xóa/ẩn danh các cột PII trên `tenants` (`full_name -> 'REDACTED'`, `phone -> NULL`, `national_id_ciphertext -> NULL`, `pseudonymized_at = NOW()`) mà không xóa dòng `tenants` hay `tenant_accounts`, giữ cân bằng vĩnh viễn cho toàn bộ lịch sử kế toán.
