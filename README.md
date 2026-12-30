# Cold Storage Temperature Monitoring System

Đồ án môn **Lập Trình Mạng**: hệ thống giám sát nhiệt độ kho lạnh bằng Java.
Các cảm biến giả lập gửi nhiệt độ và độ ẩm qua **TCP** về server; server lưu **PostgreSQL**, sinh cảnh báo (vượt ngưỡng, dữ liệu bất thường, mất tín hiệu) và đẩy realtime tới **Desktop Client JavaFX** qua **WebSocket**.

```
Sensor Simulator --TCP:9000--> Server --> PostgreSQL
                                 |
                                 +-- REST + WebSocket :8080 --> Desktop Client (JavaFX)
```

Sơ đồ chi tiết và sequence diagram: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md). Kịch bản demo: [`docs/DEMO.md`](docs/DEMO.md).

## Cấu trúc repo

```
docs/        Đặc tả (nguồn chuẩn), kiến trúc, kịch bản demo, hướng dẫn kiểm thử
server/      TCP server, alert engine, REST/WebSocket, Flyway migration
simulator/   Giả lập n cảm biến (TCP client), có lệnh gây lỗi để demo
client/      Desktop client JavaFX 21 (JDK 17): REST + WebSocket theo docs/API.md
deploy/      docker-compose.yml (profile full = cả stack), .env.example
```

## Yêu cầu cài đặt

- JDK 17
- Maven 3.9+
- Docker Desktop (Docker Compose v2)
- Git

## Chạy nhanh toàn bộ hệ thống

**1. Lấy mã nguồn**

Fork repo trên GitHub, rồi clone vào thư mục có tên tự đặt (tên repo gốc kết thúc bằng dấu chấm, trên Windows thư mục như vậy dễ lỗi):

```bash
git clone https://github.com/<tên-github-của-bạn>/Cold-Storage-Temperature-Monitoring-System..git cold-storage
cd cold-storage
git remote add upstream https://github.com/CALLMEKANEKI/Cold-Storage-Temperature-Monitoring-System..git
```

**2. Chạy PostgreSQL và server bằng Docker**

```bash
cd deploy
cp .env.example .env          # PowerShell: Copy-Item .env.example .env
docker compose --profile full up -d --build
docker compose ps             # postgres phải ở trạng thái "healthy"
docker compose logs -f server # chờ dòng báo server đã lắng nghe TCP 9000 và HTTP 8080
```

Server tự chạy migration, tạo tài khoản admin từ `ADMIN_USERNAME` / `ADMIN_PASSWORD` trong `deploy/.env` khi bảng `users` trống. Nếu cổng 5432 đã bị chiếm, đổi `POSTGRES_PORT` trong `deploy/.env`. Dừng và xóa dữ liệu (để tạo lại tài khoản mặc định): `docker compose --profile full down -v`.

Chỉ chạy PostgreSQL (server chạy bằng Maven trên máy): `docker compose up -d` (không có `--profile full`), rồi `mvn -q -pl server exec:java` với các biến môi trường ở bảng bên dưới.

**3. Build**

```bash
mvn -q verify                  # ở thư mục gốc repo
```

Một số integration test dùng Testcontainers và cần Docker đang chạy; khi không có Docker, các test đó được bỏ qua.

**4. Chạy Simulator**

```bash
mvn -q -pl simulator exec:java "-Dexec.args=--host localhost --sensors 5"
```

Gõ `list` trong console Simulator để xem trạng thái. Danh sách lệnh gây lỗi và tùy chọn: [`simulator/README.md`](simulator/README.md).

**5. Chạy Desktop Client**

```bash
mvn -q -pl client javafx:run
```

Ở màn đăng nhập, nhập địa chỉ server (`localhost:8080` hoặc `<IP máy server>:8080`), **bỏ tick "Dùng dữ liệu giả"**, đăng nhập bằng tài khoản trong `deploy/.env`. Tick "Dùng dữ liệu giả" chạy client độc lập, không cần server (dùng JSON mẫu trong `client/src/main/resources/fake/`).

Client có 5 màn: Tổng quan, Chi tiết cảm biến (biểu đồ realtime), Lịch sử số đo (lọc, xuất CSV), Cảnh báo (xác nhận ACK), Cấu hình ngưỡng. Chỉ `ADMIN` được sửa ngưỡng và ACK; `VIEWER` chỉ xem.

## Cổng và biến môi trường

Server đọc cấu hình từ **biến môi trường** (không tự đọc file `.env`). Docker Compose truyền sẵn các biến này. Khi chạy trong IDE, thêm các dòng `KEY=VALUE` trong `deploy/.env` vào Environment variables của Run Configuration.

