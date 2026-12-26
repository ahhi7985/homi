# 03 — PostgreSQL 16 Constraints, Multi-Tenancy Keys, Triggers & Index Matrices

Tài liệu này cung cấp đầy đủ các ma trận kỹ thuật của `V1__init_schema.sql`: **Composite Foreign Key Matrix**, **Unique & Partial Unique Index Matrix**, **GiST Exclusion Matrix**, **CHECK Constraint Matrix**, **Trigger Inventory**, **Index & Performance Strategy** và **Ma trận Truy vết 50 Quy tắc (`BR-01..38` & `MR-01..12`)**.

---

## 1. Ma trận Khóa Ngoại Tổ hợp Đa Thuê Bao & Cô lập Demo (`Composite Foreign Key Matrix` — Mục 11 & 12)

Mọi khóa ngoại tổ hợp dưới đây đều tham chiếu tới khóa `UNIQUE` bao gồm `landlord_id`, `boarding_house_id`, `tenant_account_id` và `is_demo`, chặn đứng hoàn toàn việc nối chéo dữ liệu giữa hai Chủ trọ hoặc trộn dữ liệu `Demo` vào `Production` ngay ở tầng PostgreSQL Engine:

| Child Table | Constraint Name | Child Columns | Referenced Parent (`UNIQUE` Target) | Isolation Guaranteed |
| :--- | :--- | :--- | :--- | :--- |
| `landlords` | `fk_landlords_user_demo` | `(user_id, is_demo)` | `users(id, is_demo)` | Demo user <-> Demo landlord |
| `boarding_houses` | `fk_bh_landlord_demo` | `(landlord_id, is_demo)` | `landlords(id, is_demo)` | Landlord + Demo scope |
| `rooms` | `fk_rooms_bh_landlord_demo` | `(boarding_house_id, landlord_id, is_demo)` | `boarding_houses(id, landlord_id, is_demo)` | Room <-> House <-> Landlord + Demo |
| `meters` | `fk_meters_bh_landlord_demo` | `(boarding_house_id, landlord_id, is_demo)` | `boarding_houses(id, landlord_id, is_demo)` | Meter <-> House <-> Landlord + Demo |
| `image_metadata` | `fk_image_landlord_demo` | `(landlord_id, is_demo)` | `landlords(id, is_demo)` | Media <-> Landlord + Demo |
| `image_metadata` | `fk_image_parent_original_same_landlord` | `(parent_original_image_id, landlord_id)` | `image_metadata(id, landlord_id)` | Derived ROI <-> Same Landlord Original |
| `tenants` | `fk_tenants_landlord_demo` | `(landlord_id, is_demo)` | `landlords(id, is_demo)` | Tenant <-> Landlord + Demo |
| `tenant_accounts` | `fk_ta_tenant_landlord_demo` | `(primary_tenant_id, landlord_id, is_demo)` | `tenants(id, landlord_id, is_demo)` | Account <-> Tenant <-> Landlord + Demo |
| `contracts` | `fk_contracts_room_bh_landlord_demo` | `(room_id, boarding_house_id, landlord_id, is_demo)` | `rooms(id, boarding_house_id, landlord_id, is_demo)` | Contract <-> Room <-> House + Demo |
| `contracts` | `fk_contracts_ta_landlord_demo` | `(tenant_account_id, landlord_id, is_demo)` | `tenant_accounts(id, landlord_id, is_demo)` | Contract <-> TenantAccount + Demo |
| `contract_occupants` | `fk_co_contract_landlord` & `fk_co_tenant_landlord` | `(contract_id, landlord_id)`, `(tenant_id, landlord_id)` | `contracts`, `tenants` | Occupants belong to same Landlord |
| `handovers` | `fk_handover_contract_room_bh_landlord` | `(contract_id, room_id, boarding_house_id, landlord_id)` | `contracts(id, room_id, boarding_house_id, landlord_id)` | Handover matches Contract & Room |
| `meter_installations` | `fk_mi_room_bh_landlord` & `fk_mi_meter_bh_landlord_type` | `(room_id, boarding_house_id, landlord_id)`, `(meter_id, boarding_house_id, landlord_id, meter_type)` | `rooms`, `meters` | Blocks cross-house meter & type mismatch |
| `meter_readings` | `fk_mr_mi_room_bh_landlord` & `fk_mr_handover_room_bh_landlord` | `(meter_installation_id, room_id, boarding_house_id, landlord_id)`, `(handover_id, room_id, boarding_house_id, landlord_id)` | `meter_installations`, `handovers` | Reading matches Installation, Room & Handover |
| `invoices` | `fk_invoices_contract_room_ta_landlord_demo` | `(contract_id, room_id, tenant_account_id, landlord_id, is_demo)` | `contracts(id, room_id, tenant_account_id, landlord_id, is_demo)` | Invoice matches Contract, Room, Account & Demo |
| `invoice_adjustments` | `fk_adj_orig_inv_ta_landlord_demo` | `(original_invoice_id, tenant_account_id, landlord_id, is_demo)` | `invoices(id, tenant_account_id, landlord_id, is_demo)` | CN/DN matches Invoice, Account & Demo |
| `payment_transactions` | `fk_ptx_lba_landlord_demo` & `fk_ptx_event_landlord_demo` | `(landlord_bank_account_id, landlord_id, is_demo)`, `(source_event_id, landlord_id, is_demo)` | `landlord_bank_accounts`, `incoming_payment_events` | Inbound Tx matches Bank Account, Event & Demo |
| `payment_allocations` | `fk_pa_ptx_landlord_demo`, `fk_pa_invoice_ta_landlord_demo`, `fk_pa_debit_adj_ta_landlord_demo` | `(payment_transaction_id, landlord_id, is_demo)`, `(invoice_id, tenant_account_id, landlord_id, is_demo)`, `(invoice_adjustment_id, tenant_account_id, landlord_id, is_demo, target_adjustment_type)` | `payment_transactions`, `invoices`, `invoice_adjustments` | Blocks cross-landlord, cross-environment (`Demo <-> Prod`), and `CREDIT_NOTE` allocations |
| `credit_ledger_entries` | `fk_cle_ta_landlord_demo`, `fk_cle_invoice_ta_landlord_demo`, `fk_cle_disbursement_landlord_demo` | `(tenant_account_id, landlord_id, is_demo)`, `(related_invoice_id, tenant_account_id, landlord_id, is_demo)`, `(disbursement_id, landlord_id, is_demo)` | `tenant_accounts`, `invoices`, `payment_disbursements` | Credit strictly bound to TenantAccount + Demo |
| `maintenance_requests` | `fk_mrq_room_bh_landlord_demo`, `fk_mrq_contract_bh_landlord`, `fk_mrq_tenant_landlord_demo` | `(room_id, boarding_house_id, landlord_id, is_demo)`, `(contract_id, boarding_house_id, landlord_id)`, `(tenant_id, landlord_id, is_demo)` | `rooms`, `contracts`, `tenants` | Maintenance isolated by House, Landlord & Demo |
| `maintenance_cost_settlements` | `fk_mcs_cost_landlord`, `fk_mcs_deposit_tx_landlord`, `fk_mcs_debit_adj_landlord` | `(maintenance_cost_id, landlord_id)`, `(deposit_transaction_id, landlord_id)`, `(invoice_adjustment_id, landlord_id)` | `maintenance_costs`, `deposit_transactions`, `invoice_adjustments` | Settlement bound to same Landlord |
| *All Attachment FKs* | `fk_*_image_landlord` | `(image_id, landlord_id)` | `image_metadata(id, landlord_id)` | Prevents attaching another Landlord's photo |

