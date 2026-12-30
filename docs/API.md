# API contract: REST + WebSocket

> **Version 1.0 – ĐÃ CHỐT (18/12/2026).** Mọi thay đổi phải qua PR sửa file này, Lead duyệt và báo cả nhóm.
> Người dùng chính: FE (web dashboard), Lead (cài đặt). FE làm trên mock dựa theo các JSON mẫu dưới đây, **không chờ server**.

## 1. Quy ước chung

| Mục | Giá trị |
|---|---|
| Base URL (local) | `http://localhost:8080/api/v1` |
| WebSocket | `ws://localhost:8080/ws?token=<jwt>` |
| Định dạng | JSON, UTF-8, trường `camelCase` |
| Thời gian | ISO-8601 UTC có `Z`, ví dụ `2026-12-21T08:30:00Z` |
| Xác thực | `Authorization: Bearer <jwt>` (JWT, hết hạn sau 8 giờ) |
| Phân quyền | `ADMIN`: toàn quyền. `VIEWER`: chỉ các endpoint `GET` |
| CORS | Cho phép origin `http://localhost:*` khi chạy dev |

Cột **Ưu tiên**: `MVP` = bắt buộc, `Mở rộng` = chỉ làm khi MVP xong.

### Định dạng lỗi

```json
{"error":{"code":"VALIDATION_ERROR","message":"minTemp phải nhỏ hơn maxTemp"}}
```

| HTTP | code | Khi nào |
|---|---|---|
| 400 | `VALIDATION_ERROR` | Tham số/body sai |
| 401 | `UNAUTHORIZED` | Thiếu hoặc sai token, token hết hạn, sai mật khẩu |
| 403 | `FORBIDDEN` | `VIEWER` gọi endpoint chỉ dành cho `ADMIN` |
| 404 | `NOT_FOUND` | Không tìm thấy tài nguyên |
| 409 | `CONFLICT` | Trạng thái không cho phép (ví dụ ack cảnh báo đã `RESOLVED`) |
| 500 | `INTERNAL_ERROR` | Lỗi server |

### Phân trang

`?page=1&size=50` (`page` bắt đầu từ 1, `size` tối đa 200):

```json
{"items":[],"page":1,"size":50,"total":123}
```

## 2. Danh sách endpoint

| Method | Đường dẫn | Quyền | Ưu tiên | Mô tả |
|---|---|---|---|---|
| POST | `/auth/login` | công khai | MVP | Đăng nhập |
| GET | `/auth/me` | đăng nhập | MVP | Thông tin người dùng hiện tại |
| GET | `/sensors` | đăng nhập | MVP | Danh sách sensor kèm trạng thái, số đo mới nhất, ngưỡng |
| GET | `/sensors/{id}` | đăng nhập | MVP | Chi tiết một sensor |
| GET | `/sensors/{id}/readings` | đăng nhập | MVP | Lịch sử số đo (raw hoặc gom nhóm) |
| GET | `/sensors/{id}/threshold` | đăng nhập | MVP | Ngưỡng của sensor |
| PUT | `/sensors/{id}/threshold` | ADMIN | MVP | Cập nhật ngưỡng |
| GET | `/alerts` | đăng nhập | MVP | Danh sách cảnh báo (lọc, phân trang) |
| GET | `/alerts/{id}` | đăng nhập | MVP | Chi tiết một cảnh báo |
| POST | `/alerts/{id}/ack` | ADMIN | MVP | Xác nhận đã xử lý |
| GET | `/dashboard/summary` | đăng nhập | MVP | Số liệu tổng quan |
| GET | `/health` | công khai | MVP | Kiểm tra sức khỏe hệ thống |
| POST | `/sensors` | ADMIN | Mở rộng | Thêm sensor |
| PUT | `/sensors/{id}` | ADMIN | Mở rộng | Sửa tên/vị trí/bật-tắt sensor |

## 3. Chi tiết endpoint

### POST /auth/login

Request:
```json
{"username":"admin","password":"admin123"}
```
Response 200:
```json
{"token":"eyJhbGciOi...","expiresAt":"2026-12-21T16:30:00Z","user":{"id":1,"username":"admin","role":"ADMIN"}}
```
Sai thông tin: 401 `UNAUTHORIZED`.

### GET /auth/me

```json
{"id":1,"username":"admin","role":"ADMIN"}
```

### GET /sensors

