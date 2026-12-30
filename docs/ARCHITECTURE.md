# Kiến trúc hệ thống

Tài liệu này tóm tắt cách các thành phần nối với nhau. Chi tiết từng giao tiếp nằm ở các đặc tả chuẩn: [`PROTOCOL.md`](PROTOCOL.md) (TCP), [`API.md`](API.md) (REST + WebSocket), [`DB_SCHEMA.md`](DB_SCHEMA.md) (cơ sở dữ liệu).

## 1. Các thành phần

```mermaid
flowchart LR
    subgraph Sensors["Máy sensor (Simulator)"]
        S1["Sensor S-001"]
        S2["Sensor S-002"]
        SN["Sensor S-..."]
    end

    subgraph Server["Server (Java 17, một tiến trình)"]
        TCP["TCP Server :9000<br/>thread pool, mỗi sensor một kết nối"]
        SESS["SessionRegistry<br/>AUTH, heartbeat, timeout 30s"]
        ALERT["AlertEngine<br/>ngưỡng, hysteresis, bất thường"]
        API["REST + WebSocket :8080<br/>JWT, ADMIN / VIEWER"]
        HUB["WebSocketHub<br/>đẩy sự kiện realtime"]
        TCP --> SESS
        SESS --> ALERT
        ALERT --> HUB
        SESS --> HUB
        API --> HUB
    end

    DB[("PostgreSQL 16<br/>Flyway migration")]
    CLIENT["Desktop Client (JavaFX)<br/>Dashboard, biểu đồ, cảnh báo, ngưỡng"]

    S1 -- "JSON theo dòng / TCP" --> TCP
    S2 -- "JSON theo dòng / TCP" --> TCP
    SN -- "JSON theo dòng / TCP" --> TCP
    SESS -- "JDBC" --> DB
    ALERT -- "JDBC" --> DB
    API -- "JDBC" --> DB
    CLIENT -- "REST (HTTP/1.1)" --> API
    HUB -- "WebSocket /ws" --> CLIENT
```

| Thành phần | Thư mục | Việc chính |
|---|---|---|
| Sensor Simulator | `simulator/` | Giả lập n cảm biến, mỗi cảm biến một kết nối TCP riêng; có lệnh gây lỗi để demo cảnh báo |
| Server | `server/` | Nhận số đo qua TCP, lưu PostgreSQL, sinh cảnh báo, phục vụ REST và WebSocket |
| Cơ sở dữ liệu | `server/src/main/resources/db/migration/` | Schema và dữ liệu mẫu do Flyway quản lý |
| Desktop Client | `client/` | JavaFX: đăng nhập, tổng quan, chi tiết sensor, lịch sử, cảnh báo, cấu hình ngưỡng |
| Triển khai | `deploy/`, `server/Dockerfile` | Docker Compose: PostgreSQL, và profile `full` thêm server |

Điểm thiết kế chính:

- **Giao thức TCP tự định nghĩa:** mỗi message là một dòng JSON kết thúc bằng `\n`, có trường `v` (phiên bản), `type`, `ts`. Sensor phải `AUTH` trong 5 giây, sau đó gửi `SENSOR_DATA` theo chu kỳ và `HEARTBEAT` khi không có số đo.
- **Một kết nối giữ lâu cho mỗi sensor:** server dùng thread pool, mỗi worker phục vụ một kết nối trong suốt phiên. Cùng `sensorId` `AUTH` lần nữa thì phiên mới thay phiên cũ.
- **Cảnh báo tính trên server:** ngưỡng riêng từng sensor, đếm số lần vượt liên tiếp (`breachCount`), tự resolve theo hysteresis. Bộ đếm giữ trong bộ nhớ.
- **Realtime bằng WebSocket:** server đẩy `reading.new`, `sensor.status`, `alert.raised`, `alert.updated`. Client mất kết nối thì tự kết nối lại và gọi REST để đồng bộ trạng thái.
- **Phân quyền:** `ADMIN` được sửa ngưỡng và xác nhận cảnh báo; `VIEWER` chỉ xem.

## 2. Sensor gửi số đo (TCP)

