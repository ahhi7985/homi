# 03 — PostgreSQL 16 Constraints, Multi-Tenancy Keys & Index Strategy

Tài liệu này phân tách rạch ròi 5 tầng bảo vệ dữ liệu theo đúng bản chất kỹ thuật của **PostgreSQL 16** (Mục 3.2), tránh tuyệt đối lỗi thiết kế dùng `UNIQUE` quá đơn giản làm hỏng luồng thay đồng hồ hoặc gán sai `CHECK` cho phép tính tổng xuyên dòng.

---

## 1. Phân định 5 Tầng Bảo vệ Toàn vẹn Dữ liệu (Mục 3.2)

| Phân loại Kiểm chứng | Khả năng Vật lý của PostgreSQL | Cơ chế Áp dụng Chính xác trong Smart Boarding House |
| :--- | :--- | :--- |
| **1. Single-Row Validation** | `CHECK` constraint chỉ đọc được các cột trên **cùng một dòng hiện tại**. | • `amount >= 0`, `calendar_days_in_month BETWEEN 28 AND 31`.<br>• `original_gross_total + posted_debit_notes - posted_credit_notes >= 0`.<br>• `allocated_total <= amount` (trên dòng cha đã khóa).<br>• `(location_type = 'ROOM' AND room_id IS NOT NULL) OR (location_type = 'COMMON_AREA' AND room_id IS NULL)` (`MR-02`).<br>• `tx_type <> 'DEDUCTION_DAMAGE' OR evidence_image_id IS NOT NULL` (`BR-31`). |
| **2. Database Uniqueness & Interval Exclusion** | `UNIQUE`, `Partial Unique Index` (`WHERE ...`) và `GiST Exclusion` (`btree_gist`) kiểm tra xuyên dòng trong **cùng một bảng**. | • Cấm dùng `UNIQUE(room_id, meter_type, billing_period)`!<br>• Dùng `Partial Unique Index` trên `(meter_installation_id, billing_period, reading_type) WHERE status = 'APPROVED'` (`BR-13`).<br>• `GiST Exclusion` chặn chồng lấn ngày hợp đồng `ACTIVE` (`BR-01`), chồng lấn nhiệm kỳ lắp đồng hồ (`BR-09`) và chồng lấn ngày hiệu lực biểu giá (`BR-22`). |
| **3. Cross-Table Multi-Tenant Ownership** | **Composite Foreign Keys** (`FOREIGN KEY (a, scope) REFERENCES parent(id, scope)`). | • Chặn gắn `Meter` của Khu trọ A vào `Room` của Khu trọ B trên `meter_installations` (`BR-08`).<br>• Chặn tạo `Contract`, `Dispute` hoặc `MaintenanceRequest` nối chéo dữ liệu giữa hai `LANDLORD` khác nhau (`BR-36`, `MR-01`). |
| **4. Immutability & Append-Only Triggers** | PL/pgSQL `BEFORE UPDATE OR DELETE` Triggers + phân quyền DB Role. | • Chặn mọi lệnh `UPDATE` / `DELETE` trên 5 bảng sổ cái: `audit_logs`, `credit_ledger`, `deposit_transactions`, `incoming_payment_events`, `maintenance_status_events`.<br>• Chặn `DELETE` và chặn sửa `original_gross_total` / `calculation_snapshot` trên `invoices` đã rời `DRAFT` (`BR-24`, `BR-25`).<br>• Chặn sửa/xóa `maintenance_requests` đã `CLOSED` / `REJECTED` / `CANCELLED` (`MR-12`). |
| **5. Cross-Row Aggregate & Transactional Consistency** | Không thể làm bằng `CHECK` đơn lẻ xuyên bảng. | • Khóa dòng cha `SELECT ... FOR UPDATE` theo thứ tự chuẩn (`MasterUtilityBill`, `MeterInstallation`, `PaymentTransaction`, `Invoice`, `TenantAccount`) trong `@Transactional` rồi mới truy vấn dòng trước hoặc cộng dồn cột tổng hợp (`BR-11`, `BR-23`, `BR-28`, `BR-30`). |

---

## 2. Danh mục Partial Unique Indexes & GiST Exclusion Constraints Trọng tâm

