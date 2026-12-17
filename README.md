# ViFarm

ViFarm là hệ thống hỗ trợ Người quản lý theo dõi trang trại cà chua ngoài trời tại Lâm Đồng, đánh giá rủi ro từ dữ liệu canh tác và chuẩn bị công việc. Source hiện là **MVP đang phát triển**: đã có lát cắt đăng nhập, quan trắc và một số đánh giá rủi ro; luồng quy tắc → đề xuất → lập lịch → phê duyệt chưa hoàn chỉnh.

## Xem nhanh trạng thái hiện tại

| Phần | Đã có trong source | Còn thiếu hoặc cần kiểm chứng |
| --- | --- | --- |
| Web | Trang giới thiệu, đăng nhập Manager, Tổng quan, Rủi ro và Quan trắc; TanStack Query quản lý dữ liệu server, làm mới dữ liệu liên quan sau thao tác; màn Quan trắc kiểm tra dữ liệu mới mỗi 30 giây | Quy tắc, đề xuất, lập lịch và duyệt chưa có màn hoạt động; một số mục menu bị khóa |
| Tài khoản | Core quản lý phiên phía máy chủ; Web dùng cookie `HttpOnly`, CSRF token, không lưu thông tin xác thực trong `localStorage` và hủy phiên khi đăng xuất; HTTP Basic vẫn được hỗ trợ cho API/client tích hợp | Bật `VIFARM_SESSION_COOKIE_SECURE=true` khi triển khai qua HTTPS; chưa có kiểm thử trình duyệt end-to-end |
| Dữ liệu canh tác | API trang trại/lô/vụ/giai đoạn, nguồn IoT, quan trắc, kênh cảm biến, trạng thái nguồn và lỗi tiếp nhận | Cần tiếp tục kiểm chứng với thiết bị thật và triển khai MQTT/PostgreSQL |
| Thời tiết và rủi ro | Đồng bộ dự báo và đọc lịch sử Open-Meteo; đánh giá stress nhiệt, mối nguy bệnh và thiếu nước; API tổng hợp rủi ro | Ngưỡng, độ phủ và thông số đất cần tiếp tục đối chiếu báo cáo, nguồn khoa học và dữ liệu thực địa; thiếu hồ sơ đất có thể dùng giá trị tham chiếu mô phỏng |
| Ảnh lá | Endpoint nhận kết quả ảnh giả lập và endpoint chuyển ảnh đến AI Service; có `services/ai-service/src/serve.py` | Web không có luồng upload ảnh trong MVP; AI Service và tích hợp suy luận chưa được kiểm thử end-to-end ở đây |
| Demo | Seed Manager, trang trại, lô, vụ, nguồn và tài nguyên; simulator có kịch bản môi trường, bệnh và độ ẩm đất | Số liệu seed/kịch bản phục vụ phát triển và kiểm thử, không thay thế dữ liệu thực địa |

MVP dự kiến gồm năm màn: **Đăng nhập**, **Dữ liệu và rủi ro**, **Quy tắc**, **Đề xuất**, **Lập lịch và phê duyệt**. Đợt này chỉ dùng tài khoản Manager được cấp sẵn; không làm Mobile/Worker, đăng ký/khôi phục mật khẩu, upload ảnh trên Web, What-if, màn chỉnh AHP, tự động duyệt hay tự động tái lập lịch. Khi tới SAW, dùng bộ trọng số mặc định từ khảo sát chuyên gia; source hiện chưa seed bộ trọng số này.

## Chạy nhanh trên Windows