---

## 2. Ma trận Unique, Partial Unique Indexes & GiST Exclusion Constraints

### 2.1. Partial Unique Indexes Trọng tâm
| Index Name | Table | Indexed Columns | Predicate (`WHERE`) | Business Purpose |
| :--- | :--- | :--- | :--- | :--- |
| `uq_tenants_landlord_user` | `tenants` | `(landlord_id, user_id)` | `user_id IS NOT NULL` | 1 login user maps to at most 1 tenant profile per landlord. |
| `uq_active_contract_per_room` | `contracts` | `(room_id)` | `status = 'ACTIVE'` | At most 1 `ACTIVE` contract per room (`BR-01`). |
| `uq_primary_occupant_per_contract` | `contract_occupants` | `(contract_id)` | `occupant_role = 'PRIMARY_BILLING'` | Exactly 1 primary billing occupant record per contract. |
| `uq_mi_active_room_type` | `meter_installations` | `(room_id, meter_type)` | `status = 'ACTIVE'` | Max 1 active electricity & 1 active water meter per room (`BR-08`). |
| `uq_mi_active_physical_meter` | `meter_installations` | `(meter_id)` | `status = 'ACTIVE'` | 1 physical meter active in at most 1 room (`BR-09`). |
| `uq_mr_approved_periodic` | `meter_readings` | `(meter_installation_id, billing_period)` | `status = 'APPROVED' AND reading_type = 'PERIODIC_MONTHLY'` | Prevents duplicate monthly readings while allowing mid-month meter replacement (`BR-12`, `BR-13`). |
| `uq_mr_approved_handover` | `meter_readings` | `(handover_id, meter_installation_id)` | `status = 'APPROVED' AND reading_type = 'HANDOVER_CUTOFF'` | Supports multiple move-out/move-in handovers within the same calendar month! |
| `uq_inv_monthly_cycle_active` | `invoices` | `(contract_id, billing_period)` | `invoice_type = 'MONTHLY_CYCLE' AND invoice_status IN ('DRAFT','ISSUED')` | 1 active monthly cycle bill per contract & period. |
| `uq_inv_move_out_final_active` | `invoices` | `(contract_id, move_out_handover_id)` | `invoice_type = 'MOVE_OUT_FINAL' AND invoice_status IN ('DRAFT','ISSUED')` | 1 final settlement bill per move-out handover without blocking monthly bills. |
| `uq_inv_manual_supplement_source` | `invoices` | `(landlord_id, supplement_source_ref)` | `invoice_type = 'MANUAL_SUPPLEMENT' AND invoice_status <> 'VOIDED'` | Allows multiple distinct authorized supplemental bills with idempotent source refs. |
| `uq_cle_one_refund_per_disbursement` | `credit_ledger_entries` | `(disbursement_id)` | `disbursement_id IS NOT NULL AND entry_type = 'CREDIT_REFUND'` | Prevents double-debiting a credit refund payout (`P0-4.3`). |