```json
{
  "items": [
    {
      "id": "S-001",
      "name": "Kho đông A - Cảm biến 1",
      "location": "Kho đông A, góc trái",
      "status": "ONLINE",
      "enabled": true,
      "lastSeenAt": "2026-12-21T08:30:02Z",
      "latestReading": {"temperature": -18.4, "humidity": 62.5, "doorOpen": false, "measuredAt": "2026-12-21T08:30:00Z"},
      "threshold": {"minTemp": -25.0, "maxTemp": -15.0, "breachCount": 2, "hysteresis": 0.5},
      "activeAlertCount": 0
    },
    {
      "id": "S-004",
      "name": "Kho mát - Cảm biến 1",
      "location": "Kho mát, giữa kho",
      "status": "OFFLINE",
      "enabled": true,
      "lastSeenAt": "2026-12-21T08:12:40Z",
      "latestReading": {"temperature": 4.1, "humidity": 70.2, "doorOpen": false, "measuredAt": "2026-12-21T08:12:38Z"},
      "threshold": {"minTemp": 0.0, "maxTemp": 8.0, "breachCount": 2, "hysteresis": 0.5},
      "activeAlertCount": 1
    }
  ]
}
```
`latestReading` là `null` nếu sensor chưa có số đo. `auth_token` **không bao giờ** trả về qua API (trừ khi tạo sensor mới, mục mở rộng).

### GET /sensors/{id}

Cùng cấu trúc một phần tử của `/sensors`. Không tìm thấy: 404 `NOT_FOUND`.

### GET /sensors/{id}/readings

| Query | Mặc định | Mô tả |
|---|---|---|
| `from` | now − 1 giờ | Thời điểm bắt đầu (ISO-8601) |
| `to` | now | Thời điểm kết thúc, khoảng nửa mở `[from, to)` |
| `interval` | `raw` | `raw`, `1m`, `5m`, `1h` |

Response 200 (cấu trúc thống nhất cho mọi `interval`; với `raw` thì `minTemp = maxTemp = temperature` và `count = 1`):

```json
{
  "sensorId": "S-001",
  "interval": "5m",
  "from": "2026-12-21T07:30:00Z",
  "to": "2026-12-21T08:30:00Z",
  "points": [
    {"ts": "2026-12-21T07:30:00Z", "temperature": -18.2, "minTemp": -18.9, "maxTemp": -17.5, "humidity": 61.8, "count": 150},
    {"ts": "2026-12-21T07:35:00Z", "temperature": -18.0, "minTemp": -18.6, "maxTemp": -17.3, "humidity": 62.1, "count": 150}
  ]
}
```
`temperature`/`humidity` là trung bình trong khung. Kết quả tối đa 2000 điểm; vượt quá trả 400 `VALIDATION_ERROR` kèm gợi ý dùng `interval` lớn hơn.

### GET /sensors/{id}/threshold

```json
{"sensorId": "S-001", "minTemp": -25.0, "maxTemp": -15.0, "breachCount": 2, "hysteresis": 0.5, "updatedAt": "2026-12-21T08:00:00Z"}
```

### PUT /sensors/{id}/threshold (ADMIN)

Request:
```json
{"minTemp": -22.0, "maxTemp": -16.0, "breachCount": 3, "hysteresis": 0.5}
```
Ràng buộc: `minTemp < maxTemp`; `breachCount` từ 1 đến 10; `hysteresis >= 0`. Response 200: object ngưỡng như `GET`.

### GET /alerts

| Query | Mô tả |
|---|---|
| `status` | `ACTIVE`, `ACKNOWLEDGED`, `RESOLVED` (có thể truyền nhiều giá trị, cách nhau bằng dấu phẩy) |
| `type` | `HIGH_TEMP`, `LOW_TEMP`, `SENSOR_OFFLINE`, `DATA_ANOMALY`, `HUMIDITY_HIGH`, `HUMIDITY_LOW`, `DOOR_OPEN` |
| `sensorId` | Lọc theo sensor |
| `from`, `to` | Lọc theo `raisedAt` |
| `page`, `size` | Phân trang. Sắp xếp mới nhất trước |

Response 200 (đối tượng cảnh báo dùng chung cho REST và WebSocket):

```json
{
  "items": [
    {
      "id": 12,
      "sensorId": "S-001",
      "type": "HIGH_TEMP",
      "severity": "WARNING",
      "status": "ACTIVE",
      "message": "S-001: -12.5°C vượt ngưỡng tối đa -15.0°C",
      "reason": null,
      "value": -12.5,
      "threshold": -15.0,
      "raisedAt": "2026-12-21T08:29:58Z",
      "acknowledgedAt": null,
      "acknowledgedBy": null,
      "resolvedAt": null
    }
  ],
  "page": 1, "size": 50, "total": 1
}
```

