# ViFarm

ViFarm là hệ thống hỗ trợ Người quản lý theo dõi trang trại cà chua ngoài trời tại Lâm Đồng, đánh giá rủi ro từ dữ liệu canh tác và chuẩn bị công việc. Source hiện là **MVP đang phát triển**, chưa hoàn thành luồng quy tắc → đề xuất → lập lịch → phê duyệt.

## Xem nhanh trạng thái hiện tại

| Phần | Đã có trong source | Còn thiếu hoặc cần kiểm chứng |
| --- | --- | --- |
| Web | Trang giới thiệu, đăng nhập Manager, khung điều hướng, màn Tổng quan, Rủi ro và Dữ liệu quan trắc/thời tiết/ảnh | Quy tắc, đề xuất, lập lịch và duyệt chưa có màn hoạt động; một số mục menu bị khóa |
| Tài khoản | Spring Security HTTP Basic, `GET /api/auth/me`, seed Manager trong profile `dev` | Web đang lưu Basic Authorization trong `localStorage`, chỉ phù hợp demo nội bộ; cần đổi sang phiên an toàn trước khi triển khai thật |
| Dữ liệu canh tác | API trang trại/lô/vụ/giai đoạn, nguồn IoT, quan trắc, trạng thái nguồn và lỗi tiếp nhận | Chưa kiểm thử đầy đủ thiết bị/MQTT/PostgreSQL trong môi trường triển khai |
| Thời tiết và rủi ro | Đồng bộ và đọc dự báo Open-Meteo; đánh giá stress nhiệt và một số mối nguy bệnh, API tổng hợp rủi ro | Công thức/độ phủ và kết quả bệnh cần đối chiếu tiếp với báo cáo và dữ liệu thực địa |
| Ảnh lá | Endpoint nhận kết quả ảnh giả lập và endpoint chuyển ảnh đến AI Service; có `services/ai-service/src/serve.py` | Web không có luồng upload ảnh trong MVP; AI Service và tích hợp suy luận chưa được kiểm thử end-to-end ở đây |
| Demo | Seed Manager, trang trại, ba lô, vụ, nguồn, tài nguyên và một số quan trắc/đánh giá mẫu; Excel IoT có các kịch bản 72 giờ | Số liệu seed dùng để xem giao diện, không phải kết quả đánh giá được tính lại từ quan trắc |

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

Trên **volume PostgreSQL mới**, Docker chạy `infra/db/reset-schema.sql` khi tạo volume và backend profile `dev` nạp dữ liệu mẫu. Nếu volume đã tồn tại từ trước lúc thêm bảng `observation_ingest_issue`, áp dụng [migration](infra/db/migrations/2026-12-15-observation-ingest-issue.sql) lên DB hiện có trước khi khởi động core; `ddl-auto: validate` sẽ không tự tạo bảng.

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

Simulator đọc Excel, chuẩn hóa đơn vị được hỗ trợ rồi gửi MQTT. `--shift-to-now` đưa mốc quan trắc mới nhất về hiện tại; `--interval-seconds 1` dùng khi muốn phát từng bản tin chậm hơn. Các file `dev_heat_stress_safe_72h.xlsx`, `dev_heat_stress_cold_72h.xlsx` và `dev_heat_stress_insufficient.xlsx` dành cho ca đối chứng. Không phải chờ 72 giờ khi demo.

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
```

Ở lần kiểm tra gần nhất, **14 test backend qua** và Web build qua; Biome còn một cảnh báo `noDescendingSpecificity` trong `src/style.css`. Các lệnh này kiểm tra code/build, chưa thay thế kiểm thử trực tiếp luồng Web → API → PostgreSQL → MQTT/AI.

**Quy ước code:** tên biến, class, API, comment và log viết tiếng Anh; nội dung giao diện và tài liệu dự án có thể viết tiếng Việt. Java Checkstyle và script `scripts/lint-code-language.mjs` kiểm tra quy ước ký tự trong source.
