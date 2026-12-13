# Môi trường và database

## Docker Compose

Từ thư mục gốc:

```powershell
Copy-Item .env.example .env
docker compose -f infra/compose/docker-compose.yml up --build -d
```

PostgreSQL chạy `db/reset-schema.sql` khi khởi tạo volume mới. Core Service dùng profile `dev` mặc định để tạo tài khoản Manager và dữ liệu mẫu. Lệnh `docker compose down` giữ volume; khởi động lại không chạy lại SQL init.

## pgAdmin

Các file SQL được tách theo hai kết nối PostgreSQL:

1. Kết nối tới database `postgres`, bật Auto-commit. Trong `db/create-database.sql`, chọn và chạy riêng câu `DROP DATABASE`, sau đó chọn và chạy riêng câu `CREATE DATABASE`. File này drop rồi tạo lại database `vifarm`.
2. Kết nối tới database `vifarm` bằng role sở hữu database, rồi chạy `db/reset-schema.sql`. File này xóa và tạo lại schema `public`.
3. Khởi động Core Service với profile `dev` để seed tài khoản và dữ liệu mẫu.

Không chạy hai câu lệnh tạo database cùng lúc trong một batch/transaction. Hai bước reset đều xóa dữ liệu. Dừng Core Service trước khi chạy; chỉ dùng trên database development.

## PostgreSQL cài riêng

Tạo `.env` ở thư mục gốc và cấu hình `POSTGRES_HOST`, `POSTGRES_PORT`, `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`. Nếu role quản trị khác role ứng dụng, cấu hình thêm `POSTGRES_ADMIN_USER` và `POSTGRES_ADMIN_PASSWORD`.

Chạy script reset từ thư mục gốc:

```powershell
powershell -ExecutionPolicy Bypass -File scripts/reset-db.ps1
```

Script yêu cầu xác nhận, drop/create database, áp dụng schema và chạy ứng dụng một lần để tạo seed dev. Cần `psql`, Java 21, Maven và quyền `CREATEDB` cho tài khoản quản trị. Có thể dùng `-Force` để bỏ qua xác nhận khi đã chủ động yêu cầu reset.

## Mosquitto

Broker MQTT là thành phần tùy chọn:

```powershell
docker compose -f infra/compose/docker-compose.yml --profile iot up -d mqtt
```