### GET /alerts/{id}

Một đối tượng cảnh báo như trên.

### POST /alerts/{id}/ack (ADMIN)

Không có body. Hành vi:

| Loại cảnh báo | Chuyển trạng thái |
|---|---|
| `HIGH_TEMP`, `LOW_TEMP`, `SENSOR_OFFLINE`, `HUMIDITY_HIGH`, `HUMIDITY_LOW`, `DOOR_OPEN` | `ACTIVE → ACKNOWLEDGED` (vẫn mở cho đến khi điều kiện hết, lúc đó tự `RESOLVED`) |
| `DATA_ANOMALY` | `ACTIVE → RESOLVED` |

Response 200: đối tượng cảnh báo sau khi cập nhật. Cảnh báo đã `RESOLVED`/`ACKNOWLEDGED`: 409 `CONFLICT`.

### GET /dashboard/summary

```json
{"sensorsTotal": 5, "sensorsOnline": 4, "sensorsOffline": 1, "activeAlerts": 2, "criticalAlerts": 1, "updatedAt": "2026-12-21T08:30:02Z"}
```
`activeAlerts` đếm cảnh báo có `status <> RESOLVED`. `criticalAlerts` là phần trong đó có `severity = CRITICAL`.

### GET /health (không cần token)

```json
{"status": "UP", "db": "UP", "connectedSensors": 4, "uptimeSec": 5230}
```

### Mở rộng: POST /sensors (ADMIN)

Request: `{"id":"S-006","name":"Kho đông C","location":"Kho đông C","token":null}`. Nếu `token` là `null`, server tự sinh. Response 201 trả sensor kèm `"authToken"` **một lần duy nhất**. Tạo kèm ngưỡng mặc định. Trùng `id`: 409.

### Mở rộng: PUT /sensors/{id} (ADMIN)

Request: `{"name":"...","location":"...","enabled":true}`. Đặt `enabled=false` sẽ ngắt phiên TCP đang mở của sensor đó.

## 4. WebSocket

**Kết nối:** `ws://localhost:8080/ws?token=<jwt>` (trình duyệt không gắn được header khi mở WebSocket nên token đi qua query). Token sai/hết hạn: server đóng với mã `4401`.

**Server → Client:** mọi sự kiện có dạng `{"event": "...", "ts": "...", "data": {...}}`.

| event | Khi nào | `data` |
|---|---|---|
| `reading.new` | Mỗi số đo hợp lệ vừa lưu | `{"sensorId":"S-001","temperature":-18.4,"humidity":62.5,"doorOpen":false,"measuredAt":"2026-12-21T08:30:00Z"}` |
| `sensor.status` | Sensor chuyển ONLINE/OFFLINE | `{"sensorId":"S-004","status":"OFFLINE","lastSeenAt":"2026-12-21T08:12:40Z"}` |
| `alert.raised` | Sinh cảnh báo mới | Đối tượng cảnh báo (mục `GET /alerts`) |
| `alert.updated` | Cảnh báo được ack hoặc tự resolve | Đối tượng cảnh báo sau cập nhật |
| `pong` | Trả lời `ping` | `{}` |

Ví dụ:
```json
{"event":"reading.new","ts":"2026-12-21T08:30:00Z","data":{"sensorId":"S-001","temperature":-18.4,"humidity":62.5,"doorOpen":false,"measuredAt":"2026-12-21T08:30:00Z"}}
```

**Client → Server:** `{"action":"ping"}` mỗi 25 giây để giữ kết nối; server trả `pong`.

**Reconnect (FE):** backoff 1s, 2s, 4s, ... tối đa 30s. Sau mỗi lần kết nối lại, gọi `GET /sensors` và `GET /alerts?status=ACTIVE,ACKNOWLEDGED` để đồng bộ lại trạng thái (sự kiện trong lúc mất kết nối không được phát lại).

## 5. Gợi ý cho FE làm mock

- Dựng mock server hoặc file JSON tĩnh từ đúng các ví dụ ở trên; giữ nguyên tên trường để nối API thật không phải sửa.
- Giả lập WebSocket bằng `setInterval` phát `reading.new` mỗi 2 giây cho 5 sensor, thỉnh thoảng phát `alert.raised`.
- Dải giá trị thực tế: kho đông −25…−15°C, kho mát 0…8°C, độ ẩm 50…80%.

## 6. Lịch sử thay đổi

| Version | Ngày | Nội dung |
|---|---|---|
| 1.0 | 18/12/2026 | Bản đầu tiên, đã chốt |
