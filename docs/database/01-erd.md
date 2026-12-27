# 01 — PostgreSQL 16 Entity-Relationship Design, Module Ownership & Exact 43-Table Catalog

Tài liệu này định nghĩa mô hình cơ sở dữ liệu quan hệ chuẩn hóa cuối cùng trên **PostgreSQL 16.x** cho hệ thống **Smart Boarding House** (quản lý bởi **Flyway `12.4.0`** và kiểm chứng bởi **Hibernate `7.4.15.Final` `ddl-auto=validate`**), tuân thủ tuyệt đối **38 Quy tắc Nghiệp vụ (`BR-01` – `BR-38`)**, **12 Quy tắc Bảo trì (`MR-01` – `MR-12`)**, **10 Kiểm soát Kiến trúc (`ARCH-01` – `ARCH-10`)** và ranh giới **10 Business Bounded Contexts + 1 Shared Technical `media` Module**.

---

## 1. Ma trận Quyền Sở hữu Bảng Chuẩn tắc & Số Lượng Bảng Vật lý Chính xác (`43 Tables`)

* `orchestration` là tầng điều phối giao dịch ứng dụng (stateless use-case orchestration) và **không sở hữu bảng nào**.
* `media` là module hạ tầng kỹ thuật dùng chung (không phải mô-đun sản phẩm MVP thứ 7).
* `maintenance` là bounded context thuộc năng lực sản phẩm `M1` (không phải mô-đun sản phẩm MVP thứ 7).
* Không một module nào được phép ghi trực tiếp vào bảng riêng của module khác ngoài các Public Module Interfaces / Orchestration Use-Cases đã duyệt.

| # | Module (`Bounded Context`) | Exclusive Physical Table Ownership | Exact Table Count |
| :---: | :--- | :--- | :---: |
| 1 | **`identity`** | `users`, `refresh_token_families`, `refresh_tokens` | **3** |
| 2 | **`media`** *(Technical)* | `image_metadata` | **1** |
| 3 | **`property`** | `landlords`, `boarding_houses`, `rooms`, `meters` | **4** |
| 4 | **`contract`** | `tenants`, `tenant_accounts`, `contracts`, `contract_service_fees`, `contract_occupants`, `handovers`, `handover_attachments`, `deposit_transactions` | **8** |
| 5 | **`metering`** | `meter_installations`, `meter_readings`, `vision_ai_outbox` | **3** |
| 6 | **`billing`** | `utility_tariffs`, `utility_tariff_tiers`, `master_utility_bills`, `invoices`, `invoice_lines`, `invoice_adjustments` | **6** |
| 7 | **`payment`** | `landlord_bank_accounts`, `incoming_payment_events`, `tenant_payment_reports`, `payment_transactions`, `payment_allocations`, `payment_allocation_reversals`, `credit_ledger_entries`, `payment_disbursements` | **8** |
| 8 | **`dispute`** | `disputes`, `dispute_attachments` | **2** |
| 9 | **`maintenance`** *(M1)* | `maintenance_requests`, `maintenance_work_logs`, `maintenance_costs`, `maintenance_cost_settlements`, `maintenance_attachments` | **5** |
| 10 | **`notification`** | `notifications`, `notification_outbox` | **2** |
| 11 | **`audit`** | `audit_logs` | **1** |
| — | **`orchestration`** | *(Stateless application coordination layer — owns 0 tables)* | **0** |
| **Tổng** | **11 Modules** *(+ `flyway_schema_history` do Flyway tự tạo)* | **Chính xác `43` bảng nghiệp vụ & kỹ thuật vật lý trong schema `public`** | **43** |

