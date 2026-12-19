## Task
Link task trong Notion:

## Mô tả thay đổi
<!-- Làm gì, vì sao. Ngắn gọn. -->

## Cách kiểm tra
<!-- Lệnh chạy / các bước để Lead tự kiểm tra lại -->

## Checklist
- [ ] Code build được (`mvn -q verify` ở thư mục gốc, nếu có đụng tới Java)
- [ ] Có unit test cho phần logic mới (nếu là logic)
- [ ] Đạt hết Acceptance criteria của task
- [ ] Không đổi giao thức/API/schema; nếu có đổi thì đã sửa file trong `docs/` trong cùng PR (DB: thêm migration `V3__...`, không sửa V1/V2)
- [ ] Không commit bí mật (mật khẩu, token, file `.env`)
- [ ] Đã cập nhật tài liệu liên quan (nếu cần)
