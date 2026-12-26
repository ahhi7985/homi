# 03 — State Machines Specification (Đặc tả Máy Trạng Thái Chuẩn hóa)

Tài liệu này định nghĩa toàn bộ các máy trạng thái (State Machines) của hệ thống Smart Boarding House.

## Nguyên tắc Thiết kế Bắt buộc (Design Invariants)
1. **`Dispute` tách biệt hoàn toàn khỏi `MeterReadingStatus`:** Bản ghi chỉ số đồng hồ (`MeterReading`) chỉ phản ánh vòng đời xác thực và hiệu lực của con số đo đếm. Việc người thuê khiếu nại được quản lý độc lập bởi thực thể `Dispute` (`DisputeStatus`) tham chiếu tới `MeterReading` hoặc `Invoice` — tránh xung đột trạng thái kép khi có nhiều lần khiếu nại hoặc khiếu nại quá hạn bị từ chối.
2. **`InvoiceStatus` độc lập với `InvoicePaymentStatus`:** Hiệu lực chứng từ của tờ hóa đơn và tiến độ thanh toán tiền của tờ hóa đơn đó là hai chiều trạng thái tách rời; không tồn tại trạng thái hóa đơn `OVERPAID` (tiền trả vượt mức được chuyển ngay vào `CreditLedger` của người thuê).
3. **Không lưu cứng trạng thái phụ thuộc thời gian (`Derived States`):** `OVERDUE` (hóa đơn quá hạn), `EXPIRING_SOON` (hợp đồng sắp hết hạn) và `OVERSTAY_PENDING_HANDOVER` (quá ngày kết thúc hợp đồng nhưng chưa bàn giao mặt bằng) là các thuộc tính suy dẫn động từ ngày hiện tại, không lưu thành giá trị Enum trong cột trạng thái DB.
4. **Hỗ trợ đa phân đoạn đồng hồ trong một kỳ (`MeterInstallation`):** Thay thế đồng hồ giữa tháng đóng `MeterInstallation` cũ và mở `MeterInstallation` mới, cho phép cộng gộp hợp lệ nhiều phân đoạn tiêu thụ trong cùng một kỳ thanh toán.

---

## 1. Tài sản Đồng hồ Vật lý (`MeterStatus`)

```mermaid
stateDiagram-v2
    [*] --> IN_STOCK : Dang ky thiet bi dong ho moi vao danh muc tai san

    IN_STOCK --> INSTALLED : Gan vao phong qua ban ghi MeterInstallation ACTIVE
    INSTALLED --> FAULTY : Ghi nhan su co ket so hoac mo mat kinh khi dang lap tren phong
    FAULTY --> INSTALLED : Khac phuc sua chua tai cho khong thay doi luot lap dat
    INSTALLED --> IN_STOCK : Thao khoi phong khi dong ho van hoat dong tot
    INSTALLED --> RETIRED : Thao bo dong ho cu hong va dong MeterInstallation
    FAULTY --> RETIRED : Thao bo dong ho hong de thay the bang dong ho moi

    RETIRED --> [*]
```

| Từ trạng thái | Sang trạng thái | Sự kiện kích hoạt | Điều kiện tiên quyết (Guard) | Tác nhân | Hệ quả (Side Effects) |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `[*]` | `IN_STOCK` | Tạo đồng hồ mới | Mã `serial_number` chưa trùng trong khu trọ | `LANDLORD` | Ghi nhận thông số loại điện/nước, số chữ số tối đa |
| `IN_STOCK` | `INSTALLED` | Lắp vào phòng | Phòng chưa có đồng hồ cùng loại đang `ACTIVE` | `LANDLORD` | Tạo `MeterInstallation = ACTIVE` kèm ảnh chỉ số đầu |
| `INSTALLED` | `FAULTY` | Báo hỏng đồng hồ | Đồng hồ đang gắn với `MeterInstallation = ACTIVE` | `LANDLORD` | Gắn cờ cảnh báo cần kiểm tra/thay thế, ghi `AuditLog` |
| `INSTALLED` / `FAULTY` | `RETIRED` | Thay/tháo bỏ vĩnh viễn | Đã chốt chỉ số cuối `INSTALLATION_FINAL` (`APPROVED`) | `LANDLORD` | Đóng `MeterInstallation -> CLOSED`, ghi `AuditLog` |

