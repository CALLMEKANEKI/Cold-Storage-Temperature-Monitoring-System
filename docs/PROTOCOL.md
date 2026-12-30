# Đặc tả giao thức TCP: Sensor ↔ Server

> **Version 1.0 – ĐÃ CHỐT (18/12/2026).** Mọi thay đổi phải qua PR sửa file này, Lead duyệt và báo cả nhóm.
> Người dùng chính: BE (server), Lead (simulator).

## 1. Thông số truyền tải

| Mục | Giá trị |
|---|---|
| Transport | TCP |
| Cổng mặc định | `9000` (biến môi trường `TCP_PORT`) |
| Encoding | UTF-8 |
| Framing | Mỗi message là **một object JSON trên đúng một dòng**, kết thúc bằng `\n` (LF) |
| Độ dài tối đa một dòng | 4096 byte. Vượt quá: server trả `INVALID_MESSAGE` (fatal) rồi đóng kết nối |
| Thời gian | ISO-8601 UTC, kết thúc bằng `Z`, ví dụ `2026-12-21T08:30:00Z` (Java: `Instant.parse`) |
| Đơn vị | Nhiệt độ °C, độ ẩm %RH |

## 2. Envelope (mọi message, cả hai chiều)

```json
{"v":1,"type":"SENSOR_DATA","id":"42","ts":"2026-12-21T08:30:00Z","payload":{}}
```

| Trường | Kiểu | Bắt buộc | Mô tả |
|---|---|---|---|
| `v` | int | có | Phiên bản giao thức, hiện là `1` |
| `type` | string | có | Loại message (mục 3) |
| `id` | string | có với message client gửi | Duy nhất trong một phiên TCP. Simulator dùng số tăng dần dạng chuỗi: `"1"`, `"2"`, ... Message server gửi có thể bỏ `id`, server trả lời bằng `payload.refId` |
| `ts` | string | có | Client: thời điểm đo/gửi. Server: thời điểm gửi |
| `payload` | object | có | Nội dung; dùng `{}` nếu không có |

## 3. Danh sách message

| type | Hướng | Mục đích |
|---|---|---|
| `AUTH` | Client → Server | Xác thực sensor. **Phải là message đầu tiên** của phiên |
| `AUTH_ACK` | Server → Client | Xác thực thành công + tham số phiên |
| `SENSOR_DATA` | Client → Server | Gửi số đo |
| `HEARTBEAT` | Client → Server | Báo còn sống khi không có số đo |
| `ACK` | Server → Client | Đã nhận `SENSOR_DATA` hoặc `HEARTBEAT` |
| `ERROR` | Server → Client | Báo lỗi |

> **Lưu ý:** cảnh báo (`ALERT`) **không đi qua TCP sensor**. Cảnh báo do server sinh ra và đẩy lên web qua WebSocket (xem `API.md`). Sensor chỉ gửi dữ liệu.

## 4. Chi tiết từng message

### 4.1 AUTH (C → S)

| Payload | Kiểu | Bắt buộc | Ghi chú |
|---|---|---|---|
| `sensorId` | string | có | Tối đa 32 ký tự, ví dụ `S-001`. Phải tồn tại và `enabled = true` |
| `token` | string | có | Khớp `sensors.auth_token` |
| `client` | string | không | Ví dụ `simulator/1.0` |

```json
{"v":1,"type":"AUTH","id":"1","ts":"2026-12-21T08:30:00Z","payload":{"sensorId":"S-001","token":"demo-token-s001","client":"simulator/1.0"}}
```

### 4.2 AUTH_ACK (S → C)

```json
{"v":1,"type":"AUTH_ACK","ts":"2026-12-21T08:30:00Z","payload":{"refId":"1","status":"OK","heartbeatIntervalMs":10000,"sessionTimeoutMs":30000}}
```

Xác thực thất bại: server gửi `ERROR` (`AUTH_FAILED`, fatal) rồi đóng kết nối, **không** gửi `AUTH_ACK`.

### 4.3 SENSOR_DATA (C → S)

| Payload | Kiểu | Bắt buộc | Ràng buộc |
|---|---|---|---|
| `temperature` | number | có | JSON number, trong `[-60, 60]` |
| `humidity` | number | không | Trong `[0, 100]` |
| `doorOpen` | boolean | không | Mặc định `false` |

```json
{"v":1,"type":"SENSOR_DATA","id":"2","ts":"2026-12-21T08:30:02Z","payload":{"temperature":-18.4,"humidity":62.5,"doorOpen":false}}
```

