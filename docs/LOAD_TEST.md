# Báo cáo kiểm thử tải Server

> **Cập nhật:** giới hạn 64 worker nêu trong mục 1-9 đã được sửa. Kiểm thử lại với 100 sensor: 100/100 AUTH thành công, xem [mục 10](#10-kiểm-thử-lại-sau-khi-sửa-tcp-pool).

## 1. Mục tiêu

- Kiểm thử khả năng phục vụ 50 và 100 sensor đồng thời.
- Đo CPU, RAM và số thread của tiến trình Server.
- Đo thời gian thực thi INSERT readings trên PostgreSQL.
- Đối chiếu số reading simulator gửi với số reading lưu trong database.
- Xác định điểm nghẽn làm căn cứ thực hiện Task B - Server Hardening.

## 2. Môi trường kiểm thử

| Thành phần | Cấu hình |
|---|---|
| Ngày kiểm thử | 27/12/2026 |
| Laptop | Acer Nitro AN515-58 |
| CPU | Intel Core i5-12500H |
| CPU cores / logical processors | 12 / 16 |
| RAM | 16 GB |
| Hệ điều hành | Windows |
| Java | JDK 17 |
| Database | PostgreSQL 16 trên Docker Desktop |
| TCP port | 19001 |
| PostgreSQL port | 5433 |
| TCP thread pool | Fixed thread pool, 64 workers |
| HikariCP | Cấu hình mặc định, quan sát 10 kết nối idle |
| Chu kỳ gửi reading | 2000 ms |
| Commit nền | 915f59e |
| Nhánh | feature/server-loadtest |

Server, simulator và PostgreSQL chạy trên cùng một máy.

Sử dụng database riêng cho từng lần kiểm thử:

- coldstorage_loadtest_50
- coldstorage_loadtest_100
- coldstorage_loadtest_100_repeat

Mỗi database có 100 sensor được kích hoạt và không có reading trước khi bắt đầu kiểm thử.

## 3. Chuẩn bị dữ liệu

Mở rộng deploy/seed-load-test.sql từ S-006 đến S-100.

Kết hợp với 5 sensor mặc định từ V2, tổng số sensor là 100.

Script sử dụng ON CONFLICT DO NOTHING nên có thể chạy lại mà không tạo sensor trùng.

Không thay đổi migration V1/V2, TCP protocol, simulator, POM hoặc Docker Compose.

## 4. Phương pháp kiểm thử

Chạy simulator từ thư mục gốc repository.

### 50 sensor

```powershell
mvn -B -ntp -pl simulator exec:java "-Dexec.args=--host localhost --port 19001 --start 1 --sensors 50 --interval-ms 2000"
```

### 100 sensor

```powershell
mvn -B -ntp -pl simulator exec:java "-Dexec.args=--host localhost --port 19001 --start 1 --sensors 100 --interval-ms 2000"
```

Lần kiểm thử bổ sung 100 sensor sử dụng JAR đóng gói theo README của simulator.

```powershell
mvn -B -ntp -pl simulator -Pdist "-DskipTests" package
java -jar simulator/target/simulator-1.0.0-SNAPSHOT.jar --host localhost --port 19001 --start 1 --sensors 100 --interval-ms 2000
```

Lệnh silent, list và quit được gửi tự động qua standard input để tránh sai lệch khi console liên tục in log.

### Đo hiệu năng

- Lấy mẫu CPU, working set RAM và tổng số thread JVM mỗi 5 giây bằng PowerShell.
- CPU được chuẩn hóa theo 16 logical processors.
- CPU và RAM chỉ đo tiến trình Java Server, không bao gồm simulator và PostgreSQL.
- Bật log_min_duration_statement = 0 trên database kiểm thử.
- Đặt log_parameter_max_length = 0 để hạn chế ghi giá trị tham số SQL.
- Lọc log thực thi INSERT INTO readings để tính min, average, max và P95.
- P95 sử dụng phương pháp nearest rank.
- Đối chiếu bộ đếm sent, ack của simulator với COUNT(*) trong readings.
- Chu kỳ gửi 2 giây nhỏ hơn heartbeat interval 10 giây; không tiêm message lỗi trong bài kiểm thử.

Việc bật SQL duration logging có thể tạo thêm overhead. Thời gian INSERT không bao gồm thời gian chờ HikariCP, toàn bộ quá trình xử lý TCP hoặc Alert Engine.

## 5. Kết quả kiểm thử

### 5.1. Tổng hợp kết nối và reading

| Chỉ số | 50 sensor | 100 sensor lần 1 | 100 sensor lần 2 |
|---|---:|---:|---:|
| Sensor yêu cầu | 50 | 100 | 100 |
| Sensor AUTH thành công | 50 | 64 | 64 |
| Sensor chưa AUTH thành công | 0 | 36 | 36 |
| Tỷ lệ AUTH thành công | 100% | 64% | 64% |
| Khoảng thời gian reading đầu-cuối (s) | 475.79 | 734.39 | 299.24 |
| Sent tại snapshot | 11400 | 20928 | 9595 |
| ACK tại snapshot | 11400 | 20928 | 9595 |
| Reading lưu trong DB | 11400 | 22719 | 9595 |
| Reading bị mất | 0 | N/A | 0 |
| Tỷ lệ lưu reading đã gửi | 100% | N/A | 100% |
| Throughput trung bình (reading/s) | 23.96 | 30.94 | 32.06 |
| ERROR response tại snapshot | 0 | 0 | 0 |
| AUTH timeout | 0 | 889 | 421 |
| Lượt log reconnect | 0 | 889 | 462 |
| Đáp ứng đủ sensor yêu cầu | PASS | FAIL | FAIL |

Lần kiểm thử 100 sensor đầu tiên gặp khó khăn khi nhập lệnh do console liên tục in log. Simulator tiếp tục gửi reading sau snapshot cuối nên không xác định được chính xác số reading gửi của toàn bộ lần chạy.

Kết quả lần chạy đó được giữ nguyên để phân tích hiệu năng và giới hạn kết nối.

Lần kiểm thử bổ sung chạy tự động trong 300 giây, kết thúc với exit code 0 và đối chiếu chính xác 9595 reading đã gửi, 9595 ACK, 9595 reading lưu DB.

Tại snapshot cuối của lần kiểm thử bổ sung:

- ONLINE: 64 sensor.
- BACKOFF: 28 sensor.
- CONNECTING: 8 sensor.

Không tính 36 sensor chưa AUTH thành công là reading bị mất, vì các sensor đó chưa gửi reading.

### 5.2. CPU, RAM và thread JVM

| Chỉ số | 50 sensor | 100 sensor lần 1 |
|---|---:|---:|
| CPU trung bình (%) | 0.305 | 0.290 |
| CPU tối đa (%) | 1.27 | 1.36 |
| RAM trung bình (MiB) | 151.88 | 154.98 |
| RAM tối thiểu (MiB) | 137.89 | 109.79 |
| RAM tối đa (MiB) | 186.32 | 193.44 |
| Thread JVM trung bình | 89.17 | 104.33 |
| Thread JVM tối đa | 97 | 116 |
| Số mẫu | 84 | 157 |

Khoảng thời gian lấy mẫu theo giờ Việt Nam:

- 50 sensor: 11:56:07 - 12:03:03.
- 100 sensor lần 1: 12:10:26 - 12:23:29.

Mẫu CPU/RAM của lần chạy 50 sensor không bao phủ toàn bộ thời gian gửi reading. Cả hai nhóm mẫu có bao gồm thời gian khởi động.

Số thread JVM bao gồm các thread ngoài TCP worker.

Không thực hiện đo CPU/RAM riêng trong lần chạy bổ sung vì mục đích chính của lần này là đối chiếu số reading và xác nhận giới hạn AUTH.

### 5.3. Thời gian thực thi INSERT

| Chỉ số | 50 sensor | 100 sensor lần 1 |
|---|---:|---:|
| Số mẫu INSERT | 11400 | 22719 |
| Average (ms) | 0.178 | 0.157 |
| Minimum (ms) | 0.041 | 0.038 |
| Maximum (ms) | 5.588 | 3.627 |
| P95 (ms) | 0.416 | 0.329 |

Số mẫu INSERT khớp số reading lưu trong database của hai bài kiểm thử chính.

Độ trễ thực thi INSERT không tăng ở lần chạy 100 sensor. Tuy nhiên, chỉ 64 sensor thực sự gửi dữ liệu nên chưa thể kết luận database đáp ứng đủ tải từ 100 sensor.

### 5.4. Log lỗi

| Chỉ số | 50 sensor | 100 sensor lần 1 |
|---|---:|---:|
| Dòng WARN/ERROR trong Server log | 0 | 952 |
| Dòng WARN/ERROR trong Simulator log | 0 | 898 |
| No AUTH_ACK within 5000 ms | 0 | 889 |
| Reconnecting in | 0 | 889 |

Các số WARN/ERROR được thống kê theo dòng log có chứa từ khóa tương ứng, không phải số lỗi độc lập đã được phân loại.

Log simulator ghi nhận các hiện tượng:

- Connected to localhost:19001.
- No AUTH_ACK within 5000 ms.
- Disconnected.
- Reconnecting in ... ms.

Bộ đếm err của simulator không bao gồm AUTH timeout.

## 6. Phân tích TCP thread pool

TcpServer sử dụng:

```java
private static final int THREAD_POOL_SIZE = 64;
Executors.newFixedThreadPool(THREAD_POOL_SIZE);
```

Mỗi ClientHandler phụ trách một kết nối TCP và giữ worker trong suốt thời gian xử lý kết nối.

Ở bài kiểm thử 50 sensor, tất cả sensor AUTH thành công và gửi dữ liệu bình thường.

Ở cả hai bài kiểm thử 100 sensor, chỉ 64 sensor AUTH thành công. Các sensor còn lại liên tục AUTH timeout và reconnect.

Trong lần kiểm thử bổ sung, quan sát tại cùng giai đoạn chạy tải:

- 75 TCP connections ở trạng thái Established.
- 64 sensor ONLINE trong PostgreSQL.
- 36 sensor OFFLINE.
- 10 kết nối database idle.

Kết quả phù hợp với giới hạn fixed thread pool 64 worker: socket có thể được accept nhưng chưa có worker xử lý AUTH.

Đây là điểm nghẽn chính được xác định từ cấu hình mã nguồn và kết quả kiểm thử.

## 7. Phân tích HikariCP

DatabaseConfig chưa cấu hình maximumPoolSize riêng.

Quan sát 10 kết nối idle trước khi chạy tải và tại một thời điểm trong lần kiểm thử bổ sung 100 sensor.

Chưa ghi nhận bằng chứng HikariCP bị cạn connection pool trong các số liệu đã thu thập.

Tuy nhiên, truy vấn pg_stat_activity chỉ là snapshot tại một thời điểm, chưa đo thời gian chờ lấy connection và chưa chứng minh pool đáp ứng đủ 100 sensor đã AUTH.

## 8. Đề xuất cho Task B

### Ưu tiên 1: TCP concurrency

- Xử lý giới hạn 64 worker đối với các kết nối TCP giữ lâu.
- Xem xét giới hạn hàng đợi kết nối và hành vi khi worker bận.
- Kiểm thử lại khả năng AUTH của ít nhất 100 sensor đồng thời.
- Không đánh đổi tính đúng đắn của session timeout và duplicate session.

### Ưu tiên 2: Kiểm tra khóa và database

- Đánh giá các thao tác DB trong synchronized của SessionRegistry và AlertEngine.
- Đánh giá việc publish event khi còn giữ khóa.
- Chỉ tối ưu sau khi có test hoặc bằng chứng về tác động.

### Ưu tiên 3: Quản lý trạng thái và logging

- Kiểm tra vòng đời map lastReadings và lastAnomalyAt.
- Bổ sung sensorId và refId trong log lỗi phù hợp.
- Phân biệt AUTH timeout, lỗi protocol, lỗi database và lỗi nội bộ.

Không thay đổi cấu hình HikariCP chỉ dựa trên các số liệu hiện tại.

## 9. Kết luận

- 50 sensor: PASS.
- 100 sensor: chưa đáp ứng đủ số kết nối đồng thời.
- Hai lần kiểm thử 100 sensor đều chỉ có 64 sensor AUTH thành công.
- Không ghi nhận reading bị mất trong hai lần kiểm thử có đối chiếu đầy đủ.
- CPU, RAM và thời gian thực thi INSERT chưa cho thấy dấu hiệu quá tải ở tải thực tế đã phục vụ.
- Giới hạn TCP thread pool là vấn đề cần ưu tiên trong Task B.

## 10. Kiểm thử lại sau khi sửa TCP pool

Các mục 1-9 ghi lại kết quả **trước khi sửa** và được giữ nguyên làm mốc so sánh. Mục này ghi kết quả trên nhánh `feature/server-hardening`.

### 10.1. Thay đổi

- Thay fixed thread pool 64 worker bằng pool co giãn, tối đa `TCP_MAX_CONNECTIONS` worker (mặc định 256).
- Không còn hàng đợi: khi đủ số kết nối tối đa, kết nối mới bị đóng ngay và server ghi log `Rejecting connection`, thay vì chờ tới khi hết hạn AUTH.
- Bổ sung `TcpServerCapacityTest` (4 test): 100 sensor AUTH đồng thời, từ chối kết nối vượt giới hạn, dùng lại chỗ trống sau khi phiên kết thúc và kiểm tra cấu hình không hợp lệ.

### 10.2. Cách chạy

- Ngày kiểm thử: 27/12/2026.
- Server và PostgreSQL 16 chạy trong Docker Compose (profile `full`), TCP port 9000, database mới; simulator chạy trên cùng máy.
- Máy chạy khác với mục 2: Acer Aspire A715-42G, AMD Ryzen 5 5500U (6 nhân / 12 luồng), RAM 16 GB.
- Nạp `deploy/seed-load-test.sql`, sau đó chạy khoảng 90 giây:

```powershell
mvn -q -pl simulator exec:java "-Dexec.args=--host localhost --sensors 100 --interval-ms 2000"
```

### 10.3. Kết quả

| Chỉ số | Trước khi sửa (100 sensor lần 2) | Sau khi sửa (100 sensor) |
|---|---:|---:|
| Thời gian chạy (s) | 300 | khoảng 90 |
| Sensor AUTH thành công | 64 | 100 |
| Sensor chưa AUTH thành công | 36 | 0 |
| AUTH timeout | 421 | 0 |
| Sent tại snapshot | 9595 | 4300 |
| ACK tại snapshot | 9595 | 4300 |
| Reading lưu trong DB | 9595 | 4302 |
| ERROR response tại snapshot | 0 | 0 |
| Đáp ứng đủ sensor yêu cầu | FAIL | PASS |

- PostgreSQL có 100 sensor ONLINE ở cả hai lần đếm, sau khoảng 35 giây và 75 giây.
- Mỗi sensor chỉ dùng một phiên, không có reconnect.
- Server log không có dòng `Rejecting connection`, WARN hoặc ERROR.
- Database có nhiều hơn snapshot 2 reading. Snapshot được lấy khoảng 0,3 giây trước khi dừng simulator, nên nhiều khả năng đây là các reading gửi sau snapshot.

### 10.4. Giới hạn của lần kiểm thử lại

- Thời gian chạy ngắn (khoảng 90 giây) và chỉ chạy một lần.
- Không đo lại CPU, RAM theo chuỗi thời gian và thời gian INSERT, nên không so sánh hiệu năng với mục 5.2 và 5.3.
- Chưa chạy tải thực tế gần hoặc vượt giới hạn 256 kết nối; hành vi từ chối kết nối mới được kiểm tra bằng test tự động với giới hạn nhỏ.

### 10.5. Kết luận

100 sensor: PASS. Điểm nghẽn 64 worker nêu ở mục 6 đã được xử lý. Các đề xuất ưu tiên 2 và 3 ở mục 8 không được đánh giá trong lần kiểm thử này.

## 11. Bằng chứng và lưu ý

Log và file CSV của các lần chạy ở mục 5 được lưu ngoài repository tại:

```text
%TEMP%\coldstorage-loadtest\
```

Các file:

- server-50.log
- simulator-50.log
- metrics-50.csv
- server-100.log
- simulator-100.log
- metrics-100.csv
- server-100-repeat.log
- simulator-100-repeat.log

Không commit log thô hoặc thông tin xác thực vào repository.

Kết quả kiểm thử phản ánh môi trường chạy local và không phải benchmark production.