### Kiểm đếm 1-1 Từng Bảng Vật lý trong `V1__init_schema.sql`
1. `users` (`identity` #1)
2. `refresh_token_families` (`identity` #2)
3. `refresh_tokens` (`identity` #3)
4. `landlords` (`property` #1)
5. `boarding_houses` (`property` #2)
6. `rooms` (`property` #3)
7. `meters` (`property` #4)
8. `image_metadata` (`media` #1)
9. `tenants` (`contract` #1)
10. `tenant_accounts` (`contract` #2)
11. `contracts` (`contract` #3)
12. `contract_service_fees` (`contract` #4)
13. `contract_occupants` (`contract` #5)
14. `handovers` (`contract` #6)
15. `handover_attachments` (`contract` #7)
16. `deposit_transactions` (`contract` #8)
17. `meter_installations` (`metering` #1)
18. `meter_readings` (`metering` #2)
19. `vision_ai_outbox` (`metering` #3)
20. `utility_tariffs` (`billing` #1)
21. `utility_tariff_tiers` (`billing` #2)
22. `master_utility_bills` (`billing` #3)
23. `invoices` (`billing` #4)
24. `invoice_lines` (`billing` #5)
25. `invoice_adjustments` (`billing` #6)
26. `disputes` (`dispute` #1)
27. `dispute_attachments` (`dispute` #2)
28. `landlord_bank_accounts` (`payment` #1)
29. `incoming_payment_events` (`payment` #2)
30. `payment_transactions` (`payment` #3)
31. `tenant_payment_reports` (`payment` #4)
32. `payment_allocations` (`payment` #5)
33. `payment_allocation_reversals` (`payment` #6)
34. `payment_disbursements` (`payment` #7)
35. `credit_ledger_entries` (`payment` #8)
36. `maintenance_requests` (`maintenance` #1)
37. `maintenance_work_logs` (`maintenance` #2)
38. `maintenance_costs` (`maintenance` #3)
39. `maintenance_cost_settlements` (`maintenance` #4)
40. `maintenance_attachments` (`maintenance` #5)
41. `notifications` (`notification` #1)
42. `notification_outbox` (`notification` #2)
43. `audit_logs` (`audit` #1)

> **Con số chính xác tuyệt đối:** Schema `public` chứa chính xác **`43` bảng nghiệp vụ/hạ tầng** (cộng thêm 1 bảng hệ thống `flyway_schema_history` của Flyway). Toàn bộ tài liệu và assertion kiểm thử `information_schema.tables` được đồng bộ chính xác theo **`43` bảng** này.

---

## 2. Giải quyết Triệt để Các Nguồn Sự Thật Trùng Lặp (Single Source of Truth Resolution — Mục 6 & 18)

1. **`contracts.tenant_account_id` vs `tenant_accounts.primary_tenant_id`:**
   * Bảng `contracts` **chỉ** lưu `tenant_account_id` (không lưu cột dư `primary_tenant_id`). Người thuê chính chịu trách nhiệm thanh toán được xác định duy nhất qua `tenant_accounts.primary_tenant_id`.
2. **`meters.status` vs `meter_installations`:**
   * `meters.status` chỉ phản ánh tình trạng vật lý thiết bị: `IN_STOCK`, `FAULTY`, `RETIRED` (**loại bỏ** giá trị `INSTALLED`). Việc một đồng hồ đang gắn ở phòng nào được suy dẫn duy nhất từ `meter_installations WHERE status = 'ACTIVE'`.
3. **`meter_installations` vs `meter_readings` vs `handovers` (Không nhân bản chỉ số & ảnh gốc):**
   * `meter_installations` là nguồn sự thật duy nhất cho chỉ số/ảnh lúc lắp mới (`initial_reading`, `initial_photo_image_id`) và lúc tháo đồng hồ (`final_reading_status` [`READABLE` | `UNREADABLE`], `final_reading`, `final_photo_image_id`). Đồng hồ hỏng cháy màn hình (`UNREADABLE`) bắt buộc `final_reading IS NULL` kèm ảnh hiện trường và lý do — tuyệt đối không bịa số liệu hay ghi đè số kỳ trước làm số tháo.
   * `meter_readings` chỉ lưu 2 loại sự kiện đọc số vận hành: `PERIODIC_MONTHLY` và `HANDOVER_CUTOFF` (loại bỏ `INSTALLATION_INITIAL`, `INSTALLATION_FINAL`, `ESTIMATED` và xóa bỏ hoàn toàn bảng dư thừa `handover_meter_snapshots`). Mỗi dòng `HANDOVER_CUTOFF` liên kết trực tiếp `handover_id -> handovers`.
4. **Hóa đơn gốc (`invoices`) vs Chứng từ điều chỉnh (`invoice_adjustments` — `CREDIT_NOTE` / `DEBIT_NOTE`):**
   * `CREDIT_NOTE` giảm nghĩa vụ phải thu của hóa đơn gốc (`AdjustedInvoiceObligation = original_gross_total - posted_credit_notes`) và chỉ sinh Credit khi khách thực sự đã nộp vượt mức nghĩa vụ mới (`ExcessInvoiceSettlement = MAX((cash_allocated + credit_applied) - AdjustedInvoiceObligation, 0)`).
   * `DEBIT_NOTE` tạo một **khoản phải thu độc lập** có theo dõi thanh toán riêng (`debit_cash_allocated`, `debit_credit_applied`, `debit_payment_status`) và được thanh toán qua `payment_allocations` (ràng buộc `XOR`: trỏ vào `invoice_id` HOẶC `invoice_adjustment_id` thuộc loại `DEBIT_NOTE`), giữ nguyên `invoices.payment_status = 'PAID'` của hóa đơn gốc đã tất toán.

---

## 3. Sơ đồ Thực thể Liên kết Tổng thể (Mermaid `erDiagram` — 43 Bảng)

### 3.1. Phân hệ Danh tính, Tài sản, Hợp đồng, Đồng hồ & Bảo trì (`identity`, `media`, `property`, `contract`, `metering`, `maintenance`)

```mermaid
erDiagram
    users ||--o{ refresh_token_families : "owns_token_families"
    refresh_token_families ||--|{ refresh_tokens : "rotates_tokens"
    users ||--o| landlords : "acts_as_landlord"
    users |o--o{ tenants : "optional_tenant_login"

    landlords ||--o{ boarding_houses : "owns"
    landlords ||--o{ image_metadata : "scopes_media"
    image_metadata |o--o{ image_metadata : "derived_from_original"
    boarding_houses ||--o{ rooms : "contains"
    boarding_houses ||--o{ meters : "inventories"

    landlords ||--o{ tenants : "manages_profiles"
    tenants ||--|{ tenant_accounts : "primary_billing_party"
    rooms ||--o{ contracts : "leased_via"
    tenant_accounts ||--o{ contracts : "billed_to"
    contracts |o--o| contracts : "renews_previous"
    contracts ||--o{ contract_service_fees : "configures_fixed_fees"
    contracts ||--|{ contract_occupants : "registers_occupants"
    tenants ||--o{ contract_occupants : "resides_as"
    contracts ||--o{ handovers : "executes_move_in_out"
    handovers ||--o{ handover_attachments : "attaches_photos"
    contracts ||--o{ deposit_transactions : "records_deposit_ledger"

    rooms ||--o{ meter_installations : "hosts_installation"
    meters ||--o{ meter_installations : "mounted_during"
    meter_installations ||--o{ meter_readings : "captures_readings"
    handovers |o--o{ meter_readings : "cutoff_for_handover"
    meter_readings ||--o| vision_ai_outbox : "enqueues_ocr_job"

    boarding_houses ||--o{ maintenance_requests : "receives_requests"
    rooms |o--o{ maintenance_requests : "optional_room_target"
    contracts ||--o{ maintenance_requests : "authorizes_reporter"
    maintenance_requests ||--o{ maintenance_work_logs : "append_only_logs"
    maintenance_requests ||--o{ maintenance_costs : "tracks_repair_costs"
    maintenance_costs ||--o{ maintenance_cost_settlements : "settles_approved_fault"
    maintenance_requests ||--o{ maintenance_attachments : "links_evidence"
```

### 3.2. Phân hệ Biểu giá, Hóa đơn, Thu/Chi, Sổ cái Credit, Khiếu nại, Thông báo & Kiểm toán (`billing`, `payment`, `dispute`, `notification`, `audit`)

```mermaid
erDiagram
    boarding_houses ||--o{ utility_tariffs : "versions_tariffs"
    utility_tariffs ||--|{ utility_tariff_tiers : "defines_tiers"
    boarding_houses ||--o{ master_utility_bills : "caps_aggregate_utility"

    contracts ||--o{ invoices : "generates_invoices"
    handovers |o--o| invoices : "move_out_final_bill"
    invoices ||--|{ invoice_lines : "immutable_when_issued"
    invoices ||--o{ invoice_adjustments : "adjusted_by_cn_dn"

    tenant_accounts ||--o{ disputes : "opens_disputes"
    invoices |o--o{ disputes : "disputes_invoice"
    meter_readings |o--o{ disputes : "disputes_reading"
    disputes ||--o{ dispute_attachments : "attaches_evidence"

    landlords ||--o{ landlord_bank_accounts : "configures_receiving_accounts"
    landlord_bank_accounts |o--o{ incoming_payment_events : "ingests_raw_events"
    incoming_payment_events |o--o{ payment_transactions : "verifies_into_inbound_money"
    invoices ||--o{ tenant_payment_reports : "informational_receipt"

    payment_transactions ||--o{ payment_allocations : "allocates_positive_cash"
    invoices |o--o{ payment_allocations : "xor_target_invoice"
    invoice_adjustments |o--o{ payment_allocations : "xor_target_debit_note"
    payment_allocations ||--o{ payment_allocation_reversals : "append_only_reversals"

    tenant_accounts ||--o{ payment_disbursements : "receives_outbound_refunds"
    tenant_accounts ||--o{ credit_ledger_entries : "owns_signed_credit_ledger"
    payment_disbursements |o--o| credit_ledger_entries : "completes_credit_refund"
    payment_disbursements |o--o| deposit_transactions : "completes_deposit_refund"

    deposit_transactions |o--o{ maintenance_cost_settlements : "xor_settled_via_deposit"
    invoice_adjustments |o--o{ maintenance_cost_settlements : "xor_settled_via_debit_note"

    users ||--o{ notifications : "receives_in_app"
    users ||--o{ notification_outbox : "queued_external_alerts"
    landlords |o--o{ audit_logs : "append_only_audit_trail"
```

---

## 4. Ma trận Quan hệ & Bản số (`Relationship Cardinality Matrix`)

| Parent Entity | Child Entity | Cardinality | Delete Rule | Notes |
| :--- | :--- | :---: | :---: | :--- |
| `users` | `landlords` | `1 : 0..1` | `RESTRICT` | Composite `(user_id, is_demo)` isolation. |
| `landlords` | `boarding_houses` | `1 : 0..N` | `RESTRICT` | Propagates `(landlord_id, is_demo)`. |
| `boarding_houses` | `rooms`, `meters` | `1 : 0..N` | `RESTRICT` | Propagates `(boarding_house_id, landlord_id, is_demo)`. |
| `landlords` + `tenants` | `tenant_accounts` | `1 : 0..1` | `RESTRICT` | `UNIQUE(landlord_id, primary_tenant_id)` owns `credit_ledger_entries`. |
| `rooms` | `contracts` | `1 : 0..N` | `RESTRICT` | Max 1 `ACTIVE` + non-overlapping physical `[actual_move_in_at, actual_move_out_at)`. |
| `contracts` | `handovers` | `1 : 0..2` | `RESTRICT` | `UNIQUE(contract_id, handover_type)` (`MOVE_IN`, `MOVE_OUT`). |
| `rooms` + `meters` | `meter_installations` | `1 : 0..N` | `RESTRICT` | Non-overlapping `[installed_at, removed_at)` per room+type and per meter. |
| `meter_installations` | `meter_readings` | `1 : 0..N` | `RESTRICT` | Separate uniqueness for `PERIODIC_MONTHLY` vs `HANDOVER_CUTOFF`. |
| `contracts` | `invoices` | `1 : 0..N` | `RESTRICT` | `MONTHLY_CYCLE`, `MOVE_OUT_FINAL`, `MANUAL_SUPPLEMENT`. |
| `invoices` | `invoice_adjustments` | `1 : 0..N` | `RESTRICT` | `CREDIT_NOTE` reduces invoice obligation; `DEBIT_NOTE` is separate receivable. |
| `incoming_payment_events` | `payment_transactions` | `0..N : 0..1` | `RESTRICT` | Multiple raw webhook/poll observations may link to 1 canonical transaction. |
| `payment_transactions` | `payment_allocations` | `1 : 0..N` | `RESTRICT` | Positive-only; targets `XOR(invoice_id, posted DEBIT_NOTE)`. |
| `payment_allocations` | `payment_allocation_reversals` | `1 : 0..N` | `RESTRICT` | Positive-only append-only reversals capped at `allocated_amount`. |
| `maintenance_costs` | `maintenance_cost_settlements` | `1 : 0..N` | `RESTRICT` | Capped at `approved_tenant_amount` across `XOR(DepositTransaction, DebitNote)`. |

---

## 5. Đặc tả Phi Chuẩn hóa Có Kiểm soát (`Controlled Denormalization` — Mục 16)

Bảng dữ liệu **không** tuyên bố 3NF thuần túy trên các cột số dư tổng hợp; thay vào đó, mọi cột tổng hợp lưu sẵn đều tuân thủ giao thức **Khóa dòng cha (`SELECT ... FOR UPDATE`) + Ghi sổ cái nguyên tử trong cùng Transaction + Đối soát ban đêm Chỉ Đọc (`READ-ONLY Nightly Verifier`)**:

| Table.Column | Canonical Source of Truth | Atomic Update Transaction & Row Lock | Read-Only Reconciliation Equation |
| :--- | :--- | :--- | :--- |
| `tenant_accounts.cached_credit_balance` | `credit_ledger_entries.signed_amount` | Lock `tenant_accounts FOR UPDATE` when inserting `credit_ledger_entries`. | `cached_credit_balance = COALESCE(SUM(signed_amount), 0)` |
| `tenant_accounts.reserved_credit_balance` | Pending `payment_disbursements` (`TENANT_CREDIT_REFUND`) | Lock `tenant_accounts FOR UPDATE` on disbursement `REQUESTED` / `SUCCEEDED` / `FAILED` / `CANCELLED`. | `reserved_credit_balance = SUM(amount) WHERE status IN ('REQUESTED','APPROVED','SUBMITTED')` |
| `contracts.cached_deposit_held` | `deposit_transactions.signed_amount` | Lock `contracts FOR UPDATE` when inserting `deposit_transactions`. | `cached_deposit_held = COALESCE(SUM(signed_amount), 0)` |
| `contracts.reserved_deposit_refund` | Pending `payment_disbursements` (`SECURITY_DEPOSIT_REFUND`) | Lock `contracts FOR UPDATE` across disbursement lifecycle. | `reserved_deposit_refund = SUM(amount) WHERE status IN ('REQUESTED','APPROVED','SUBMITTED')` |
| `payment_transactions.allocated_total` | `payment_allocations` minus `payment_allocation_reversals` | Lock `payment_transactions FOR UPDATE` during allocation or reversal. | `allocated_total = SUM(pa.allocated_amount) - COALESCE(SUM(par.reversal_amount), 0)` |
| `invoices.posted_credit_notes` | Posted `CREDIT_NOTE` rows in `invoice_adjustments` | Lock `invoices FOR UPDATE` when posting a `CREDIT_NOTE`. | `posted_credit_notes = SUM(difference_amount) WHERE adjustment_type='CREDIT_NOTE' AND status='POSTED'` |
| `invoices.cash_allocated` | Net active `payment_allocations` targeting `invoice_id` | Lock `payment_transactions` -> `invoices FOR UPDATE`. | `cash_allocated = SUM(pa.allocated_amount) - COALESCE(SUM(par.reversal_amount), 0)` |
| `invoices.credit_applied` | `credit_ledger_entries` targeting `related_invoice_id` | Lock `invoices` -> `tenant_accounts FOR UPDATE`. | `credit_applied = -SUM(signed_amount) WHERE entry_type IN ('CREDIT_APPLIED_TO_INVOICE','CREDIT_APPLICATION_REVERSAL')` |
| `invoice_adjustments.debit_cash_allocated` & `debit_credit_applied` | Net `payment_allocations` & `credit_ledger_entries` targeting `DEBIT_NOTE` | Lock `payment_transactions` -> `invoice_adjustments` -> `tenant_accounts FOR UPDATE`. | `DebitNoteOutstanding = difference_amount - debit_cash_allocated - debit_credit_applied` |
| `master_utility_bills.allocated_room_total` | Net issued electricity charges across rooms in period | Lock `master_utility_bills FOR UPDATE` during `IssueInvoiceUseCase` / adjustment posting (`BR-23`). | `allocated_room_total <= total_amount` (same VAT basis) |
| `maintenance_costs.settled_tenant_amount` | `maintenance_cost_settlements.amount` | Lock `maintenance_costs FOR UPDATE` when settling via Deposit or Debit Note. | `settled_tenant_amount = COALESCE(SUM(amount), 0) <= approved_tenant_amount` |
