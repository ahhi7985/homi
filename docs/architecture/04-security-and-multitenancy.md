# 04 — Security, Authorization & Multi-Tenancy Architecture

Tài liệu này định nghĩa kiến trúc xác thực, phân quyền và chiến lược **cô lập dữ liệu đa thuê bao (Multi-tenancy)** đảm bảo `BR-21` và `AT-17`: không một Chủ trọ hay Người thuê nào có thể đọc, sửa hoặc suy đoán dữ liệu của người khác.

---

## 1. Kiến trúc Xác thực & Phân quyền (Authentication & RBAC)

### 1.1. Cơ chế Xác thực (Authentication)
* **Mật khẩu:** Băm một chiều bằng `BCrypt` (cost factor `>= 12`).
* **Phiên đăng nhập:**
  * `Access Token (JWT)`: Thời hạn ngắn (`15 phút`), ký bằng `HMAC-SHA256` với khóa bí mật `>= 256-bit` nạp từ biến môi trường, chứa `user_id`, `role` (`LANDLORD` | `TENANT`), và cờ `is_demo` (`true` | `false`).
  * `Refresh Token`: Lưu trong `HttpOnly, Secure, SameSite=Strict` Cookie (hỗ trợ thu hồi/xoay vòng token trong DB khi đăng xuất hoặc phát hiện bất thường).
* **Hàng rào Frontend vs Backend:** Mọi kiểm tra ẩn/hiện giao diện ở React SPA chỉ nhằm mục đích UX. **100% quyết định cho phép hay từ chối thao tác nằm tại Backend Spring Security & Domain Ownership Guard.**

### 1.2. Cách ly Cứng Chế độ 1-Click Recruiter Demo (`Demo Firewall`)
* Các tài khoản và khu trọ mẫu phục vụ nhà tuyển dụng mang cờ `is_demo = true`.
* **Quy tắc Tường lửa Demo:**
  1. Principal có `is_demo = true` chỉ truy vấn được các bản ghi thuộc phạm vi Demo; Principal thật (`is_demo = false`) không nhìn thấy dữ liệu Demo.
  2. Endpoint giả lập thanh toán (`POST /api/v1/demo/payments/simulate`) kiểm tra kép: vừa yêu cầu `principal.isDemo() == true`, vừa kiểm tra hóa đơn đích thuộc khu trọ có `is_demo == true` — chặn đứng 100% nguy cơ kích hoạt nhầm trên hóa đơn thật (`AT-20`).

---

## 2. Cây Sở hữu Dữ liệu Chuẩn hóa (Entity Ownership Hierarchy — Mục 2.1)

> **Nguyên tắc kiến trúc:** Không gắn mù quáng cột `boarding_house_id` vào tất cả mọi bảng trong Database. Việc nhân bản `boarding_house_id` tràn lan vào các bảng con (`InvoiceLine`, `MeterReading`, `CreditLedger`) vừa gây dư thừa phi chuẩn hóa (nguy cơ dòng con mang `boarding_house_id` khác dòng cha), vừa **sai bản chất nghiệp vụ** ở các thực thể cấp Chủ trọ như `TenantAccount` / `CreditLedger` hoặc giao dịch ngân hàng `UNMATCHED`.

Thay vào đó, quyền sở hữu của từng thực thể được định nghĩa chính xác theo **Cây Sở hữu Nghiệp vụ**:

```mermaid
flowchart LR
    Landlord["User (ROLE_LANDLORD)"]

    BH["BoardingHouse (landlord_id)"]
    TA["TenantAccount (landlord_id, tenant_user_id)"]
    PayTx["PaymentTransaction (landlord_id)"]

    Room["Room (boarding_house_id)"]
    Meter["Meter (boarding_house_id)"]
    Tariff["UtilityTariff & MasterUtilityBill (boarding_house_id)"]

    Install["MeterInstallation (room_id, meter_id)"]
    Reading["MeterReading (meter_installation_id)"]

    Contract["Contract (room_id, tenant_account_id)"]
    Deposit["DepositTransaction & Handover (contract_id)"]
    Invoice["Invoice (contract_id, room_id)"]
    InvChild["InvoiceLine & InvoiceAdjustment (invoice_id)"]

    Credit["CreditLedger (tenant_account_id)"]
    Alloc["PaymentAllocation (payment_transaction_id, invoice_id)"]
    Dispute["Dispute (tenant_account_id, invoice_id / meter_reading_id)"]

    Landlord --> BH
    Landlord --> TA
    Landlord --> PayTx

    BH --> Room
    BH --> Meter
    BH --> Tariff

    Room --> Install
    Meter --> Install
    Install --> Reading

    Room --> Contract
    TA --> Contract
    Contract --> Deposit
    Contract --> Invoice
    Invoice --> InvChild

    TA --> Credit
    PayTx --> Alloc
    Invoice --> Alloc
    TA --> Dispute
```

### Bảng Định tuyến Kiểm tra Quyền Sở hữu Theo Thực thể

