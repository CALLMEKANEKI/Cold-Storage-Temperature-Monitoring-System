# Kịch bản demo

Thời lượng dự kiến: 10 đến 12 phút. Các lệnh gây lỗi và kết quả mong đợi ở phần 3 đã được chạy thử trên stack Docker thật (cảnh báo nhiệt độ cao, spike, ngoài dải, giá trị sai kiểu, sensor mất tín hiệu, xác nhận cảnh báo).

## 1. Chuẩn bị (làm trước buổi demo)

Mô hình hai máy:

| Máy | Chạy | Ghi chú |
|---|---|---|
| A (server) | Docker: PostgreSQL + server, và Simulator | Mở tường lửa cổng 9000 và 8080 |
| B (client) | Desktop Client JavaFX | Nhập địa chỉ `<IP máy A>:8080` ở màn đăng nhập |

Checklist, theo thứ tự:

1. Hai máy cùng mạng, đồng bộ đồng hồ (Windows: Settings > Time & language > Sync now). Server từ chối số đo có `ts` lệch quá xa so với giờ server.
2. Máy A: lấy IP bằng `ipconfig`. Từ máy B kiểm tra: `curl http://<IP máy A>:8080/api/v1/health` phải trả JSON trạng thái.
3. Máy A: tạo database sạch để có lại tài khoản mặc định và ngưỡng mẫu:

   ```powershell
   cd deploy
   docker compose --profile full down -v
   docker compose --profile full up -d --build
   docker compose logs -f server     # chờ dòng báo server đã lắng nghe TCP 9000 và HTTP 8080
   ```

4. Máy A (terminal mới, thư mục gốc repo): chạy Simulator với 5 sensor.

   ```powershell
   mvn -q -pl simulator exec:java "-Dexec.args=--host localhost --sensors 5"
   ```

   Giữ terminal này mở: ở đây gõ các lệnh gây lỗi.
5. Máy B: chạy client, **bỏ tick "Dùng dữ liệu giả"**.

   ```powershell
   mvn -q -pl client javafx:run
   ```

   Đăng nhập bằng tài khoản `ADMIN_USERNAME` / `ADMIN_PASSWORD` lấy từ `deploy/.env`. Tài khoản VIEWER dùng để minh họa phân quyền.
6. Chạy thử một lượt đầy đủ trước giờ demo, rồi làm lại bước 3 để về trạng thái sạch.

## 2. Mở đầu (1 phút)

Nói ngắn: hệ thống giám sát nhiệt độ kho lạnh gồm Simulator (TCP) → Server (lưu PostgreSQL, sinh cảnh báo) → Client JavaFX (REST + WebSocket). Cho xem sơ đồ ở [`ARCHITECTURE.md`](ARCHITECTURE.md), phần 1.

## 3. Các cảnh demo

Mỗi cảnh: thao tác, điều cần chỉ cho người xem.

### Cảnh 1. Dữ liệu realtime (1 đến 2 phút)

- Client: màn **Tổng quan**. Năm thẻ sensor ONLINE, số đo cập nhật khoảng 2 giây một lần.
- Mở **Chi tiết sensor** của `S-001`: biểu đồ đường chạy realtime, nhiệt độ quanh -20°C (kho đông), `S-004`, `S-005` quanh 4°C (kho mát).
- Mở **Lịch sử số đo**: bảng có lọc theo thời gian, xuất CSV.

### Cảnh 2. Nhiệt độ vượt ngưỡng (2 phút)

Ngưỡng mẫu của kho đông: tối đa -15°C. Ở terminal Simulator:

```
heat 1 8 120
```

- Sensor `S-001` tăng thêm 8°C trong 120 giây, nên quanh -12°C, vượt ngưỡng 3°C.
- Sau 2 số đo liên tiếp vượt ngưỡng (`breachCount` = 2) xuất hiện cảnh báo `HIGH_TEMP` mức **WARNING** (vượt dưới 5°C) trên màn **Cảnh báo** và trên thẻ sensor.
- Muốn có mức **CRITICAL** (vượt từ 5°C trở lên), dùng `heat 1 12 120`.
- Khi hết 120 giây nhiệt độ về lại bình thường, cảnh báo tự chuyển **RESOLVED** (cơ chế hysteresis) và biến mất khỏi màn Cảnh báo, vì màn này chỉ liệt kê cảnh báo đang mở (ACTIVE, ACKNOWLEDGED). Muốn chứng minh trạng thái RESOLVED trong DB: `GET /api/v1/alerts?status=RESOLVED` (cần JWT), hoặc truy vấn bảng `alerts`.