### 2.2. GiST Exclusion Constraints (`btree_gist`)
| Constraint Name | Table | Exclusion Expression | Exact Interval Semantics |
| :--- | :--- | :--- | :--- |
| `ex_contracts_physical_possession` | `contracts` | `room_id WITH =, tstzrange(actual_move_in_at, COALESCE(actual_move_out_at, 'infinity'), '[)') WITH && WHERE (actual_move_in_at IS NOT NULL)` | Half-open `[in, out)`: outgoing handover at `10:00` and incoming handover at `14:00` on the same day never collide, while any unreturned room (`actual_move_out_at IS NULL`, even if contract `ENDED`) blocks new occupancy! |
| `ex_mi_room_type_time` | `meter_installations` | `room_id WITH =, meter_type WITH =, tstzrange(installed_at, COALESCE(removed_at, 'infinity'), '[)') WITH &&` | Half-open `[installed_at, removed_at)`: old meter removed at `10:00:00` and new meter installed at `10:00:00` transition seamlessly without overlap. |
| `ex_mi_physical_meter_time` | `meter_installations` | `meter_id WITH =, tstzrange(installed_at, COALESCE(removed_at, 'infinity'), '[)') WITH &&` | Prevents 1 physical meter from overlapping across different rooms in history. |
| `ex_tariff_effective_daterange` | `utility_tariffs` | `boarding_house_id WITH =, utility_type WITH =, daterange(effective_from, COALESCE(effective_to, 'infinity'), '[)') WITH &&` | Guarantees unambiguous tariff lookup for any billing date. |