`ts` của envelope chính là thời điểm đo (`readings.measured_at`).

### 4.4 HEARTBEAT (C → S)

```json
{"v":1,"type":"HEARTBEAT","id":"3","ts":"2026-12-21T08:30:12Z","payload":{}}
```

### 4.5 ACK (S → C)

```json
{"v":1,"type":"ACK","ts":"2026-12-21T08:30:02Z","payload":{"refId":"2"}}
```

Server gửi `ACK` cho **mọi** `SENSOR_DATA` hợp lệ (kể cả bản ghi trùng, xem mục 8) và mọi `HEARTBEAT`.

### 4.6 ERROR (S → C)

```json
{"v":1,"type":"ERROR","ts":"2026-12-21T08:30:02Z","payload":{"refId":"2","code":"VALUE_OUT_OF_RANGE","message":"temperature phải trong [-60, 60]","fatal":false}}
```

`refId` có thể vắng nếu không xác định được message gây lỗi. `fatal = true` nghĩa là server sắp đóng kết nối.

## 5. Vòng đời phiên

```mermaid
sequenceDiagram
    participant S as Sensor (client)
    participant V as Server
    S->>V: TCP connect
    S->>V: AUTH (trong 5 giây)
    V-->>S: AUTH_ACK (heartbeatIntervalMs, sessionTimeoutMs)
    loop mỗi chu kỳ đo (mặc định 2 giây)
        S->>V: SENSOR_DATA
        V-->>S: ACK
    end
    loop mỗi 10 giây nếu không có SENSOR_DATA
        S->>V: HEARTBEAT
        V-->>S: ACK
    end
    Note over S,V: Im lặng quá 30 giây: server đóng kết nối, sensor OFFLINE
```

## 6. Timeout, heartbeat, reconnect

| Quy tắc | Giá trị |
|---|---|
| Hạn gửi `AUTH` sau khi kết nối | 5 giây. Quá hạn: `ERROR TIMEOUT` (fatal) |
| Chu kỳ heartbeat | `heartbeatIntervalMs` = 10000. `SENSOR_DATA` cũng được tính là tín hiệu sống, chỉ cần gửi `HEARTBEAT` khi không có số đo trong chu kỳ |
| Phiên hết hạn (server) | Không nhận message nào trong `sessionTimeoutMs` = 30000 (3 chu kỳ): đóng socket, sensor chuyển `OFFLINE`, sinh cảnh báo `SENSOR_OFFLINE` |
| Reconnect (client) | Backoff 1s, 2s, 4s, 8s, 16s, 30s (tối đa), cộng jitter ±20%. Về 1s sau khi nhận `AUTH_ACK` |
| Phiên trùng | Cùng `sensorId` `AUTH` khi đang có phiên cũ: **phiên mới thắng**, server đóng phiên cũ (tránh kẹt vì kết nối nửa chết) |
| Tần suất tối đa | 10 `SENSOR_DATA`/giây/sensor. Vượt: `ERROR RATE_LIMITED`, bỏ qua message, không đóng kết nối. Simulator mặc định 1 message/2 giây |

## 7. Mã lỗi

| code | fatal | Khi nào |
|---|---|---|
| `INVALID_JSON` | không | Dòng không parse được thành JSON |
| `INVALID_MESSAGE` | không (fatal nếu dòng > 4096 byte) | Thiếu trường bắt buộc, sai kiểu, `temperature` là `null`/chuỗi |
| `UNSUPPORTED_VERSION` | có | `v` khác `1` |
| `UNKNOWN_TYPE` | không | `type` không có trong mục 3 |
| `UNAUTHENTICATED` | có | Gửi message khác `AUTH` trước khi xác thực |
| `AUTH_FAILED` | có | Sai `sensorId`/`token` hoặc sensor bị vô hiệu hóa |
| `VALUE_OUT_OF_RANGE` | không | `temperature`/`humidity` ngoài dải cho phép |
| `INVALID_TIMESTAMP` | không | `ts` của `SENSOR_DATA` ngoài `[now − 1 giờ, now + 5 phút]` |
| `RATE_LIMITED` | không | Gửi quá 10 message/giây |
| `TIMEOUT` | có | Không `AUTH` trong 5 giây, hoặc phiên im lặng quá 30 giây |
| `TOO_MANY_ERRORS` | có | 10 lỗi không-fatal liên tiếp |
| `INTERNAL_ERROR` | không | Lỗi phía server (DB lỗi, ...) |

## 8. Thứ tự validate (server)