---

## 2. Lượt Lắp đặt Đồng hồ tại Phòng (`MeterInstallationStatus`)

```mermaid
stateDiagram-v2
    [*] --> ACTIVE : Lap Meter vao Room kem anh va chi so INSTALLATION_INITIAL APPROVED

    ACTIVE --> CLOSED : Thao Meter kem anh va chi so INSTALLATION_FINAL APPROVED va ly do

    CLOSED --> [*]
```

* **Ràng buộc bất biến:** Tại mọi thời điểm, một cặp `(room_id, meter_type)` chỉ có tối đa **01** bản ghi `MeterInstallation` ở trạng thái `ACTIVE`, và một `meter_id` chỉ có tối đa **01** bản ghi `MeterInstallation` ở trạng thái `ACTIVE`.

---

## 3. Bản ghi Chỉ số Điện/Nước (`MeterReadingStatus`)

*Lưu ý:* Không có trạng thái `DISPUTED` trong `MeterReadingStatus`. Khi có khiếu nại mở trên bản ghi `APPROVED`, trạng thái đọc số vẫn là `APPROVED` trong khi thực thể `Dispute` mang trạng thái `OPEN` / `UNDER_REVIEW` (hệ thống kiểm tra bảng `Dispute` để chặn phát hành hóa đơn). Nếu khiếu nại được chấp nhận, bản ghi mới được tạo (`APPROVED`) và bản ghi cũ chuyển thẳng `APPROVED -> SUPERSEDED`.

```mermaid
stateDiagram-v2
    [*] --> SUBMITTED : Upload anh cong to gan voi MeterInstallation ACTIVE

    SUBMITTED --> AI_VERIFIED : Confidence >= 0.95 va khong sua tay va dat toan bo rule lich su
    SUBMITTED --> PENDING_REVIEW : Anh mo < 0.95 hoac sua tay hoac tieu thu bat thuong hoac bang 0

    AI_VERIFIED --> APPROVED : Tu dong chot khi Landlord chup theo chinh sach hoac Landlord bam duyet
    AI_VERIFIED --> REJECTED : Landlord tu choi do anh chup nham dong ho hoac sai phong

    PENDING_REVIEW --> APPROVED : Landlord doi chieu anh goc xac nhan hoac sua so kem ly do AuditLog
    PENDING_REVIEW --> REJECTED : Anh khong the xac minh yeu cau chup lai ban ghi moi

    APPROVED --> SUPERSEDED : Tao ban ghi hieu chinh APPROVED moi thay the do sua sai hoac Dispute ACCEPTED

    REJECTED --> [*]
    SUPERSEDED --> [*]
```

---

## 4. Khiếu nại & Yêu cầu Hiệu chỉnh (`DisputeStatus`)

Quản lý độc lập mọi khiếu nại của `TENANT` đối với một `MeterReading` đã `APPROVED` hoặc một `Invoice` / `InvoiceLine` đã `ISSUED`, bao gồm cả luồng tiêu chuẩn (`<= 7 ngày` từ `published_at`) và luồng ngoại lệ (`> 7 ngày`).