---

## 3. Danh mục CHECK Constraints & Triggers (`CHECK & Trigger Inventory`)

### 3.1. Các Nhóm `CHECK` Constraint Cốt lõi
1. **Ngày mùng 1 đầu tháng cho `billing_period DATE`:** `billing_period = DATE_TRUNC('month', billing_period)::date` trên `meter_readings`, `invoices`, `master_utility_bills`.
2. **Xử lý đồng hồ cũ hỏng không đọc được (`chk_mi_active_vs_closed_state`):** `READABLE` bắt buộc `final_reading >= initial_reading`; `UNREADABLE` bắt buộc `final_reading IS NULL` + ảnh sự cố + lý do (cấm bịa số đo).
3. **Phương trình Kế toán Hóa đơn & Điều chỉnh (`chk_inv_accounting_equations`, `chk_inv_payment_status_sync`, `chk_adj_type_settlement_rules`):**
   * `AdjustedInvoiceObligation = original_gross_total - posted_credit_notes >= 0`.
   * `excess_credited_total <= GREATEST((cash_allocated + credit_applied) - (original_gross_total - posted_credit_notes), 0)` — chặn đứng lỗi sinh Credit ảo khi hóa đơn mới trả một phần!
   * `DEBIT_NOTE` kiểm soát `debit_cash_allocated + debit_credit_applied <= difference_amount` và đồng bộ `debit_payment_status`.
4. **Phân bổ thanh toán dương & XOR đích (`chk_pa_positive_only`, `chk_pa_xor_receivable_target`):** `allocated_amount > 0` và chỉ trỏ vào `invoice_id` HOẶC `invoice_adjustment_id` loại `DEBIT_NOTE`.
5. **Chống thu trùng chi phí sửa chữa (`chk_mc_amounts_and_cap`, `chk_mcs_xor_target`):** `settled_tenant_amount <= approved_tenant_amount <= amount` và mỗi dòng kết chuyển chỉ đi vào `DepositTransaction` HOẶC `DEBIT_NOTE`.
6. **Bức tường lửa Demo & Phong bì mã hóa AES-256-GCM (`chk_ptx_demo_firewall`, `chk_tenants_aes_gcm_envelope`):** Cấm trộn `DEMO_SANDBOX` với `is_demo = FALSE`; ép `OCTET_LENGTH(national_id_iv) = 12`, `national_id_key_version >= 1`, `AES-256-GCM`.