### Cảnh 3. Xác nhận cảnh báo và đổi ngưỡng (2 phút, tài khoản ADMIN)

- Khi cảnh báo `HIGH_TEMP` còn ở trạng thái "Chưa ACK", chọn dòng cảnh báo rồi bấm **Xác nhận đã xử lý (ACK)**: trạng thái chuyển ACKNOWLEDGED. Nút ACK chỉ bật với cảnh báo "Chưa ACK", nên phải bấm khi cảnh báo còn mở (vì vậy dùng `heat ... 120` thay vì 20 giây).
- Màn **Cấu hình ngưỡng**: sửa ngưỡng tối đa của một sensor, lưu. Ngưỡng có hiệu lực ngay, không cần khởi động lại server.
- Đăng nhập tài khoản VIEWER (đăng xuất rồi đăng nhập lại): màn Cấu hình ngưỡng hiện banner vai trò VIEWER, các ô nhập và nút lưu bị khóa; ACK cũng chỉ dành cho ADMIN (server trả 403 với VIEWER).

### Cảnh 4. Dữ liệu bất thường (2 phút)

```
spike 2 15
bad 3 range
bad 3 value
```

- `spike 2 15`: một số đo nhảy 15°C, được lưu bình thường nhưng sinh cảnh báo `DATA_ANOMALY` (lý do SPIKE).
- `bad 3 range`: gửi 75°C, server từ chối số đo và sinh `DATA_ANOMALY` (OUT_OF_RANGE).
- `bad 3 value`: gửi `"abc"`, server từ chối, sinh `DATA_ANOMALY` (INVALID_VALUE).
- Mỗi sensor tối đa một cảnh báo `DATA_ANOMALY` mỗi 60 giây: nếu lệnh thứ hai chạy sát lệnh đầu thì cảnh báo thứ hai không xuất hiện, đó là hành vi đúng. Cách nhau hơn 60 giây, hoặc dùng sensor khác như trên.
- `DATA_ANOMALY` không tự RESOLVED: bấm ACK để chuyển thẳng sang RESOLVED (cảnh báo biến mất khỏi danh sách đang mở).

### Cảnh 4b. Độ ẩm và cửa mở (2 phút)

```
humid 1 95 30
door 2 90
```

- `humid 1 95 30`: S-001 báo độ ẩm 95 % trong 30 giây, vượt 85 % nên sinh `HUMIDITY_HIGH` (CRITICAL vì vượt từ 10 điểm trở lên). Hết 30 giây độ ẩm về bình thường thì cảnh báo tự RESOLVED.
- `door 2 90`: S-002 mở cửa 90 giây; sau 60 giây mở liên tục sinh `DOOR_OPEN` (WARNING), đóng cửa thì tự RESOLVED.
- Ngưỡng dùng chung, đổi bằng biến môi trường server `HUMIDITY_MAX`, `HUMIDITY_MIN`, `DOOR_OPEN_LIMIT_SECONDS`.

### Cảnh 4c. Sensor dự phòng (2 phút, tùy chọn)

Chuẩn bị: nạp `deploy/seed-backup-sensors.sql` (một lần) rồi chạy Simulator thêm `--backup`: mỗi sensor có thêm bản dự phòng `S-001B` đến `S-005B` (màn Tổng quan có 10 thẻ).

- `offline 1 60`: ngắt S-001 trong 60 giây. Server ghi số đo của `S-001B` như số đo của S-001: thẻ S-001 vẫn nhận số đo mới và biểu đồ không đứt, trong khi sensor chính hiện OFFLINE.
- Với `offline` (ngắt kết nối) sensor chính OFFLINE ngay và không sinh cảnh báo `SENSOR_OFFLINE`; muốn có cả cảnh báo, dùng `silent 1 90`.
- Cùng lúc `heat 1 8 120` vẫn sinh `HIGH_TEMP` cho S-001 nhờ số đo của sensor dự phòng.
- Tắt cả hai (`offline 1 60` và `offline 1B 60`) thì S-001 mất dữ liệu.

### Cảnh 4d. Thông báo đẩy và chấm đỏ (1 phút)

Khi server sinh cảnh báo mới (ví dụ `heat 1 8 120`), client không cần đang mở màn Cảnh báo:

- Mục "Cảnh báo" ở thanh bên hiện chấm đỏ và đổi chữ thành "Cảnh báo (n)" với n là số cảnh báo ACTIVE.
- Một thẻ thông báo trượt hiện ở góc trên phải (tối đa 3 thẻ, tự tắt sau 8 giây, bấm vào để mở màn Cảnh báo).
- ACK hết cảnh báo thì chấm đỏ biến mất. Đăng nhập lại hoặc mất kết nối rồi nối lại thì số được tải lại từ server, không bật thông báo cho cảnh báo cũ.