```mermaid
stateDiagram-v2
    [*] --> OPEN : Tenant gui khieu nai trong vong 7 ngay tu thoi diem hoa don published_at
    [*] --> LATE_REQUESTED : Tenant gui yeu cau hieu chinh ngoai le sau 7 ngay kem ly do va bang chung

    LATE_REQUESTED --> UNDER_REVIEW : Landlord chap nhan mo xem xet yeu cau ngoai le
    LATE_REQUESTED --> REJECTED : Landlord tu choi yeu cau qua han khong co co so kem AuditLog

    OPEN --> UNDER_REVIEW : Landlord mo kiem tra anh goc cong to va chi tiet tinh tien
    UNDER_REVIEW --> ACCEPTED : Landlord xac nhan co sai sot thuc te can hieu chinh
    UNDER_REVIEW --> REJECTED : Landlord xac nhan so lieu goc chinh xac va phan hoi giai trinh kem AuditLog

    ACCEPTED --> RESOLVED : Hoan tat tao MeterReading thay the va hoac InvoiceAdjustment hay thay hoa don

    REJECTED --> [*]
    RESOLVED --> [*]
```

---

## 5. Chứng từ Hóa đơn (`InvoiceStatus`) & Phiếu Điều chỉnh (`InvoiceAdjustmentStatus`)

### 5.1. Vòng đời Hóa đơn gốc (`InvoiceStatus`)
```mermaid
stateDiagram-v2
    [*] --> DRAFT : Khoi tao ban nhap tu Rent va Service Fee va MeterReading APPROVED

    DRAFT --> ISSUED : Landlord phat hanh chot Financial Snapshot gan published_at va ap dung Credit
    DRAFT --> VOIDED : Landlord huy ban nhap truoc khi phat hanh

    ISSUED --> VOIDED : Huy hoa don UNPAID do lap nham khong phat sinh giao dich thu tien
    ISSUED --> SUPERSEDED : Thay the hoa don UNPAID bang hoa don moi truoc khi co giao dich thu tien

    VOIDED --> [*]
    SUPERSEDED --> [*]
```

### 5.2. Vòng đời Phiếu Điều chỉnh Hóa đơn đã thu tiền (`InvoiceAdjustmentStatus`)
*Áp dụng khi hóa đơn gốc đã ở trạng thái `PARTIALLY_PAID` hoặc `PAID` — hóa đơn gốc giữ nguyên `ISSUED` để khớp sao kê ngân hàng, phần chênh lệch tăng/giảm được xử lý qua `InvoiceAdjustment`:*
```mermaid
stateDiagram-v2
    [*] --> DRAFT : Khoi tao phieu dieu chinh CREDIT_NOTE hoac DEBIT_NOTE gan voi Invoice ISSUED

    DRAFT --> APPROVED : Landlord xac nhan dieu chinh va hach toan vao CreditLedger hoac khoan thu bu
    DRAFT --> CANCELLED : Huy ban nhap phieu dieu chinh

    APPROVED --> [*]
    CANCELLED --> [*]
```

---

## 6. Báo cáo Thanh toán, Giao dịch Tiền thực & Công nợ Hóa đơn (`Payment Lifecycles`)

* **Trạng thái suy dẫn (`Derived Indicator`):** `isOverdue = (invoiceStatus == ISSUED) AND (paymentStatus IN ('UNPAID', 'PARTIALLY_PAID')) AND (currentDate > dueDate)`. Không lưu `OVERDUE` làm giá trị của `InvoicePaymentStatus`.