### 3.2. Danh mục 10 Nhóm Triggers Bảo vệ Toàn vẹn
| Trigger Function | Attached Table(s) | Timing | Enforcement Responsibility |
| :--- | :--- | :--- | :--- |
| `fn_prevent_append_only_mutation` | `audit_logs`, `credit_ledger_entries`, `deposit_transactions`, `payment_allocations`, `payment_allocation_reversals`, `maintenance_work_logs`, `maintenance_cost_settlements` | `BEFORE UPDATE OR DELETE` | Chặn tuyệt đối mọi sửa/xóa trên **7 bảng sổ cái & nhật ký append-only** (`ERRCODE 55000`). |
| `fn_guard_allocation_reversal_cap` | `payment_allocation_reversals` | `BEFORE INSERT` | Khóa đọc dòng `payment_allocations` gốc và chặn tổng hoàn tác vượt quá `allocated_amount` ban đầu. |
| `fn_protect_incoming_payment_events` | `incoming_payment_events` | `BEFORE UPDATE OR DELETE` | Cấm xóa sự kiện cổng thanh toán và khóa bất biến `raw_payload_json`, `payload_sha256`, `provider_event_id`. |
| `fn_protect_completed_disbursements` | `payment_disbursements` | `BEFORE UPDATE OR DELETE` | Cấm xóa phiếu chi và khóa bất biến sau khi phiếu chi hoàn tiền đã `SUCCEEDED`. |
| `fn_protect_issued_invoices` | `invoices` | `BEFORE UPDATE OR DELETE` | Cấm xóa hóa đơn khác `DRAFT`, khóa bất biến `original_gross_total` & `financial_snapshot_json`, cấm chuyển hóa đơn đã thu tiền sang `VOIDED`/`SUPERSEDED`. |
| `fn_protect_issued_invoice_lines` | `invoice_lines` | `BEFORE INSERT OR UPDATE OR DELETE` | Cấm thêm/sửa/xóa dòng chi tiết của hóa đơn đã rời `DRAFT`. |
| `fn_protect_posted_invoice_adjustments` | `invoice_adjustments` | `BEFORE UPDATE OR DELETE` | Khóa bất biến chứng từ `POSTED` (không cho sửa số tiền hay hủy; chỉ cho phép cập nhật tiến độ thu tiền của `DEBIT_NOTE`). |
| `fn_verify_allocation_target_posted` | `payment_allocations` | `BEFORE INSERT` | Đảm bảo chỉ phân bổ tiền vào `Invoice` đã `ISSUED` hoặc `DEBIT_NOTE` đã `POSTED`. |
| `fn_protect_committed_images` | `image_metadata` | `BEFORE INSERT OR UPDATE OR DELETE` | Bắt buộc ảnh phái sinh trỏ về ảnh `ORIGINAL`; chặn job dọn rác thu hồi ảnh `UPLOADING` còn hạn lease; khóa bất biến ảnh `COMMITTED`. |
| `fn_verify_room_contract_bidirectional_state` | `rooms` **VÀ** `contracts` | `AFTER INSERT OR UPDATE` (`DEFERRABLE INITIALLY DEFERRED`) | **Kiểm tra 2 chiều lúc COMMIT:** Có chiếm hữu vật lý chưa bàn giao trả phòng (`actual_move_in_at IS NOT NULL AND actual_move_out_at IS NULL`) `<=>` `rooms.status = 'OCCUPIED'`. |

---

## 4. Chiến lược Chỉ mục & Chi phí Ghi (`Index & Performance Strategy` — Mục 17)

1. **Ma trận Chỉ mục Truy vấn Đã Tối ưu:**
   * `idx_rooms_bh_status` (`boarding_house_id, status`) — lọc danh sách phòng theo khu trọ.
   * `idx_contracts_room_status`, `idx_contracts_ta_status`, `idx_contracts_expiry_scan` — truy vấn hợp đồng theo phòng, tài khoản khách và quét sắp hết hạn (`EXPIRING_SOON`).
   * `idx_mi_room_status`, `idx_mi_meter_status` — tìm đồng hồ đang gắn tại phòng.
   * `idx_mr_install_submitted` (`meter_installation_id, submitted_at DESC`) & `idx_mr_handover_install` — lấy chỉ số mới nhất và chỉ số bàn giao.
   * `idx_vao_claimable` & `idx_notif_outbox_claimable` — **Partial Index** chỉ đánh các dòng `WHERE status IN ('PENDING', 'PROCESSING')`, giúp worker `FOR UPDATE SKIP LOCKED` quét trong `< 1ms` với kích thước index gần bằng `0`.
   * `idx_tariffs_bh_type_effective` — tra biểu giá hiệu lực theo khu trọ & ngày.
   * `idx_invoices_ta_period` & `idx_invoices_overdue_scan` — lịch sử hóa đơn của khách và quét hóa đơn quá hạn (`OVERDUE`).
   * `idx_ptx_bank_status`, `idx_ptx_cross_provider_ref`, `idx_ipe_provider_status` — đối soát thu tiền & phát hiện trùng mã tham chiếu ngân hàng xuyên cổng SePay/Casso.
   * `idx_pa_ptx`, `idx_pa_invoice`, `idx_pa_adjustment`, `idx_par_original_alloc` — truy vết phân bổ & hoàn tác thanh toán.
   * `idx_cle_ta_created` & `idx_pd_status_ta` — sao kê sổ cái Credit và hàng đợi hoàn tiền ra.
   * `idx_maint_bh_status_prio` — ghim sự cố `EMERGENCY`/`URGENT` lên Dashboard Chủ trọ.
   * `idx_notifications_user_unread` & `idx_image_parent_original`.