1. Độ dài dòng ≤ 4096 byte.
2. Parse JSON (`INVALID_JSON`).
3. Có `v` (số nguyên), `type` (chuỗi), `id` (chuỗi), `ts` (chuỗi), `payload` (object); sai: `INVALID_MESSAGE`.
4. `v == 1` (`UNSUPPORTED_VERSION`).
5. `type` hợp lệ (`UNKNOWN_TYPE`).
6. Phiên đã xác thực, trừ message `AUTH` (`UNAUTHENTICATED`).
   **6b.** Phiên đã xác thực nhưng message là `AUTH` lặp lại, hoặc type chỉ do server gửi (`AUTH_ACK`, `ACK`, `ERROR`): trả `INVALID_MESSAGE` (non-fatal), không đổi trạng thái phiên. Lỗi này vẫn được tính vào bộ đếm lỗi non-fatal liên tiếp (`TOO_MANY_ERRORS`).
7. Validate `payload` theo từng type: sai kiểu/thiếu là `INVALID_MESSAGE`, ngoài dải là `VALUE_OUT_OF_RANGE`. `ts` phải là chuỗi ISO-8601 UTC hợp lệ; sai: `INVALID_MESSAGE`.
8. `ts` của `SENSOR_DATA` nằm trong cửa sổ cho phép (`INVALID_TIMESTAMP`).

Bản ghi trùng `(sensorId, ts)`: bỏ qua việc lưu (DB dùng `ON CONFLICT DO NOTHING`) nhưng vẫn trả `ACK`.

## 9. Quy tắc nghiệp vụ và cảnh báo

Ngưỡng lấy từ bảng `thresholds` theo từng sensor. Bộ đếm vi phạm giữ trong bộ nhớ, reset khi server khởi động lại hoặc sensor offline. Khi `PUT /sensors/{id}/threshold` thành công, server làm mới cache ngay trong cùng tiến trình.

| Loại cảnh báo | Điều kiện sinh | Điều kiện tự động resolve |
|---|---|---|
| `HIGH_TEMP` | `breachCount` số đo liên tiếp có `temperature > maxTemp`, và chưa có cảnh báo mở (ACTIVE/ACKNOWLEDGED) cùng loại | `temperature <= maxTemp − hysteresis` |
| `LOW_TEMP` | `breachCount` số đo liên tiếp có `temperature < minTemp`, và chưa có cảnh báo mở cùng loại | `temperature >= minTemp + hysteresis` |
| `SENSOR_OFFLINE` | Phiên hết hạn (mục 6) | Sensor `AUTH` thành công trở lại, status về `ONLINE` |
| `DATA_ANOMALY` | Xem bảng dưới | Không tự resolve; `POST /alerts/{id}/ack` chuyển thẳng sang `RESOLVED` |
| `HUMIDITY_HIGH` | Một số đo có `humidity > HUMIDITY_MAX` (mặc định 85 %) | `humidity <= HUMIDITY_MAX − 2` |
| `HUMIDITY_LOW` | Một số đo có `humidity < HUMIDITY_MIN` (mặc định 30 %) | `humidity >= HUMIDITY_MIN + 2` |
| `DOOR_OPEN` | `doorOpen = true` liên tục từ `DOOR_OPEN_LIMIT_SECONDS` giây (mặc định 60) tính theo `ts` của các số đo | Số đo có `doorOpen = false` |

Quy tắc môi trường dùng chung cho mọi sensor và cấu hình bằng biến môi trường của server: `HUMIDITY_MAX`, `HUMIDITY_MIN`, `DOOR_OPEN_LIMIT_SECONDS`. Số đo không có `humidity` thì bỏ qua phần độ ẩm. `HUMIDITY_*` là `CRITICAL` nếu vượt ngưỡng từ 10 điểm phần trăm trở lên, ngược lại `WARNING`; `DOOR_OPEN` luôn `WARNING`.

**Mức độ (severity):** `HIGH_TEMP`/`LOW_TEMP` là `WARNING` nếu vượt ngưỡng dưới 5°C, `CRITICAL` nếu từ 5°C trở lên (xác định lúc sinh, không nâng cấp sau đó). `SENSOR_OFFLINE` luôn `CRITICAL`. `DATA_ANOMALY` luôn `WARNING`.

**DATA_ANOMALY** (`alerts.reason`):

| reason | Điều kiện | Xử lý số đo |
|---|---|---|
| `OUT_OF_RANGE` | `temperature` ngoài `[-60, 60]` | Từ chối, không lưu, trả `VALUE_OUT_OF_RANGE` |
| `INVALID_VALUE` | `temperature` là `null`/không phải số | Từ chối, không lưu, trả `INVALID_MESSAGE` |
| `SPIKE` | Chênh lệch so với số đo trước > 10°C trong ≤ 60 giây | Vẫn lưu và `ACK`, chỉ sinh cảnh báo |

