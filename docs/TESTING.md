# Hướng dẫn kiểm thử

Tài liệu này gom các lệnh kiểm thử theo từng phần của server. Chạy toàn bộ: `mvn -B -ntp verify` ở thư mục gốc repo.

Các integration test dùng Testcontainers (PostgreSQL 16 riêng cho mỗi lớp test) nên cần **Docker Desktop đang chạy**; khi Docker không khả dụng, các test đó được bỏ qua.

## Kiểm thử lưu readings

```powershell
mvn -pl server "-Dtest=ReadingPersistenceIntegrationTest" test
```

## Kiểm thử Authentication

Khởi động PostgreSQL và thiết lập các biến môi trường database.
Thiết lập thêm `JWT_SECRET` và thông tin admin nếu bảng `users` trống.

Terminal 1 - Khởi động TCP Server:

```powershell
$env:TCP_PORT = "19000"
mvn -pl server exec:java
```

Terminal 2 - Chạy script kiểm thử với dữ liệu demo từ migration V2:

```powershell
.\server\scripts\test-database-auth.ps1 -Port 19000
```

Nếu server chạy trên cổng khác, truyền cổng tương ứng qua tham số `-Port`.

## Kiểm thử lưu readings

Bật Docker Desktop để chạy integration test với Testcontainers PostgreSQL 16.

```powershell
mvn -pl server "-Dtest=ReadingPersistenceIntegrationTest" test
```

Integration test tự tạo PostgreSQL riêng và được bỏ qua khi Docker không khả dụng.

## Kiểm thử Auth người dùng

- Server tạo admin khi khởi động nếu bảng `users` trống.
- Tạo thêm viewer nếu cấu hình đầy đủ hai biến môi trường tương ứng.
- Không tạo lại hoặc ghi đè tài khoản khi bảng `users` đã có dữ liệu.
- JWT sử dụng HS256 và hết hạn sau 8 giờ.
- Không lưu mật khẩu dạng plaintext hoặc log mật khẩu và JWT.

Bật Docker Desktop để chạy đầy đủ unit test và integration test:

```powershell
mvn -B -ntp -pl server "-Dtest=PasswordHasherTest,AuthServiceTest,AuthIntegrationTest" test
```

Integration test sử dụng PostgreSQL 16 riêng thông qua Testcontainers
và được bỏ qua khi Docker không khả dụng.

Các lớp AuthService và UserRepository được cung cấp để tích hợp
REST API và WebSocket trong các task liên quan.

## Kiểm thử Heartbeat và Session Timeout

- Sensor phải gửi AUTH trong vòng 5 giây sau khi kết nối.
- AUTH thành công cập nhật trạng thái ONLINE.
- HEARTBEAT hoặc SENSOR_DATA hợp lệ cập nhật last_seen_at
  và gia hạn phiên.
- Session timeout sau 30 giây không nhận message hợp lệ.
- Thời hạn nhận hoàn chỉnh một dòng message là 30 giây.
- Khi trùng sensorId, phiên mới thay thế phiên cũ.
- Khi timeout, server đóng socket, cập nhật OFFLINE
  và gọi callback AlertService.

Chạy kiểm thử TCP Heartbeat:

```powershell
mvn -B -ntp -pl server "-Dtest=HeartbeatIntegrationTest" test
```

Bật Docker Desktop để kiểm thử trạng thái sensor trên PostgreSQL:

```powershell
mvn -B -ntp -pl server "-Dtest=HeartbeatDatabaseIntegrationTest" test
```

Các test sử dụng timeout rút ngắn để giảm thời gian kiểm thử.
Giá trị timeout khi chạy server vẫn tuân theo PROTOCOL.md.

Phần lưu và xử lý cảnh báo SENSOR_OFFLINE thực tế
sẽ được triển khai trong task Alert Engine (T3).

### Tích hợp RealtimePublisher

- Interface: com.coldstorage.server.realtime.RealtimePublisher.
- Nhan publisher qua constructor cua TcpServer va SessionRegistry.
- Phat sensor.status sau khi DB cap nhat trang thai thanh cong.
- Payload gom sensorId, status va lastSeenAt.
- Khong phat lap khi heartbeat hoac thay the phien trung.
- NoOpRealtimePublisher duoc dung khi chua tich hop WebSocket.
- REST, WebSocket va reading.new do Lead tich hop.

## Kiểm thử Alert Engine (T3)

Alert Engine đánh giá nhiệt độ theo ngưỡng riêng của từng sensor.

- HIGH_TEMP: nhiệt độ vượt ngưỡng tối đa đủ số lần liên tiếp.
- LOW_TEMP: nhiệt độ thấp hơn ngưỡng tối thiểu đủ số lần liên tiếp.
- WARNING khi mức vượt ngưỡng dưới 5°C; CRITICAL khi từ 5°C trở lên.
- Tự resolve cảnh báo khi nhiệt độ phục hồi theo hysteresis.
- SENSOR_OFFLINE được sinh khi phiên hết hạn và tự resolve khi AUTH thành công trở lại.
- Chỉ đánh giá ngưỡng đối với reading mới lưu và có timestamp trong 60 giây gần nhất.
- Reset bộ đếm khi sensor offline hoặc cấu hình ngưỡng thay đổi.
- Bỏ qua SQLSTATE 23505 khi đã có cảnh báo mở cùng loại.
- Giữ nguyên thông tin acknowledge khi cảnh báo tự resolve.

### Tích hợp realtime

- AlertEngine triển khai AlertService và ThresholdChangeListener.
- AlertEngine nhận RealtimePublisher qua constructor.
- Phát alert.raised khi tạo cảnh báo mới.
- Phát alert.updated khi cảnh báo tự resolve.
- Payload sử dụng định dạng đối tượng cảnh báo trong docs/API.md.
- REST gọi callback làm mới cache sau khi cập nhật ngưỡng thành công.
- Sử dụng REST/WebSocket do Lead triển khai, không tạo WebSocket riêng.
- Không thay đổi database schema hoặc TCP protocol.

### Chạy kiểm thử T3

Bật Docker Desktop để chạy đầy đủ integration test:

```powershell
mvn -B -ntp -pl server "-Dtest=AlertEngineTest,AlertEngineIntegrationTest,AlertRealtimeIntegrationTest" test
```

Các nhóm kiểm thử:

- AlertEngineTest: 15 unit test.
- AlertEngineIntegrationTest: 7 integration test trên PostgreSQL 16.
- AlertRealtimeIntegrationTest: 2 integration test cho HTTP PUT và WebSocket.

Test vector 10, 11 và phần cảnh báo của vector 12 đã được triển khai.
Integration test tự tạo database riêng bằng Testcontainers.
Test timeout sử dụng thời gian rút ngắn; timeout production vẫn là 30 giây.

## Kiểm thử cả hệ thống

- Chạy tay theo kịch bản trong [`DEMO.md`](DEMO.md) (Simulator, server, client).
- Test tải nhiều sensor: xem tài liệu test tải (`LOAD_TEST.md`) khi đã có trong `docs/`.