2. **Kiểm soát Chi phí Ghi (`Write Amplification Control`):**
   * Mỗi B-Tree/GiST index bổ sung tiêu tốn thêm I/O cập nhật trang index và chi phí WAL khi `INSERT`/`UPDATE` (và ngăn tối ưu hóa PostgreSQL HOT — *Heap-Only Tuple* update nếu cột được đánh index bị sửa thường xuyên). Do đó, schema loại bỏ các index đơn lẻ bị trùng tiền tố với `UNIQUE` tổ hợp có sẵn và dùng **Partial Indexes** cho mọi hàng đợi trạng thái ngắn hạn (`Outbox`, `UPLOADING` media, `OVERDUE` invoices).

---

## 5. Ma trận Truy vết Toàn diện 50 Quy tắc (`BR-01..38` & `MR-01..12` -> Database Objects & Tests)

| Rule Group | Tables & Constraints Enforcing Rule | Verified By Gate-3 Test |
| :--- | :--- | :---: |
| **`BR-01..BR-07`** *(Room, Contract, Handover, Renewal)* | `rooms`, `contracts` (`uq_active_contract_per_room`, `ex_contracts_physical_possession`, `previous_contract_id UNIQUE`), `handovers`, `fn_verify_room_contract_bidirectional_state` | `S07`, `S09`, `S10`, `S11` |
| **`BR-08..BR-16`** *(Meter, Installation, Replacement, Unreadable, OCR Outbox)* | `meters` (`chk_meters_physical_status`), `meter_installations` (`fk_mi_meter_bh_landlord_type`, `ex_mi_room_type_time`, `ex_mi_physical_meter_time`, `chk_mi_active_vs_closed_state`), `meter_readings` (`uq_mr_approved_periodic`, `uq_mr_approved_handover`, `chk_mr_approved_monotonic`), `vision_ai_outbox` | `S02`–`S08` |
| **`BR-17..BR-25`** *(Calendar Proration, EVN Quota & Master Cap, Snapshot, Invoice Immutability)* | `contract_occupants` (`chk_occupant_quota_evidence`), `utility_tariffs` (`ex_tariff_effective_daterange`), `master_utility_bills` (`chk_mub_amounts`), `invoices` (`chk_inv_issued_snapshot`, `fn_protect_issued_invoices`), `invoice_lines` (`fn_protect_issued_invoice_lines`) | `S10`, `S12`–`S14` |
| **`BR-26..BR-32`, `BR-35`** *(Payment Ingestion, Allocations, Reversals, Credit, Deposit, Disbursements, CN/DN)* | `incoming_payment_events`, `payment_transactions`, `tenant_payment_reports`, `payment_allocations` (`chk_pa_xor_receivable_target`), `payment_allocation_reversals` (`fn_guard_allocation_reversal_cap`), `invoice_adjustments` (`fn_protect_posted_invoice_adjustments`), `credit_ledger_entries`, `deposit_transactions`, `payment_disbursements` | `S15`–`S26` |
| **`BR-33..BR-34`, `BR-36..BR-38`** *(Derived States, Disputes, Multi-Tenancy, AES-GCM PDPL, AuditLog, Demo Firewall)* | `disputes`, `tenants` (`chk_tenants_aes_gcm_envelope`), `image_metadata` (`fn_protect_committed_images`), `audit_logs` (`fn_prevent_append_only_mutation` + `sbh_app` `REVOKE`), all `*_demo` Composite FKs | `S01`, `S28`–`S33` |
| **`MR-01..MR-12`** *(Maintenance Lifecycle, Common Area, Operational Costs & No Double-Collection Settlement)* | `maintenance_requests` (`chk_mrq_location_room`, `fn_protect_terminal_maintenance_requests`), `maintenance_work_logs`, `maintenance_costs` (`chk_mc_amounts_and_cap`), `maintenance_cost_settlements` (`chk_mcs_xor_target`), `maintenance_attachments` | `S27` + Smoke Suite |