Giới hạn: tối đa 1 `DATA_ANOMALY` mỗi sensor mỗi 60 giây để tránh spam.

Chi tiết triển khai:
- `INVALID_VALUE` chỉ áp dụng khi trường `temperature` **có mặt** nhưng không phải số (`"abc"`, `null`, `true`). Thiếu hẳn `temperature` là `INVALID_MESSAGE` thường, không sinh cảnh báo.
- `SPIKE` so sánh với số đo đã xử lý gần nhất của cùng sensor (theo `ts`, tính cả khi sensor vừa kết nối lại); số đo đến sai thứ tự (`ts` ≤ số đo trước) không dùng để so sánh. Spike không ảnh hưởng việc đánh giá `HIGH_TEMP`/`LOW_TEMP`.
- Giới hạn 60 giây dùng chung cho mọi `reason` của cùng sensor; cảnh báo bị chặn chỉ ghi log, không lưu.
- `alerts.value` là `NUMERIC(8,2)`: với `OUT_OF_RANGE` có giá trị quá lớn (> 999999) thì `value` để `null`. `threshold` của `OUT_OF_RANGE` là biên bị vượt (`60` hoặc `-60`).

Chỉ đánh giá ngưỡng cho số đo có `ts` trong 60 giây gần nhất (tránh cảnh báo từ dữ liệu cũ).

## 10. Test vector cho BE (unit test parser/validator)

| # | Dòng gửi | Kỳ vọng |
|---|---|---|
| 1 | `AUTH` hợp lệ (`S-001`, `demo-token-s001`) | `AUTH_ACK` |
| 2 | `SENSOR_DATA` trước khi `AUTH` | `ERROR UNAUTHENTICATED`, fatal |
| 3 | `hello` (không phải JSON) | `ERROR INVALID_JSON` |
| 4 | `SENSOR_DATA` với `"temperature":"abc"` | `ERROR INVALID_MESSAGE` |
| 5 | `SENSOR_DATA` với `"temperature":75` | `ERROR VALUE_OUT_OF_RANGE` + alert `DATA_ANOMALY/OUT_OF_RANGE` |
| 6 | `"v":2` | `ERROR UNSUPPORTED_VERSION`, fatal |
| 7 | `"type":"FOO"` | `ERROR UNKNOWN_TYPE` |
| 8 | `SENSOR_DATA` với `ts` cách hiện tại 2 giờ | `ERROR INVALID_TIMESTAMP` |
| 9 | Gửi lại `SENSOR_DATA` đúng `(sensorId, ts)` đã có | `ACK`, DB không thêm dòng |
| 10 | `S-001` (max = −15) gửi 2 số đo liên tiếp `-12.5` | `ACK` ×2, alert `HIGH_TEMP` sinh sau số đo thứ 2, severity `WARNING` |
| 11 | Sau #10 gửi `-15.6` | `ACK`, alert `HIGH_TEMP` chuyển `RESOLVED` (`-15.6 <= -15 − 0.5`) |
| 12 | Im lặng 30 giây | Đóng kết nối, sensor `OFFLINE`, alert `SENSOR_OFFLINE` |
| 13 | `AUTH` lần hai trong cùng phiên đã xác thực | `ERROR INVALID_MESSAGE`, non-fatal, phiên vẫn dùng được |
| 14 | Client đã xác thực gửi type `ACK` | `ERROR INVALID_MESSAGE`, non-fatal |
| 15 | `"v":2`, `"type":"FOO"`, `"ts":"invalid-time"` | `ERROR UNSUPPORTED_VERSION`, fatal |
| 16 | Phiên đã xác thực gửi `SENSOR_DATA` với `"temperature":75` và `ts` cách hiện tại 2 giờ | `ERROR VALUE_OUT_OF_RANGE`, non-fatal |

## 11. Lịch sử thay đổi

| Version | Ngày | Nội dung |
|---|---|---|
| 1.0 | 18/12/2026 | Bản đầu tiên, đã chốt |
| 1.0.2 | 22/12/2026 | Bổ sung quy tắc xử lý AUTH lặp lại và message chỉ dành cho server; bổ sung test vector 13 và 14 |
| 1.0.3 | 23/12/2026 | Làm rõ thứ tự validate envelope, version, type, xác thực, payload và timestamp; bổ sung test vector 15 và 16; không đổi giao thức |
