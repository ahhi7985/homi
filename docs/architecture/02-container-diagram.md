# 02 — Container Architecture & Health Probe Strategy (C4 Level 2)

Tài liệu này định nghĩa **Sơ đồ Container C4 Level 2 (Deliverable 3)** — bao gồm các Background Workers chạy nội bộ dựa trên PostgreSQL mà không cần thêm Kafka/Redis — cùng **Chiến lược Kiểm tra Sức khỏe 3 Tầng (`P2-01` — Deliverable 15)**.

---

## 1. Sơ đồ Container — C4 Level 2 (Deliverable 3)

```mermaid
flowchart TB
    subgraph BrowserTier["Client Tier (Mobile & Desktop Browser)"]
        SPA["React + TypeScript SPA (UI & Advisory HTML5 Canvas Blur/Glare Helper)"]
    end

    subgraph AppNetwork["Private Application & Data Network (Docker Compose / Cloud VPC)"]
        subgraph SpringProcess["Spring Boot 4.1.3 Modular Monolith Process (Java 21 Virtual Threads)"]
            RestAPI["REST API & Provider Webhook Endpoints (Spring MVC + Spring Security 7)"]
            BgWorkers["Internal Background Workers (1. Vision AI Outbox Worker | 2. Bank Transaction Polling Worker | 3. Emergency & Reminder Notification Outbox Worker | 4. 24h Orphan Storage & Nightly Ledger Verifier)"]
        end

        PG[("PostgreSQL 16 (Domain Tables, Maintenance Logs, Ledgers, Snapshots, AI & Notification Outboxes, Raw Payment Events)")]
        S3Store[("MinIO (Dev) / S3 (Prod) Private Bucket (Immutable Original Meter, Maintenance & Financial Evidence)")]
    end

    subgraph ExternalProviders["External Third-Party Providers"]
        VisionService["Vision AI API (EXIF-Stripped Image -> Digits & Confidence)"]
        BankAggregator["SePay API v2 & Casso Flow Open API V3 (Webhooks & /flow/v3/transactions Polling)"]
    end

    SPA -->|"HTTPS JSON & Multipart Upload (Bearer JWT / HttpOnly Refresh)"| RestAPI
    SPA -->|"HTTPS GET Presigned URL (TTL 300s, Ownership Verified)"| S3Store

    RestAPI -->|"JDBC / HikariCP (Short ACID Transactions & Row Locks)"| PG
    RestAPI -->|"AWS S3 SDK v2 (PutObject & Presigner)"| S3Store

    BgWorkers -->|"Poll Outbox FOR UPDATE SKIP LOCKED & Persist Results"| PG
    BgWorkers -->|"Scan >24h UPLOADING Orphans (Read-Verify against DB)"| S3Store
    BgWorkers -->|"Invoke OCR Outside DB Transaction"| VisionService
    BgWorkers -->|"Cursor/Window Polling (Rate-Limited)"| BankAggregator
    BankAggregator -->|"Push Webhook Notification"| RestAPI
```

### Tại sao dùng PostgreSQL-Backed Internal Workers thay vì Kafka / Redis?
* Với quy mô khu trọ 5–30 phòng (tổng lượng ảnh công tơ khoảng `10–60 ảnh/khu trọ/tháng` và vài chục giao dịch thanh toán/tháng), việc dựng thêm cụm Kafka hay RabbitMQ là **over-engineering nghiêm trọng** gây tốn RAM và tăng điểm gãy vận hành.
* Cơ chế `SELECT ... FOR UPDATE SKIP LOCKED` ngay trên bảng Outbox của **PostgreSQL 16** kết hợp **Java 21 Virtual Threads** đảm bảo độ bền vững ACID 100% cùng Transaction nghiệp vụ, tự động retry có giới hạn, chịu được sập tiến trình mà không tốn thêm bất kỳ hạ tầng phụ nào.

---

## 2. Phân tách Trách nhiệm Health Checks 3 Tầng (`P2-01` — Deliverable 15)

Để ngăn chặn thảm họa **"Restart dây chuyền" (Cascading Container Restarts)** khi một dịch vụ bên ngoài như Vision AI hoặc SePay/Casso bảo trì tạm thời, hệ thống tách bạch hoàn toàn 3 nhóm kiểm tra sức khỏe:

| Nhóm Kiểm tra | Endpoint | Các Thành phần Được Kiểm tra | Thành phần TUYỆT ĐỐI KHÔNG đưa vào | Hệ quả khi Báo Lỗi (`DOWN` / `DEGRADED`) |
| :--- | :--- | :--- | :--- | :--- |
| **1. Liveness Probe** | `/actuator/health/liveness` | Trạng thái sống của tiến trình JVM & Web Server thread loop nội bộ. | PostgreSQL, MinIO/S3, Vision AI, SePay/Casso, Background Workers. | Chỉ khi chính JVM bị treo cứng thì Container Orchestrator mới khởi động lại container. |
| **2. Readiness Probe** | `/actuator/health/readiness` | Duy nhất phụ thuộc cốt lõi bắt buộc: **Kết nối PostgreSQL (`SELECT 1` qua HikariCP với timeout 2s)**. | Vision AI, SePay/Casso, trạng thái trễ của Outbox Worker. | Tạm ngưng định tuyến HTTP traffic vào instance nếu mất kết nối Database chính; không bao giờ ngắt toàn bộ hệ thống chỉ vì AI hay cổng Webhook chập chờn. |
| **3. Feature Health & Admin Diagnostics** | `/api/v1/system/feature-health` *(Chỉ mở cho vai trò quản trị / monitoring nội bộ)* | • **`objectStorage`**: Kết nối `HeadBucket` tới MinIO/S3.<br>• **`visionAi`**: Trạng thái Circuit Breaker & tỉ lệ lỗi gần nhất của `VisionAiPort`.<br>• **`paymentProvider`**: Thời điểm nhận Webhook / chạy Polling thành công gần nhất & trạng thái `429` Rate Limit.<br>• **`backgroundWorkers`**: Độ trễ hàng đợi `ai_processing_outbox` (`pending_oldest_age_sec`) & kết quả đối soát sổ cái đêm qua. | Không gắn vào cờ sống/chết của container Docker/Cloud. | Hiển thị banner thông báo trạng thái tính năng rõ ràng cho Chủ trọ (ví dụ: *"Nhận diện AI đang tạm bận, ảnh tải lên sẽ chuyển sang chế độ duyệt thủ công"*). |
