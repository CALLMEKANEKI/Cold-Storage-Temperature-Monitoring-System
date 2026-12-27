# Quy ước code, Git và cộng tác

> Áp dụng cho cả nhóm. Lead duyệt mọi thay đổi của file này.

## 1. Nguyên tắc chung

- `docs/PROTOCOL.md`, `docs/API.md`, `docs/DB_SCHEMA.md` là **hợp đồng** giữa các module. Code phải theo hợp đồng; không đoán, không tự đổi.
- Chỉ làm đúng phạm vi task được giao. Việc ngoài phạm vi: hỏi Lead.
- Nhỏ và thường xuyên: mỗi PR một task, tối đa vài trăm dòng thay đổi.

## 2. Java

| Mục | Quy ước |
|---|---|
| Phiên bản | Java 17 |
| Package gốc | `com.coldstorage.<module>` |
| Đặt tên | Class `PascalCase`, method/biến `camelCase`, hằng `UPPER_SNAKE_CASE` |
| Format | 4 dấu cách, không dùng tab, không `import *` (xem `.editorconfig`) |
| Thời gian | Dùng `java.time.Instant` (UTC), không dùng `Date`/`Calendar` |
| Số đo | `BigDecimal` khi lưu/đọc DB; không dùng `float` |
| Null | Không trả `null` cho collection; dùng danh sách rỗng. Dùng `Optional` cho giá trị có thể vắng khi trả về |
| Luồng | Mọi `Socket`/`Connection`/stream dùng try-with-resources. Không tự tạo `new Thread()`, dùng `ExecutorService` |

Gợi ý chia package trong `server/` (giúp BE và Lead ít đụng file nhau):

| Package | Phụ trách | Nội dung |
|---|---|---|
| `config` | Lead | Đọc biến môi trường |
| `tcp` | BE | `ServerSocket`, thread pool, phiên sensor |
| `protocol` | BE | Parse/validate message theo `PROTOCOL.md` |
| `alert` | BE | Alert engine |
| `repository` | BE | Truy cập DB (JDBC + HikariCP) |
| `api` | Lead | REST + WebSocket tự cài trên ServerSocket (không dùng Javalin) |
| `ws` | Lead | WebSocket |
| `auth` | Lead | JWT, BCrypt |

## 3. Dữ liệu và đặt tên

- JSON: `camelCase`. DB: `snake_case`. Enum viết hoa (`HIGH_TEMP`).
- Thời gian: ISO-8601 UTC có hậu tố `Z`.
- Nhiệt độ °C, độ ẩm %RH.

## 4. Cấu hình và bí mật

- Cấu hình qua biến môi trường (xem README). Không hard-code mật khẩu, token, cổng.
- **Không commit** file `.env`, mật khẩu thật hay khóa API. Chỉ commit `.env.example`.
- Token sensor trong `V2__seed_demo_data.sql` chỉ dùng demo local.

## 5. Log và xử lý lỗi

- Dùng SLF4J (`LoggerFactory.getLogger`), không dùng `System.out`/`printStackTrace`.
- Mức log: `ERROR` lỗi cần can thiệp; `WARN` bất thường nhưng xử lý được (message sai định dạng, sensor mất kết nối); `INFO` sự kiện vòng đời (khởi động, sensor kết nối/ngắt, cảnh báo sinh/hết); `DEBUG` chi tiết từng message.
- Không log token, mật khẩu. Không nuốt exception: hoặc xử lý, hoặc log kèm ngữ cảnh rồi ném tiếp.
- Mã lỗi giao thức và HTTP theo đúng bảng trong `PROTOCOL.md` và `API.md`.

## 6. Test

- JUnit 5. Logic (parser, validator, alert engine) bắt buộc có unit test.
- Tên test mô tả hành vi, ví dụ `rejectsTemperatureOutOfRange`.
- BE: 12 test vector trong `PROTOCOL.md` mục 10 phải có test tương ứng.
- Test không phụ thuộc thứ tự chạy và không phụ thuộc mạng ngoài.

## 7. Git

**Nhánh:** `feature/<module>-<mô-tả-ngắn>`, ví dụ `feature/server-tcp-skeleton`. Sửa lỗi: `fix/<module>-<mô-tả>`. `main` luôn build được.

**Commit message:** `<module>: <việc đã làm>`, tiếng Việt hoặc Anh đều được, thống nhất trong từng PR. Ví dụ: `server: thêm parser cho SENSOR_DATA`. Module: `server`, `simulator`, `web`, `docs`, `deploy`.

**Pull Request:**

1. Fork repo gốc, làm việc trên fork. Không push trực tiếp lên `main` của repo gốc.
2. Trước khi mở PR: cập nhật `main` từ upstream, rebase hoặc merge nhánh của bạn.
   ```bash
   git fetch upstream
   git checkout main && git merge --ff-only upstream/main
   git checkout feature/<tên-nhánh> && git rebase main
   ```
3. Mở PR về `main` của repo gốc, điền template, dán link PR vào task Notion, Status = Review.
4. Lead review trong 24 giờ. Sửa theo góp ý bằng commit mới trên cùng nhánh. **Chỉ Lead merge.**

## 8. Đổi giao thức, API hoặc schema

1. Báo trong nhóm trước khi sửa.
2. Tạo PR sửa file trong `docs/` (kèm code nếu cần), ghi rõ lý do. Giao thức/API: tăng số version và thêm dòng vào bảng lịch sử.
3. Database: **không sửa** `V1`/`V2`. Thêm migration mới `V3__<mô-tả>.sql`, `V4__...`.
4. Lead duyệt, merge, rồi báo cả nhóm; Lead cập nhật bản sao trong Notion.

## 9. Định nghĩa hoàn thành (Definition of Done)

- Build và chạy được.
- Có unit test nếu là logic.
- Đạt hết Acceptance criteria của task.
- Đã cập nhật tài liệu liên quan.
- Có link PR, Status = Review, Lead đã merge.