```mermaid
stateDiagram-v2
    state "1. Thong bao Chuyen khoan cua Nguoi thue (TenantPaymentReportStatus)" as ReportLifecycle {
        [*] --> SUBMITTED : Tenant gui anh chup man hinh chuyen khoan
        SUBMITTED --> MATCHED : Doi soat khop voi PaymentTransaction thuc te
        SUBMITTED --> REJECTED : Chung tu khong hop le hoac khong nhan duoc tien
    }

    state "2. Giao dich Tien thuc te (PaymentTransactionStatus)" as TransactionLifecycle {
        [*] --> UNMATCHED : Webhook tien ve tai khoan nhung sai ma tham chieu hoa don
        [*] --> VERIFIED : Webhook VietQR hop le hoac Landlord ghi nhan thu tien mat hay sao ke

        UNMATCHED --> VERIFIED : Landlord dinh danh nguoi nop de phan bo
        VERIFIED --> PARTIALLY_ALLOCATED : Phan bo mot phan qua PaymentAllocation
        VERIFIED --> FULLY_ALLOCATED : Phan bo het 100 phan tram vao Invoice va hoac CreditLedger
        PARTIALLY_ALLOCATED --> FULLY_ALLOCATED : Phan bo not so du con lai
        FULLY_ALLOCATED --> REVERSED : Giao dich bi dao nguoc hoac hoan tra co AuditLog
        UNMATCHED --> REVERSED : Hoan tra khoan chuyen nham cho nguoi gui
    }

    state "3. Trang thai Thu tien cua Hoa don ISSUED (InvoicePaymentStatus)" as InvoicePaymentLifecycle {
        [*] --> UNPAID : Hoa don vua ISSUED va khong co Credit ap dung

        UNPAID --> PARTIALLY_PAID : Tong PaymentAllocation va Credit lon hon 0 nhung nho hon Total
        UNPAID --> PAID : Tong PaymentAllocation va Credit bang dung Total phan thua neu co vao CreditLedger

        PARTIALLY_PAID --> PAID : Phan bo them du 100 phan tram Total phan thua neu co vao CreditLedger
        PAID --> PARTIALLY_PAID : Dao giao dich REVERSED lam tong da thu nho hon Total
        PAID --> UNPAID : Dao toan bo giao dich REVERSED dua da thu ve 0
        PARTIALLY_PAID --> UNPAID : Dao giao dich REVERSED dua da thu ve 0
    }
```

---

## 7. Hợp đồng Thuê (`ContractStatus`)

* **Các cờ suy dẫn động (`Derived Indicators` trên trạng thái `ACTIVE`):**
  * `isExpiringSoon = (status == ACTIVE) AND (currentDate >= endDate - warningDays) AND (currentDate <= endDate)`
  * `isOverstayPendingHandover = (status == ACTIVE) AND (currentDate > endDate)` (Hợp đồng đã quá ngày hết hạn trên giấy nhưng chưa hoàn tất biên bản bàn giao trả phòng `Move-out Handover`).

```mermaid
stateDiagram-v2
    [*] --> DRAFT : Soan hop dong ghi nhan gia thue tien coc va nguoi o cung

    DRAFT --> ACTIVE : Thu du coc ban dau chot MOVE_IN_HANDOVER APPROVED va Room dang AVAILABLE
    DRAFT --> CANCELLED : Huy ban nhap hop dong truoc khi nhan phong

    ACTIVE --> ENDED : Den han hoac gia han sang hop dong moi va hoan tat Move out Handover
    ACTIVE --> TERMINATED : Cham dut truoc han va hoan tat Move out Handover quyet toan coc

    CANCELLED --> [*]
    ENDED --> [*]
    TERMINATED --> [*]
```

---

## 8. Trạng thái Vận hành Phòng (`RoomStatus`)

Đồng bộ nguyên tử trong cùng Database Transaction với `ContractStatus` và thủ tục `Handover`:

```mermaid
stateDiagram-v2
    [*] --> AVAILABLE : Khoi tao phong moi co du MeterInstallation ACTIVE

    AVAILABLE --> OCCUPIED : Kich hoat Contract sang ACTIVE trong cung Transaction
    AVAILABLE --> MAINTENANCE : Landlord khoa phong trong de bao tri sua chua

    OCCUPIED --> AVAILABLE : Hoan tat Move out Handover dong Contract va phong sach san sang ngay
    OCCUPIED --> MAINTENANCE : Hoan tat Move out Handover dong Contract va chuyen phong sang don dep sua chua

    MAINTENANCE --> AVAILABLE : Hoan tat sua chua va xac nhan du dong ho ACTIVE san sang cho thue
```