```mermaid
sequenceDiagram
    participant S as Sensor (Simulator)
    participant T as TCP Server
    participant R as SessionRegistry
    participant D as PostgreSQL
    participant A as AlertEngine
    participant W as WebSocketHub

    S->>T: connect TCP :9000
    S->>T: AUTH {sensorId, token}
    T->>D: kiểm tra sensorId, token, enabled
    D-->>T: hợp lệ
    T->>R: đăng ký phiên (thay phiên cũ nếu trùng)
    R->>D: sensors.status = ONLINE
    R->>W: sensor.status ONLINE
    T-->>S: AUTH_ACK {heartbeatIntervalMs, sessionTimeoutMs}

    loop mỗi chu kỳ đo (mặc định 2 giây)
        S->>T: SENSOR_DATA {temperature, humidity, doorOpen, ts}
        T->>T: validate (JSON, phiên bản, kiểu, miền giá trị, ts)
        T->>D: INSERT readings, cập nhật last_seen_at
        T->>A: đánh giá ngưỡng cho số đo mới
        A->>D: INSERT hoặc UPDATE alerts (nếu cần)
        A->>W: alert.raised / alert.updated
        T->>W: reading.new
        T-->>S: ACK
    end

    opt không có SENSOR_DATA trong một chu kỳ
        S->>T: HEARTBEAT
        T-->>S: ACK
    end
```

Số đo sai miền giá trị hoặc sai kiểu bị từ chối bằng `ERROR` và sinh cảnh báo `DATA_ANOMALY`. Server ghi cảnh báo và đẩy sự kiện **trước** khi trả `ERROR`, nên client nhận được `ERROR` thì cảnh báo đã nằm trong DB.

## 3. Sensor mất tín hiệu (timeout phiên)

```mermaid
sequenceDiagram
    participant S as Sensor
    participant T as TCP Server
    participant R as SessionRegistry
    participant D as PostgreSQL
    participant A as AlertEngine
    participant W as WebSocketHub
    participant C as Client JavaFX

    Note over S,T: Sensor ngừng gửi mọi message
    T->>R: quá 30 giây không có message hợp lệ
    R->>T: đóng socket
    R->>D: sensors.status = OFFLINE
    R->>A: onSensorOffline (timeout)
    A->>D: INSERT alerts SENSOR_OFFLINE (CRITICAL)
    R->>W: sensor.status OFFLINE
    A->>W: alert.raised
    W-->>C: sensor.status, alert.raised
    C->>C: thẻ sensor chuyển OFFLINE, hiện cảnh báo

    Note over S,T: Sensor kết nối lại (backoff 1s, 2s, 4s ... tối đa 30s)
    S->>T: AUTH
    T->>R: đăng ký phiên mới
    R->>D: sensors.status = ONLINE
    R->>A: onSensorOnline
    A->>D: UPDATE alerts SENSOR_OFFLINE thành RESOLVED
    A->>W: alert.updated
    W-->>C: sensor.status ONLINE, alert.updated
```

Chỉ trường hợp hết phiên (30 giây im lặng) mới sinh cảnh báo `SENSOR_OFFLINE`. Sensor tự ngắt kết nối thì chỉ chuyển trạng thái OFFLINE, không có cảnh báo (đúng đặc tả hiện tại).

## 4. Client đăng nhập và xem dữ liệu (REST + WebSocket)

```mermaid
sequenceDiagram
    participant U as Người dùng
    participant C as Client JavaFX
    participant API as REST API :8080
    participant D as PostgreSQL
    participant W as WebSocketHub

    U->>C: nhập địa chỉ server, tài khoản, mật khẩu
    C->>API: POST /api/v1/auth/login
    API->>D: kiểm tra BCrypt hash
    API-->>C: JWT (hết hạn sau 8 giờ) và role
    C->>API: GET /sensors, GET /alerts, GET /dashboard/summary
    API->>D: truy vấn
    API-->>C: dữ liệu ban đầu
    C->>W: mở WebSocket /ws?token=JWT
    loop khi có dữ liệu mới
        W-->>C: reading.new, sensor.status, alert.raised, alert.updated
        C->>C: cập nhật thẻ, biểu đồ, bảng cảnh báo
    end

    U->>C: sửa ngưỡng (ADMIN)
    C->>API: PUT /sensors/{id}/threshold
    API->>D: cập nhật thresholds
    API->>API: làm mới cache ngưỡng của AlertEngine, reset bộ đếm
    API-->>C: ngưỡng mới

    U->>C: xác nhận cảnh báo (ADMIN)
    C->>API: POST /alerts/{id}/ack
    API->>D: cập nhật alerts
    API->>W: alert.updated
    W-->>C: alert.updated

    Note over C,W: Mất WebSocket: client kết nối lại (backoff 1s đến 30s),<br/>rồi gọi lại GET /sensors và GET /alerts để đồng bộ
```