Cần Docker Desktop, Java 21, Maven, Node.js/npm. Từ `D:\DACN`:

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
docker compose -f infra/compose/docker-compose.yml up --build -d postgres core
```

Chạy thêm AI Service (không có thì core dùng kết quả giả):

```powershell
docker compose -f infra/compose/docker-compose.yml up --build -d ai
```

AI Service cần trọng số ở `services/ai-service/models/convnext_base/best_fp16.pt`, link tải trong [README AI](services/ai-service/README.md). Thiếu file thì AI trả kết quả giả, `modelVersion` có chữ `dev-fallback`.

Trên **volume PostgreSQL mới**, Docker chạy `infra/db/reset-schema.sql` khi tạo volume và backend profile `dev` nạp dữ liệu mẫu. Với volume đã có sẵn, áp dụng các migration còn thiếu theo thứ tự trước khi khởi động Core:

1. [2026-12-15-observation-ingest-issue.sql](infra/db/migrations/2026-12-15-observation-ingest-issue.sql)
2. [2026-12-17-soil-water-contract.sql](infra/db/migrations/2026-12-17-soil-water-contract.sql)

`ddl-auto: validate` chỉ kiểm tra schema, không tự tạo bảng hay chạy migration. Sao lưu DB trước khi thay đổi schema.

Mở terminal khác để chạy Web:

```powershell
Set-Location D:\DACN\apps\web
npm.cmd ci
npm.cmd run dev
```

Mở <http://127.0.0.1:5173/>. Trang đầu có nút **Đăng nhập**; tài khoản demo lấy từ `VIFARM_DEV_EMAIL` và `VIFARM_DEV_PASSWORD` trong `.env`. Nút **Đăng ký** hiện chưa khả dụng. Chỉ muốn xem giao diện thì chạy Web là đủ; muốn đăng nhập và xem dữ liệu thật cần PostgreSQL và core đang chạy.

- API health: <http://127.0.0.1:8080/api/health>
- Swagger: <http://127.0.0.1:8080/swagger-ui.html>
- OpenAPI JSON: <http://127.0.0.1:8080/v3/api-docs>

Nếu cổng `5432`, `8080` hoặc `5173` đang bận, xem `.env` và cấu hình Vite trước khi khởi động. Xem [hướng dẫn hạ tầng](infra/README.md) để kết nối pgAdmin hoặc reset DB development. **Reset xóa dữ liệu**; không cần reset để chỉ xem DB Docker.

## Phát dữ liệu IoT demo

Muốn chạy MQTT, đặt `VIFARM_MQTT_ENABLED=true` trong `.env`, rồi khởi động broker và core:

```powershell
docker compose -f infra/compose/docker-compose.yml --profile iot up --build -d
```

Cài thư viện Python từ `services/iot-gateway/requirements.txt`, đặt hai biến `VIFARM_DEV_EMAIL` và `VIFARM_DEV_PASSWORD` trong terminal chạy simulator, sau đó chạy từ thư mục gốc:

```powershell
python services/iot-gateway/simulator.py services/iot-gateway/scenarios/dev_heat_stress_72h.xlsx --shift-to-now
```

Simulator đọc Excel, chuẩn hóa đơn vị được hỗ trợ rồi gửi MQTT. `--shift-to-now` đưa mốc quan trắc mới nhất về hiện tại; `--interval-seconds 1` dùng khi muốn phát từng bản tin chậm hơn. Các workbook trong `services/iot-gateway/scenarios/` bao gồm kịch bản stress nhiệt, mối nguy bệnh và thiếu nước; không phải chờ 72 giờ khi demo.

## Cấu trúc chính

```text
apps/web/                  React + TypeScript + Vite, UI Manager
services/core-service/     Spring Boot, JPA, Modulith, Swagger
services/iot-gateway/      Excel → MQTT simulator và kịch bản
services/ai-service/       Train/evaluate model và FastAPI suy luận
infra/                     Docker Compose, PostgreSQL schema/migration, Mosquitto
docs/                      Phân tích và kế hoạch hiện thực MVP
report/                    Báo cáo LaTeX
```

Chi tiết phạm vi và API dự kiến: [MVP_IMPLEMENTATION_HANDOFF.md](docs/MVP_IMPLEMENTATION_HANDOFF.md). Cách biên dịch báo cáo: [report/README.md](report/README.md).

## Kiểm tra source

```powershell
mvn -f services/core-service/pom.xml test
Set-Location apps/web
npm.cmd run build
Set-Location D:\DACN
python -m unittest discover -s services\iot-gateway -p "test_*.py"
```

Kiểm tra gần nhất (17/12/2026): **26 test Core**, **8 test IoT**, Web lint/TypeScript/production build đều qua. Smoke test `python scripts/smoke_auth.py` với Core đang chạy và `.env` hợp lệ xác nhận đăng nhập session, API được bảo vệ, CSRF, logout và hủy phiên. Chưa có kiểm thử trình duyệt end-to-end cho toàn bộ Web → API → PostgreSQL → MQTT/AI. Báo cáo LaTeX tạo được PDF nhưng còn 6 trích dẫn chưa có mục tài liệu tham khảo; xem [README biên dịch báo cáo](report/README.md).

**Quy ước code:** tên biến, class, API, comment và log viết tiếng Anh; nội dung giao diện và tài liệu dự án có thể viết tiếng Việt. Java Checkstyle và script `scripts/lint-code-language.mjs` kiểm tra quy ước ký tự trong source.