| Biến | Mặc định | Ý nghĩa |
|---|---|---|
| `TCP_PORT` | `9000` | Cổng TCP cho sensor |
| `HTTP_PORT` | `8080` | Cổng REST và WebSocket |
| `TCP_MAX_CONNECTIONS` | `256` | Số kết nối sensor đồng thời tối đa (mỗi sensor giữ một kết nối); vượt mức này kết nối mới bị đóng ngay và ghi log |
| `POSTGRES_HOST` | `localhost` | Host PostgreSQL |
| `POSTGRES_PORT` | `5432` | Cổng PostgreSQL |
| `POSTGRES_DB` | `coldstorage` | Tên database |
| `POSTGRES_USER` | `coldstorage` | User database |
| `POSTGRES_PASSWORD` | (bắt buộc) | Mật khẩu database |
| `ADMIN_USERNAME`, `ADMIN_PASSWORD` | xem `.env.example` | Bắt buộc khi bảng `users` trống; mật khẩu lưu dưới dạng BCrypt hash |
| `VIEWER_USERNAME`, `VIEWER_PASSWORD` | xem `.env.example` | Tài khoản viewer tùy chọn; phải cung cấp đồng thời cả hai biến |
| `JWT_SECRET` | (bắt buộc) | Khóa ký JWT HS256, tối thiểu 32 byte; token hết hạn sau 8 giờ |
| `HUMIDITY_MAX`, `HUMIDITY_MIN` | `85`, `30` | Ngưỡng độ ẩm (%) sinh `HUMIDITY_HIGH`, `HUMIDITY_LOW`; dùng chung cho mọi sensor |
| `DOOR_OPEN_LIMIT_SECONDS` | `60` | Cửa mở liên tục từ số giây này thì sinh `DOOR_OPEN` |
| `TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID` | (trống = tắt) | Bật gửi cảnh báo mới sang Telegram khi đặt cả hai biến |
| `TELEGRAM_MIN_SEVERITY` | `WARNING` | `WARNING` gửi mọi cảnh báo mới, `CRITICAL` chỉ gửi mức CRITICAL |

## Cảnh báo Telegram (tùy chọn)

Mặc định tắt. Khi bật, mỗi cảnh báo **mới** (`alert.raised`, mọi loại) được gửi thêm một tin nhắn vào một chat Telegram. Việc gửi chạy nền và có giới hạn hàng đợi, nên Telegram chậm hoặc lỗi không ảnh hưởng việc nhận số đo và sinh cảnh báo. Cảnh báo tự RESOLVED hoặc được ACK không gửi tin nhắn.

1. Trong Telegram, nhắn `@BotFather`, lệnh `/newbot`, làm theo hướng dẫn để lấy **bot token** (dạng `123456:ABC...`).
2. Mở chat với bot vừa tạo (hoặc thêm bot vào nhóm) và gửi một tin nhắn bất kỳ.
3. Lấy **chat id**: mở `https://api.telegram.org/bot<TOKEN>/getUpdates` trên trình duyệt, tìm `"chat":{"id":...}` (nhóm thường có id âm).
4. Điền `TELEGRAM_BOT_TOKEN` và `TELEGRAM_CHAT_ID` vào `deploy/.env` (file này không được commit), rồi chạy lại server: `docker compose --profile full up -d`.
5. Kiểm tra: `heat 1 8 120` ở Simulator, sau khoảng 4 giây chat nhận tin nhắn `HIGH_TEMP`. Log server có dòng "Telegram notification sent for alert ...".

Token không được ghi vào log. Nếu gửi lỗi, log chỉ ghi mã lỗi HTTP hoặc loại lỗi mạng. Không đưa token vào chat hay ảnh chụp màn hình.

## Chạy demo trên nhiều máy

- Máy server: lấy địa chỉ IP (`ipconfig`), mở tường lửa cổng **9000** (sensor) và **8080** (client). Server lắng nghe trên mọi interface mạng.
- Máy chạy Simulator: dùng `--host <IP máy server>`. Nếu chạy Simulator trên nhiều máy, dùng `--start` khác nhau (hai Simulator dùng chung một `sensorId` sẽ đá nhau).
- Máy chạy client: nhập `<IP máy server>:8080` ở màn đăng nhập.
- Đồng bộ đồng hồ các máy trước khi demo (Windows: Settings > Time & language > Sync now), vì server kiểm tra thời gian của từng số đo.
- Kiểm tra log server để xác nhận `sensorId` và địa chỉ remote sau khi AUTH thành công.

Kịch bản demo đầy đủ: [`docs/DEMO.md`](docs/DEMO.md).

## Tài liệu

Đặc tả chuẩn (đã chốt v1.0). Muốn đổi giao thức, API hoặc schema phải tạo PR sửa file tương ứng trong `docs/` và báo cả nhóm.

- [`docs/PROTOCOL.md`](docs/PROTOCOL.md): giao thức TCP sensor ↔ server
- [`docs/API.md`](docs/API.md): REST + WebSocket cho client
- [`docs/DB_SCHEMA.md`](docs/DB_SCHEMA.md): thiết kế DB (migration Flyway ở `server/src/main/resources/db/migration/`)
- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md): kiến trúc và sequence diagram
- [`docs/TESTING.md`](docs/TESTING.md): lệnh chạy từng nhóm test của server
- [`docs/DEMO.md`](docs/DEMO.md): kịch bản demo
- [`docs/CONVENTIONS.md`](docs/CONVENTIONS.md): quy ước code và Git

## Quy trình làm việc

1. Nhận task trong Notion (chỉ nhận task có tên mình ở Assignee).
2. Tạo nhánh từ `main` mới nhất: `feature/<module>-<mô-tả>`.
3. Code, test, commit nhỏ.
4. Push lên **fork** của bạn, mở Pull Request về `main` của repo gốc, điền PR template.
5. Dán link PR vào task, đổi Status sang **Review**. Chỉ Lead merge.

Quy ước chi tiết: [`docs/CONVENTIONS.md`](docs/CONVENTIONS.md).
