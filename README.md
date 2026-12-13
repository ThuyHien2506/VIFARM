# ViFarm

ViFarm là hệ thống hỗ trợ Manager theo dõi dữ liệu canh tác, đánh giá rủi ro và lập kế hoạch công việc cho trang trại cà chua ngoài trời tại Lâm Đồng.

## MVP giai đoạn 1

MVP hướng đến Web desktop cho Manager, thiết kế khoảng 1440 px, gồm năm màn hình:

1. **Đăng nhập:** email và mật khẩu; dùng tài khoản Manager được cấp sẵn.
2. **Dữ liệu và rủi ro:** chọn trang trại, lô, vụ trồng, giai đoạn và thời điểm; xem dữ liệu IoT, dự báo Open-Meteo, kết quả ảnh gửi qua API, H/I/R và dữ liệu dùng để đánh giá.
3. **Quy tắc:** xem, tạo, sửa và đánh giá lại quy tắc trong bộ điều kiện được hỗ trợ.
4. **Đề xuất:** lọc công việc theo lô/trạng thái, xem nguồn sinh, mức rủi ro, hạn và điểm SAW theo bốn tiêu chí.
5. **Lập lịch và phê duyệt:** xem lịch, nhân công, thiết bị, vật tư, khoảng thời gian phun; tạo phương án, xem việc chưa xếp và lý do, rồi phê duyệt kế hoạch.

Không thuộc giai đoạn này: giao diện Mobile/Worker, upload ảnh trên Web, đăng ký/khôi phục mật khẩu, What-if, AHP, tự động phê duyệt và tái lập lịch tự động. Ảnh và dữ liệu IoT có thể được giả lập qua API/Postman. Dữ liệu thiếu phải được thể hiện rõ, không thay bằng giá trị 0.

## Cấu trúc source

```text
ViFarm/
├── apps/
│   └── web/
├── services/
│   └── core-service/
│       ├── config/checkstyle/
│       ├── src/
│       │   ├── main/
│       │   │   ├── java/vn/vifarm/core/
│       │   │   │   ├── auth/
│       │   │   │   └── farm/
│       │   │   └── resources/
│       │   │       ├── application.yml
│       │   │       └── db/dev/seed.sql
│       │   └── test/
│       ├── Dockerfile
│       └── pom.xml
├── infra/
│   ├── compose/
│   ├── db/
│   └── mosquitto/
├── scripts/
├── docs/
├── report/
├── .env.example
└── README.md
```

| Thành phần | Chức năng |
|---|---|
| `apps/web` | Ứng dụng React; hiện giữ nền để tích hợp thiết kế Figma. |
| `services/core-service` | REST API Spring Boot; hiện có các module `auth` và `farm`. |
| `infra` | Cấu hình Docker Compose, database và MQTT tùy chọn. |
| `scripts` | Script khởi tạo database và kiểm tra API. |
| `docs`, `report` | Ghi chú thiết kế và báo cáo LaTeX. |

## Trạng thái hiện thực

Tỷ lệ dưới đây là ước lượng theo mức hoàn thành các luồng MVP trên source hiện tại, không phải kết quả nghiệm thu.

| Luồng | Tiến độ | Hiện trạng |
|---|---:|---|
| Đăng nhập Manager | 20% | Backend có HTTP Basic và seed tài khoản dev; chưa có màn hình Web. |
| Dữ liệu và rủi ro | 10% | Có API nền cho trang trại, khu vực và vụ trồng; chưa có dữ liệu đầu vào, tính rủi ro hoặc UI. |
| Quy tắc | 0% | Chưa hiện thực. |
| Đề xuất và SAW | 0% | Chưa hiện thực. |
| Lập lịch và phê duyệt | 0% | Chưa hiện thực. |
| Web desktop | 5% | Có nền React/Vite và trang giữ chỗ. |
| Database và môi trường dev | 70% | Có schema SQL, reset script và dữ liệu mẫu cơ bản; chưa có API cho toàn bộ bảng/nghiệp vụ. |

## Công nghệ

- **Web:** React, TypeScript, Vite.
- **Backend:** Java 21, Spring Boot, Spring Security, Spring Data JPA, Spring Modulith, Swagger/OpenAPI.
- **Database:** PostgreSQL; schema được quản lý bằng SQL script, Hibernate chỉ kiểm tra schema (`validate`).
- **Local environment:** Docker Compose.

## Khởi động bằng Docker Compose