| Nhóm Thực thể | Neo Sở hữu Trực tiếp | Lý do Không gắn cứng `boarding_house_id` sai chỗ | Quy tắc Truy cập của `LANDLORD` | Quy tắc Truy cập của `TENANT` |
| :--- | :--- | :--- | :--- | :--- |
| `BoardingHouse`, `UtilityTariff`, `MasterUtilityBill`, `Room`, `Meter` | `BoardingHouse.landlord_id` | Đây là các thực thể gắn trực tiếp với từng cơ sở nhà trọ. | `bh.landlord_id == currentUserId` | Chỉ đọc thông tin phòng & biểu giá của hợp đồng mình đang thuê. |
| `TenantAccount`, `CreditLedger` | `TenantAccount.landlord_id` & `tenant_user_id` | Theo `DEC-04` / `BR-17`, số dư `CreditLedger` thuộc về Người thuê trong phạm vi Chủ trọ đó (đổi phòng hoặc chuyển sang cơ sở trọ thứ 2 của cùng Chủ trọ vẫn giữ nguyên số dư). | `ta.landlord_id == currentUserId` | `ta.tenant_user_id == currentUserId` |
| `PaymentTransaction` | `PaymentTransaction.landlord_id` | Khi Webhook ngân hàng báo tiền về tài khoản Chủ trọ nhưng khách ghi sai nội dung (`UNMATCHED`), hệ thống chưa biết tiền đó của khu trọ hay phòng nào, nhưng biết chắc thuộc tài khoản ngân hàng của `landlord_id`. | `tx.landlord_id == currentUserId` | Chỉ thấy các khoản đã phân bổ (`PaymentAllocation`) vào hóa đơn của mình. |
| `MeterInstallation`, `MeterReading` | Qua `MeterInstallation -> Room -> BoardingHouse` | Kế thừa duy nhất một nguồn sự thật từ `Room`; dùng **Composite FK** để cấm lấy `Meter` của Khu trọ A lắp vào `Room` của Khu trọ B. | `room.bh.landlord_id == currentUserId` | Chỉ truy cập lượt đọc nằm trong thời hạn `Contract` của phòng mình. |
| `Contract`, `Handover`, `DepositTransaction`, `Invoice`, `InvoiceLine`, `InvoiceAdjustment`, `Dispute` | Qua `Contract -> Room -> BoardingHouse` và `Contract -> TenantAccount` | Kế thừa chặt chẽ từ Hợp đồng; tránh lệch dữ liệu giữa Hóa đơn và Hợp đồng. | `room.bh.landlord_id == currentUserId` | `contract.ta.tenant_user_id == currentUserId` |
| `ImageMetadata` | `landlord_id` + tham chiếu thực thể nghiệp vụ sở hữu ảnh | Ảnh có thể là ảnh công tơ, ảnh hư hỏng cọc, ảnh hóa đơn tổng EVN hoặc ảnh bill người thuê gửi. | `img.landlord_id == currentUserId` | Chỉ xem được ảnh gắn với `MeterReading`, `Invoice`, `Handover` hoặc `Report` của hợp đồng mình. |

---

## 3. Ba Lớp Cưỡng chế Cô lập Multi-Tenancy (Backend & PostgreSQL)

### Lớp 1: Scoped Repository Queries (Bắt buộc ở tầng Spring Data JPA)
* Nghiêm cấm gọi `repository.findById(id)` trần trụi trong các luồng nghiệp vụ mà không kèm điều kiện chủ sở hữu.
* Mọi phương thức truy vấn đều bắt buộc nhận ngữ cảnh chủ sở hữu:
  * Với `LANDLORD`: `findByIdAndLandlordId(UUID id, UUID landlordId)` (thông qua `JOIN` chuỗi sở hữu chuẩn).
  * Với `TENANT`: `findByIdAndTenantUserId(UUID id, UUID tenantUserId)`.
* **Chính sách trả lỗi chống dò quét ID (`Anti-Enumeration`):** Sử dụng `UUIDv7` / `UUIDv4` cho toàn bộ khóa chính công khai qua URL (không dùng số nguyên tự tăng `1, 2, 3` dễ đoán) và trả mã `404 Not Found` đồng nhất khi tài nguyên thuộc về chủ trọ khác.

### Lớp 2: Composite Foreign Keys Chống Liên kết Chéo Thuê bao ở Tầng PostgreSQL
Để ngăn chặn lỗi lập trình ở tầng Service vô tình nối nhầm dữ liệu của hai khu trọ/chủ trọ khác nhau, PostgreSQL sẽ cưỡng chế bằng **Khóa ngoại Tổ hợp (Composite Foreign Keys)**:
1. `Room` và `Meter` cùng khai báo khóa duy nhất tổ hợp `(id, boarding_house_id)`. Bảng `MeterInstallation` tham chiếu đồng thời `(room_id, boarding_house_id)` và `(meter_id, boarding_house_id)` → **Cơ sở dữ liệu chặn cứng 100%** khả năng gắn đồng hồ của Khu trọ A sang phòng của Khu trọ B.
2. `BoardingHouse` và `TenantAccount` khai báo `(id, landlord_id)` → Đảm bảo `Contract` và `PaymentAllocation` không bao giờ nối chéo dữ liệu giữa `Landlord X` và `Landlord Y`.

### Lớp 3: Đánh giá PostgreSQL Row-Level Security (RLS)
* **Phân tích kiến trúc:** Trong ứng dụng Spring Boot dùng Connection Pool (`HikariCP`), việc phụ thuộc đơn thuần vào PostgreSQL RLS đòi hỏi mọi Transaction (bao gồm cả luồng bất đồng bộ như Webhook VietQR không có JWT người dùng và Scheduled Jobs) phải chạy `SET LOCAL app.current_user_id = '...'` mà không bao giờ được sót hay rò rỉ biến phiên qua kết nối tái sử dụng.
* **Quyết định cho MVP:** Sử dụng **Scoped Repository Queries + OwnershipGuard Service + Composite Foreign Keys** làm cơ chế bảo vệ chính thống, tường minh và dễ kiểm thử nhất bằng Integration Tests (`AT-17`). Các câu truy vấn đều đi qua một cổng kiểm chứng quyền thống nhất, không phụ thuộc ngầm vào trạng thái phiên kết nối.
