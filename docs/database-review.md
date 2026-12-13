# Rà soát database ViFarm

## Cách sử dụng hiện tại

- `infra/db/create-database.sql` drop và tạo lại database `vifarm`; chạy khi kết nối tới database `postgres`.
- `infra/db/reset-schema.sql` xóa và tạo lại schema `public` trong database hiện tại.
- Docker Compose chạy file reset schema khi volume PostgreSQL được khởi tạo lần đầu.
- Seed Manager và dữ liệu demo chỉ chạy trong profile `dev`.

Các script reset là thao tác phá hủy dữ liệu, chỉ dùng cho môi trường development. Tài khoản dùng để chạy `reset-schema.sql` cần sở hữu database/schema.

## Nội dung schema

Schema được chuyển từ file SQL do nhóm cung cấp và gồm các bảng, khóa, chỉ mục, trigger và view cho tài khoản, canh tác, dữ liệu đầu vào, rủi ro, quy tắc, đề xuất, ưu tiên, lập lịch, nguồn lực và truy vết.

Các điều kiện sau vẫn cần được kiểm tra trong service khi triển khai nghiệp vụ:

- Phiên bản ma trận thiệt hại phải thuộc cùng Farm với vụ trồng.
- Policy tính điểm phải thuộc cùng Farm với đề xuất.
- Lịch làm việc phải thuộc cùng Farm với Worker.
- Phê duyệt kế hoạch cần kiểm tra đồng thời nhân công, thiết bị, vật tư, nước, khung giờ và trạng thái đề xuất.

Foreign key/CHECK chưa thay thế các kiểm tra nghiệp vụ này. Cấu trúc bảng hiện có cũng chưa đồng nghĩa các tính năng tương ứng đã được triển khai.