## 5. Dữ liệu

Sơ đồ ERD và mô tả bảng nằm trong [`DB_SCHEMA.md`](DB_SCHEMA.md). Bốn bảng nghiệp vụ: `sensors`, `thresholds`, `readings`, `alerts`, cùng bảng `users`. Mỗi sensor chỉ có tối đa một cảnh báo đang mở (chưa RESOLVED) cho mỗi loại `HIGH_TEMP`, `LOW_TEMP`, `SENSOR_OFFLINE`, được bảo đảm bằng unique index một phần `uq_alerts_open_state`; server bỏ qua lỗi `23505` khi hai luồng cùng sinh cảnh báo. `DATA_ANOMALY` là sự kiện rời rạc nên không nằm trong ràng buộc này (chỉ bị giới hạn 1 cảnh báo mỗi sensor mỗi 60 giây).

## 5b. Server dự phòng (active-passive)

Nhiều server dùng chung một PostgreSQL và cùng `JWT_SECRET`, nên token đăng nhập có giá trị ở mọi server. Simulator (`--host a,b`) và client (ô địa chỉ `a:8080,b:8081`) nhận danh sách server theo thứ tự ưu tiên: kết nối server đầu tiên, chỉ khi không nối được mới chuyển sang server kế tiếp (vòng tròn) và ở lại đó cho tới khi nó cũng lỗi. Nhờ vậy sensor và client luôn ở cùng một server nên client không bỏ lỡ sự kiện realtime. Server chính chạy lại không tự kéo sensor và client quay về.

Giới hạn: cơ sở dữ liệu là điểm lỗi duy nhất; trạng thái trong bộ nhớ (bộ đếm vi phạm ngưỡng, phiên sensor) không được chia sẻ giữa các server; hai server không nên cùng phục vụ sensor ở chế độ active-active vì sự kiện realtime chỉ gửi tới client đang nối vào đúng server đó. Chạy server dự phòng: profile `ha` trong `deploy/docker-compose.yml` (cùng máy) hoặc `deploy/docker-compose.standby.yml` (máy khác, trỏ `PRIMARY_DB_HOST` tới PostgreSQL của máy chính).

## 5c. Sensor dự phòng

Mỗi sensor chính có thể có một sensor dự phòng (ví dụ `S-001` và `S-001B`, cột `sensors.backup_of`, migration V4). Hai sensor đo cùng một vị trí và đều gửi số đo như sensor bình thường; seed bằng `deploy/seed-backup-sensors.sql`.

- Khi sensor chính còn ONLINE: số đo của sensor dự phòng chỉ được lưu dưới id của chính nó, không sinh cảnh báo.
- Khi sensor chính OFFLINE (ngắt kết nối hoặc hết phiên): mỗi số đo của sensor dự phòng được lưu thêm dưới id sensor chính, đẩy `reading.new` cho sensor chính và đánh giá cảnh báo nhiệt độ, độ ẩm, cửa theo ngưỡng của sensor chính. Biểu đồ và cảnh báo của sensor chính không bị đứt đoạn.
- Cảnh báo `SENSOR_OFFLINE` của sensor chính vẫn được sinh (phần cứng chính hỏng cần được xử lý), không bị che bởi sensor dự phòng.
- Sensor chính ONLINE trở lại thì sensor dự phòng quay về trạng thái chờ.

Giới hạn: khoảng trống tối đa bằng thời gian chờ phiên (30 giây) nếu sensor chính chỉ im lặng mà không ngắt kết nối; sensor dự phòng cũng hiện như một sensor riêng trên màn Tổng quan; ở bản mô phỏng, hai sensor dùng chung bộ sinh số đo nên số đo gần như trùng nhau.

## 6. Cổng mạng

| Cổng | Giao thức | Dùng cho |
|---|---|---|
| 9000 | TCP | Sensor kết nối tới server |
| 8080 | HTTP + WebSocket | Client JavaFX gọi REST và nhận realtime |
| 5432 | PostgreSQL | Server truy cập DB (mặc định chỉ cần trong máy chạy Docker) |

Khi demo trên nhiều máy: máy server cần mở tường lửa cổng 9000 và 8080; các máy khác dùng địa chỉ IP của máy server.