### Cảnh 5. Sensor mất tín hiệu (2 phút)

```
silent 2 90
```

- `S-002` giữ kết nối nhưng ngừng gửi mọi message trong 90 giây.
- Sau 30 giây server đóng phiên: thẻ `S-002` chuyển **OFFLINE** và xuất hiện cảnh báo `SENSOR_OFFLINE` mức CRITICAL.
- Khi Simulator cho sensor kết nối lại (sau 90 giây), thẻ về ONLINE và cảnh báo tự RESOLVED (biến mất khỏi danh sách đang mở).
- Lưu ý: lệnh `offline` chỉ làm sensor chuyển OFFLINE, không sinh cảnh báo `SENSOR_OFFLINE`; chỉ hết phiên mới sinh cảnh báo.

### Cảnh 6. Mất kết nối server (1 phút, tùy chọn)

- Máy A: `docker compose --profile full stop server`, chờ khoảng 10 giây, rồi `docker compose --profile full start server`.
- Client tự kết nối lại và đồng bộ dữ liệu, không bắt đăng nhập lại; Simulator tự kết nối lại theo backoff.
- Chỉ trình bày cảnh này nếu đã chạy thử thành công trước đó.

### Cảnh 6b. Server dự phòng (2 phút, tùy chọn)

Chuẩn bị: chạy thêm server dự phòng cùng máy bằng `docker compose --profile full --profile ha up -d --build` (cổng 9001 TCP, 8081 HTTP). Nếu server dự phòng ở máy khác, dùng `docker-compose.standby.yml` (xem mục 5b của `ARCHITECTURE.md`).

- Simulator: `--host 192.168.10.2:9000,192.168.10.2:9001 --sensors 5` (danh sách server, mục đầu được ưu tiên).
- Client: ô địa chỉ ở màn Đăng nhập gõ `192.168.10.2:8080,192.168.10.2:8081`. Góc dưới trái ghi server đang dùng.
- Dừng server chính: `docker compose --profile full stop server`. Sau vài giây Simulator in dòng `Switching to backup server`, client chuyển sang server dự phòng, dữ liệu tiếp tục chảy, cùng một cơ sở dữ liệu nên lịch sử và cảnh báo không mất.
- Mô hình là active-passive theo thứ tự ưu tiên; cơ sở dữ liệu vẫn là điểm lỗi duy nhất (hạn chế đã nêu trong báo cáo).

### Cảnh 7. Tải nhiều sensor (tùy chọn, 1 phút)

Nếu cần nhắc đến kết quả test tải, chỉ ra tài liệu [`LOAD_TEST.md`](LOAD_TEST.md) (ban đầu chỉ 64/100 sensor kết nối được do thread pool cố định 64 worker; sau khi sửa, 100/100 sensor kết nối được, xem mục 10).

## 4. Kết thúc (1 phút)

Tóm tắt: giao thức TCP tự định nghĩa, lưu trữ PostgreSQL, cảnh báo thời gian thực, client JavaFX. Mở sẵn [`ARCHITECTURE.md`](ARCHITECTURE.md) để trả lời câu hỏi về thiết kế.

## 5. Xử lý sự cố khi demo

| Hiện tượng | Cách xử lý |
|---|---|
| Client không đăng nhập được | Kiểm tra ô địa chỉ server (`<IP>:8080`), tường lửa cổng 8080, mật khẩu trong `deploy/.env`. Chưa đổi mật khẩu sau khi `down -v` thì dùng đúng mật khẩu trong file |
| Sensor không hiện ONLINE | Xem log Simulator và `docker compose logs server`; kiểm tra cổng 9000 và token `demo-token-s00N` |
| Không thấy cảnh báo sau `heat` | Cảnh báo cần 2 số đo vượt ngưỡng liên tiếp (khoảng 4 giây); kiểm tra ngưỡng của sensor ở màn Cấu hình ngưỡng |
| Cảnh báo đã tự RESOLVED hoặc vừa ACK (DATA_ANOMALY) biến mất khỏi danh sách | Đúng thiết kế: màn Cảnh báo chỉ hiện cảnh báo đang mở. Xem RESOLVED bằng `GET /api/v1/alerts?status=RESOLVED` |
| Dữ liệu cũ gây rối | `docker compose --profile full down -v` rồi `up -d --build`, đăng nhập lại |
