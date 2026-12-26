# 04 — Flyway 12.4.0 Migration Policy, Least-Privilege Roles & 33-Scenario Test Guide

Tài liệu này quy định chính sách phiên bản hóa **Flyway `12.4.0`**, mô hình đặc quyền tối thiểu của role runtime **`sbh_app`**, cấu hình **Hibernate `7.4.15.Final` `ddl-auto=validate`** và hướng dẫn chạy bộ **33 kịch bản kiểm thử tích hợp & đồng thời trên PostgreSQL 16 (Testcontainers)**.

---

## 1. Chính sách Phiên bản Hóa Flyway (Mục 20)

1. **Kiểm tra Lịch sử Trước Khi Cập nhật `V1__init_schema.sql`:**
   * Bản thảo `V1__init_schema.sql` trước đó chỉ mới chạy trên container CI dùng một lần (`ephemeral container`) thuộc nhánh `phase-3/database-and-flyway` (PR #23 chưa merge vào `main` và chưa triển khai lên bất kỳ môi trường lưu trữ dùng chung nào). Do đó, việc hợp nhất toàn bộ hiệu chỉnh P0/P1/P2 trực tiếp vào `V1__init_schema.sql` trước khi đóng Gate 3 là hoàn toàn chuẩn xác và giữ sạch lịch sử khởi tạo.
   * **Quy tắc sau khi duyệt Gate 3 & merge vào `main`:** `V1__init_schema.sql` trở thành bất biến vĩnh viễn. Mọi thay đổi schema ở Phase 4 bắt buộc tạo file tăng dần `V2__...sql`, `V3__...sql` (tuyệt đối không sửa file migration đã merge để bảo toàn Flyway checksum).
2. **Cấm `ddl-auto=update`:**
   * Mọi cấu hình Spring Boot (`application.yml` ở `dev`, `test`, `prod`) bắt buộc đặt:
     ```yaml
     spring:
       jpa:
         open-in-view: false
         hibernate:
           ddl-auto: validate
       flyway:
         enabled: true
         locations: classpath:db/migration
     ```

---

## 2. Phân tách Quyền Tài khoản PostgreSQL (`sbh_migrator` vs `sbh_app` — Mục 15)

1. **`sbh_migrator` (DDL Migration Owner):** Chạy Flyway khi khởi động để tạo extension `btree_gist`, bảng, index, hàm và trigger; là chủ sở hữu (`OWNER`) của các bảng nên `sbh_app` không bao giờ có quyền `DROP` hoặc `ALTER` bảng/trigger.
2. **`sbh_app` (Application Runtime HikariCP Role):**
   * Được khởi tạo với `NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS`.
   * Trong Mục 12 của `V1__init_schema.sql`, hệ thống tự động thu hồi quyền sửa/xóa ở cấp độ PostgreSQL Engine:
     * **`REVOKE UPDATE, DELETE, TRUNCATE`** trên 7 bảng sổ cái & nhật ký append-only: `audit_logs`, `credit_ledger_entries`, `deposit_transactions`, `payment_allocations`, `payment_allocation_reversals`, `maintenance_work_logs`, `maintenance_cost_settlements`.
     * **`REVOKE DELETE, TRUNCATE`** trên 5 bảng chứng cứ gốc & giao dịch tài chính: `incoming_payment_events`, `payment_transactions`, `payment_disbursements`, `image_metadata`, `maintenance_requests`.
     * **`REVOKE TRUNCATE`** trên toàn bộ 43 bảng trong schema `public`.

---

## 3. Hướng dẫn Thực thi Bộ Kiểm thử 33 Kịch bản (`Testcontainers + Concurrency + Hibernate Validate`)

Toàn bộ bộ kiểm thử tự động nằm tại `docs/database/phase3-verifier/` (sử dụng đúng **Java 21 + Spring Boot `4.1.3` BOM + Hibernate `7.4.15.Final` + Flyway `12.4.0` + Testcontainers `2.0.5` + `postgres:16-alpine`**):

```bash
cd docs/database/phase3-verifier
mvn -B test
```

### Danh sách 33 Kịch bản Được Kiểm chứng Thực tế (`Phase3DatabaseGate33IntegrationTests`)
* **S01:** Chặn nối chéo dữ liệu xuyên 2 Landlord bằng Composite FK (`fk_contracts_ta_landlord_demo`).
* **S02:** Chặn lắp `Meter` của Khu trọ B vào `Room` của Khu trọ A (`fk_mi_meter_bh_landlord_type`).
* **S03 & S04:** Chặn lắp trùng 1 đồng hồ vật lý ở 2 phòng đè thời gian (`ex_mi_physical_meter_time`) và chặn 2 đồng hồ cùng loại đè thời gian trên 1 phòng (`ex_mi_room_type_time`).
* **S05:** Thay đồng hồ giữa tháng (`1000 -> 1600 = 600 kWh` + `0 -> 150 = 150 kWh` = `750 kWh`) dùng nguồn sự thật duy nhất trên `meter_installations` + `meter_readings`.
* **S06:** Đồng hồ cũ hỏng cháy màn hình (`UNREADABLE` bắt buộc `final_reading IS NULL` + ảnh sự cố + lý do; chặn hành vi bịa số đo).
* **S07:** Nhiều đợt bàn giao (`MOVE_OUT` sáng 10:00, `MOVE_IN` chiều 14:00) trong cùng 1 tháng dương lịch với các bản ghi `HANDOVER_CUTOFF (APPROVED)` riêng biệt.
* **S08:** Chặn duyệt trùng 2 chỉ số `PERIODIC_MONTHLY (APPROVED)` cho cùng `(meter_installation_id, billing_period)`.
* **S09 & S10:** Chặn chồng lấn chiếm hữu vật lý thực tế `[actual_move_in_at, actual_move_out_at)` và kiểm chứng chia tiền phòng theo ngày dương lịch thực tế gộp ngày đầu/cuối tại `Asia/Ho_Chi_Minh`.
* **S11:** Kiểm chứng Trigger 2 chiều (`rooms <-> contracts` lúc `COMMIT`): cấm để `Room = AVAILABLE` khi còn chiếm hữu vật lý và cấm kích hoạt `Contract = ACTIVE` mà quên chuyển `Room -> OCCUPIED`.
* **S12 – S15:** Hóa đơn `DRAFT` cho phép `NULL` snapshot; khóa bất biến `ISSUED` `invoices`, `invoice_lines` và chứng từ `POSTED` `invoice_adjustments`.
* **S16 – S18:** Hạch toán chuẩn `CREDIT_NOTE` sau khi đã trả đủ (sinh `500.000 VND` Credit), `CREDIT_NOTE` sau khi trả một phần (chặn sinh Credit ảo, còn nợ `1.000.000 VND`), và `DEBIT_NOTE` độc lập trên hóa đơn đã `PAID` (giữ nguyên hóa đơn gốc `PAID`).
* **S19 – S20:** **Kiểm thử đa luồng thực tế (`CountDownLatch` 2 threads song song)** khóa dòng cha chống phân bổ vượt tiền giao dịch (`PaymentAllocation`) và chặn hoàn tác vượt số tiền phân bổ gốc (`PaymentAllocationReversal`).
* **S21 – S23:** Chống trùng sự kiện SePay v2, chống trùng sự kiện Casso V3, và phát hiện cùng 1 mã giao dịch ngân hàng `FT...` báo về từ cả 2 cổng để đưa vào `MANUAL_REVIEW` (chặn tự động cộng tiền 2 lần).
* **S24 – S26:** **Kiểm thử đa luồng thực tế (`CountDownLatch` 2 threads song song)** chống tiêu trùng số dư `CreditLedger`; cơ chế giữ chỗ `reserved_credit_balance` chống hoàn tiền trùng qua `payment_disbursements`; và kiểm chứng khấu trừ hư hỏng/hoàn cọc `DepositTransaction`.
* **S27:** Chống thu trùng 2 lần chi phí sửa chữa (`MaintenanceCostSettlement`: đã trừ cọc `250k` trên chi phí `400k` thì không thể xuất tiếp `Debit Note` `400k`).
* **S28:** Chặn phân bổ giao dịch `Demo` vào hóa đơn `Production` bằng Composite FK có chiều `is_demo` và `chk_ptx_demo_firewall`.
* **S29:** Chặn job dọn ảnh mồ côi thu hồi ảnh đang `UPLOADING` còn hạn lease hoặc xóa ảnh bằng chứng đã `COMMITTED`.
* **S30 – S31:** Kiểm chứng Trigger append-only trên `audit_logs` và mở kết nối JDBC trực tiếp bằng tài khoản runtime **`sbh_app`** xác nhận `NOSUPERUSER`, `NOBYPASSRLS` và lỗi `permission denied` khi gọi `UPDATE` / `DELETE` / `TRUNCATE` trên sổ cái.
* **S32 – S33:** Kiểm chứng Flyway `12.4.0` migrate sạch từ đầu đủ **43 bảng** trên PostgreSQL 16 và **Hibernate `7.4.15.Final` `ddl-auto=validate`** khởi động thành công 100%.