Cần Docker Desktop có Docker Compose. Từ thư mục gốc:

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
docker compose -f infra/compose/docker-compose.yml up --build -d
```

Trên volume PostgreSQL mới, Docker chạy `infra/db/reset-schema.sql` một lần. Core Service dùng profile `dev` mặc định, tạo Manager mẫu và dữ liệu demo khi thông tin `VIFARM_DEV_EMAIL`/`VIFARM_DEV_PASSWORD` có trong `.env`.

### Kết nối database Docker bằng pgAdmin

pgAdmin không tự hiển thị database trong Docker. Tạo một kết nối server mới trong pgAdmin, không dùng nhầm kết nối PostgreSQL cài sẵn trên máy:

| Trường trong pgAdmin | Giá trị |
|---|---|
| Name | `ViFarm Docker` |
| Host name/address | `127.0.0.1` |
| Port | Giá trị `POSTGRES_PORT` trong `.env` (mặc định `5432`) |
| Maintenance database | Giá trị `POSTGRES_DB` trong `.env` (mặc định `vifarm`) |
| Username | Giá trị `POSTGRES_USER` trong `.env` |
| Password | Giá trị `POSTGRES_PASSWORD` trong `.env` |

Sau khi kết nối, mở `Databases → vifarm → Query Tool` để xem hoặc truy vấn dữ liệu. Nếu dùng Docker Compose, không cần chạy thủ công các lệnh tạo/reset database bên dưới.

- Health: <http://127.0.0.1:8080/api/health>
- Swagger UI: <http://127.0.0.1:8080/swagger-ui.html>
- OpenAPI JSON: <http://127.0.0.1:8080/v3/api-docs>

Để chạy Web trong terminal riêng:

```powershell
Set-Location apps/web
npm ci
npm run dev
```

## Khởi tạo hoặc reset database

> **Cảnh báo:** các cách reset dưới đây xóa toàn bộ dữ liệu database/schema mục tiêu. Chỉ dùng cho development.

### Khởi tạo hoặc reset thủ công bằng pgAdmin

Chỉ dùng cách này khi không khởi tạo database bằng Docker Compose. Không chạy các bước reset nếu chỉ muốn kết nối pgAdmin để xem database Docker.

1. Dừng Core Service. Mở Query Tool kết nối tới database `postgres`, bật Auto-commit. Trong [create-database.sql](infra/db/create-database.sql), chọn và chạy riêng câu `DROP DATABASE`, sau đó chọn và chạy riêng câu `CREATE DATABASE`. Sửa tên database/owner nếu `.env` không dùng `vifarm`.
2. Mở kết nối mới tới database `vifarm` bằng role sở hữu database, rồi chạy [reset-schema.sql](infra/db/reset-schema.sql). File này xóa và tạo lại schema `public`.
3. Khởi động Core Service với profile `dev` để tạo Manager và dữ liệu mẫu.

Không chạy hai câu lệnh tạo database cùng lúc trong một batch/transaction: PostgreSQL không cho `DROP DATABASE` hoặc `CREATE DATABASE` chạy trong transaction block. PostgreSQL cũng không tự chuyển kết nối sang database vừa tạo, nên bước tạo database và bước tạo schema cần chạy ở hai kết nối riêng.

### Dùng PowerShell

Tạo `.env`, bảo đảm PostgreSQL đang chạy, sau đó chạy từ thư mục gốc:

```powershell
powershell -ExecutionPolicy Bypass -File scripts/reset-db.ps1
```

Script yêu cầu xác nhận trước khi xóa database. Dùng `-Force` chỉ khi chủ động bỏ qua xác nhận. Cần `psql`, Java 21 và Maven trong `PATH`; role quản trị cần quyền `CREATEDB`.

Seed dev gồm một Manager, trang trại, khu vực, vụ cà chua, nguồn giả lập và ba quan trắc mẫu. Giá trị quan trắc chỉ phục vụ kiểm thử, không phải khuyến nghị nông học.

## Kiểm tra

```powershell
mvn -f services/core-service/pom.xml verify
```

```powershell
Set-Location apps/web
npm ci
npm run build
```

## Quy ước code

> **Code language rule:** Source-code identifiers, comments, log messages, API field names, and technical documentation in code MUST be written in English. User-facing text and the project report may be written in Vietnamese.

Checkstyle tự động kiểm tra mã Java (bao gồm mã test) không chứa ký tự ngoài ASCII. Quy tắc này hỗ trợ giữ mã nguồn bằng tiếng Anh, không phải công cụ nhận diện ngôn ngữ; nội dung tiếng Việt dành cho giao diện hoặc báo cáo. `mvn verify` chạy kiểm tra này cùng test và build.

## Báo cáo LaTeX

Xem [report/README.md](report/README.md) để cài công cụ và biên dịch báo cáo.