### 2.1. Tại sao Cấm Dùng `UNIQUE(room_id, meter_type, billing_period)`?
Khi phòng `P101` thay đồng hồ điện hỏng ngày `15/04`, kỳ `2027-04` có **2 lượt lắp đặt hợp lệ** (`INST-1` chốt cuối `1.600 kWh` và `INST-2` chốt kỳ `150 kWh`). Thiết kế chuẩn gồm 3 ràng buộc phối hợp:
1. `uq_active_install_room_type`: `UNIQUE (room_id, meter_type) WHERE status = 'ACTIVE'` trên `meter_installations` (`BR-08`).
2. `uq_active_install_meter`: `UNIQUE (meter_id) WHERE status = 'ACTIVE'` trên `meter_installations` (`BR-09`).
3. `ex_meter_install_room_time` & `ex_meter_install_meter_time`: `EXCLUDE USING gist (room_id WITH =, meter_type WITH =, tstzrange(installed_at, removed_at, '[)') WITH &&)` chặn hai đồng hồ cùng loại hoạt động đè giờ nhau trên một phòng.
4. `uq_approved_reading_install_cycle`: `UNIQUE (meter_installation_id, billing_period, reading_type) WHERE status = 'APPROVED'` trên `meter_readings` (`BR-13`).

### 2.2. Hợp đồng, Biểu giá & Đối soát Thanh toán
* **`uq_active_contract_per_room` & `ex_active_contract_daterange` (`BR-01`):**
  * `CREATE UNIQUE INDEX uq_active_contract_per_room ON contracts (room_id) WHERE status = 'ACTIVE';`
  * `EXCLUDE USING gist (room_id WITH =, daterange(start_date, effective_end_date, '[]') WITH &&) WHERE (status = 'ACTIVE')`
* **`uq_primary_occupant_per_contract`:** `UNIQUE (contract_id) WHERE occupant_role = 'PRIMARY_BILLING'` trên `contract_occupants`.
* **`ex_tariff_effective_daterange` (`BR-22`):** `EXCLUDE USING gist (boarding_house_id WITH =, utility_type WITH =, daterange(effective_from, effective_to, '[]') WITH &&)` trên `utility_tariffs` đảm bảo tại một ngày bất kỳ chỉ có đúng 01 biểu giá hiệu lực cho mỗi khu trọ.
* **`uq_payment_tx_provider_acct_ext` (`BR-27`):** `UNIQUE (provider, destination_bank_account, external_tx_id)` trên `payment_transactions` và `UNIQUE (provider, provider_event_id)` trên `incoming_payment_events`.

---

## 3. Chiến lược Đánh Chỉ mục Truy vấn & Hàng đợi Nền (Supporting Index Strategy)

Để tối ưu hiệu năng mà không tạo Index thừa làm chậm lệnh `INSERT`:

1. **Index Hàng đợi Worker `FOR UPDATE SKIP LOCKED` (Partial Indexes siêu gọn):**
   * `idx_ai_outbox_claimable`: `ON ai_processing_outbox (next_run_at, lease_expires_at) WHERE status IN ('PENDING', 'PROCESSING')` — chỉ đánh index các job chưa xong, giữ kích thước index gần như bằng `0` sau khi xử lý xong!
   * `idx_notif_outbox_claimable`: `ON notification_outbox (priority, next_run_at, lease_expires_at) WHERE status IN ('PENDING', 'PROCESSING')`.
   * `idx_orphan_media_cleanup`: `ON image_metadata (upload_lease_expires_at) WHERE storage_status = 'UPLOADING'`.
2. **Index Phát hiện Giao dịch Trùng Xuyên Cổng (`BR-27`):**
   * `idx_payment_tx_cross_provider_ref`: `ON payment_transactions (destination_bank_account, bank_transaction_reference) WHERE bank_transaction_reference IS NOT NULL` — phục vụ kiểm tra trùng mã `FT...` giữa SePay và Casso V3 trong `< 1ms`.
3. **Index Truy vấn Nghiệp vụ Thường xuyên & Trạng thái Suy dẫn (`BR-33`, `MR-04`):**
   * `idx_invoices_overdue_scan`: `ON invoices (due_date, contract_id) WHERE invoice_status = 'ISSUED' AND payment_status IN ('UNPAID', 'PARTIALLY_PAID')` — tăng tốc tính trạng thái suy dẫn `OVERDUE` và Job nhắc tiền hàng sáng.
   * `idx_contracts_expiry_scan`: `ON contracts (effective_end_date, boarding_house_id) WHERE status = 'ACTIVE'`.
   * `idx_maint_emergency_dashboard`: `ON maintenance_requests (landlord_id, assessed_priority, reported_at DESC) WHERE status NOT IN ('CLOSED', 'REJECTED', 'CANCELLED')` — phục vụ ghim Banner Đỏ sự cố `EMERGENCY` tức thì trên Dashboard Chủ trọ.
   * `idx_audit_logs_entity_lookup`: `ON audit_logs (landlord_id, entity_type, entity_id, created_at DESC)` và `ON audit_logs (correlation_id)`.
