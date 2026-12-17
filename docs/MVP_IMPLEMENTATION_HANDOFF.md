# ViFarm MVP giai đoạn 1 — bản phân tích để rà soát trước khi hiện thực

**Ngày đối chiếu source:** 15/12/2026. **Trạng thái tài liệu:** đề xuất triển khai, không phải xác nhận mọi API bên dưới đã tồn tại. Tên code, tên trường JSON và tên file dùng tiếng Anh; nhãn giao diện dùng tiếng Việt.

## 1. Phạm vi đã thống nhất

Web desktop cho Manager, khoảng 1440 px, gồm năm màn hình: Đăng nhập; Dữ liệu và rủi ro; Quy tắc; Đề xuất; Lập lịch và phê duyệt. Người quản lý dùng tài khoản được cấp sẵn. Ảnh do công nhân gửi từ Mobile trong hệ thống hoàn chỉnh; trong MVP Web hiện tại, **chỉ giả lập việc gửi kết quả ảnh qua Swagger/Postman hoặc hợp đồng AI Service của Khánh**. Web không có chức năng upload ảnh ở giai đoạn này. IoT có thể giả lập qua Excel → simulator → MQTT. Không làm Mobile/Worker, đăng ký/khôi phục mật khẩu, What-if, màn hình chỉnh AHP, tự động phê duyệt hoặc tái lập lịch tự động. SAW dùng bộ trọng số AHP mặc định từ khảo sát chuyên gia đã được duyệt, giữ nguyên phiên bản và nguồn gốc bộ số.

**Đường đi demo mong muốn:** đăng nhập → chọn trang trại/lô/vụ → xem dữ liệu IoT, thời tiết, ảnh giả lập và rủi ro → xem/sửa quy tắc → đánh giá lại → xem đề xuất và điểm SAW → tạo phương án lịch → xem việc không xếp được và lý do → phê duyệt. Dữ liệu thiếu phải hiện là “Chưa đủ dữ liệu” kèm lý do, không đổi thành 0.

## 2. Kiểm kê source hiện tại

| Phần | Đã có | Còn thiếu để thành tính năng MVP |
| --- | --- | --- |
| Nền backend | Spring Boot, JPA, PostgreSQL, Spring Modulith, Swagger; `ddl-auto: validate` | API nghiệp vụ rủi ro, quy tắc, đề xuất, lịch; kiểm thử tích hợp DB/MQTT |
| Đăng nhập | Spring Security HTTP Basic, chỉ Manager; seed tài khoản dev | Luồng đăng nhập/đăng xuất Web, trạng thái phiên và xử lý lỗi 401/403 |
| Trang trại/lô/vụ | API tạo và danh sách; seed mẫu | Chọn ngữ cảnh thống nhất trên Web; xác nhận giai đoạn sinh trưởng theo thời điểm |
| Quan trắc IoT | Excel simulator chuẩn hóa ba metric; MQTT ingest, kiểm tra, lưu `observation`; API tra cứu; bảng lỗi tiếp nhận và API trạng thái nguồn | Lịch sử demo đủ dài, thử end-to-end thật với PostgreSQL/MQTT, xử lý metadata cảm biến theo thiết kế thiếu nước |
| Thời tiết | Bảng `forecast` trong schema | Client Open-Meteo ở backend, lưu phiên dự báo, API tra cứu, kiểm tra thiếu/quá hạn |
| Ảnh/AI | Bảng `leaf_image` trong schema và mô tả trong báo cáo | Hợp đồng nhận kết quả ảnh giả lập, ánh xạ kết quả AI của Khánh, API tra cứu; không xây upload Web |
| Rủi ro | Bảng `hazard_assessment`, mô hình trong báo cáo | Bộ tính cho mối nguy chọn làm MVP, bằng chứng đầu vào, trạng thái thiếu dữ liệu, API đánh giá/tra cứu |
| Quy tắc/đề xuất | Bảng rule/version/evaluation/proposal đã thiết kế | Service, API, validation, versioning, chống sinh trùng, SAW bốn tiêu chí |
| Lập lịch | Bảng nguồn lực, run, plan, assignment đã thiết kế | Seed nguồn lực, thuật toán khả thi, giải thích việc chưa xếp, phê duyệt giao dịch |
| Frontend | Vite + React + TypeScript, `main.tsx` màn hình chào, CSS và locale Việt | Chưa có router, API client, màn hình, form và component nghiệp vụ |

**Lưu ý:** DB có bảng không có nghĩa tính năng đã hoạt động. `reset-schema.sql` chỉ áp dụng khi tạo DB mới. DB cũ cần chạy các file trong `infra/db/migrations` trước khi backend kiểm tra schema. Không xóa schema nền chỉ vì tính năng chưa code.

## 3. Các quyết định cần bạn và người thiết kế kiểm tra

1. **Mối nguy đầu tiên:** đề xuất làm *stress nhiệt* để nối được dữ liệu nhiệt độ → H/I/R → rule → task. Báo cáo dùng cửa sổ 72 giờ, độ phủ chuỗi, mức phơi nhiễm nóng/lạnh, chuẩn hóa H và `R = H × I`. Một quan trắc hiện tại không đủ để kết luận. Seed chuỗi lịch sử 72 giờ cho demo; simulator gửi thêm bản tin thời gian thực và cho phép chạy nhanh kịch bản, không bắt chờ 72 giờ. Chỉ chuyển sang thiếu nước khi bổ sung được độ sâu/khoảng tầng và thông số đất; schema/Excel hiện chỉ có `soil_moisture`, chưa đủ để khẳng định đúng FAO-56 như báo cáo.
2. **Ranh giới ảnh/AI:** bản tin giả lập nên có `cycleId`, `zoneId`, thời điểm chụp, nhãn, điểm tin cậy, phiên bản mô hình, trạng thái. Hợp đồng cuối phải đối chiếu với branch AI Service của Khánh; đừng tự chốt tên lớp/định dạng xác suất rồi buộc Khánh sửa theo.
3. **Quy tắc giai đoạn 1:** dùng tập điều kiện có cấu trúc mà backend hỗ trợ (`hazardType`, `riskLevel` hoặc ngưỡng H/I/R, growth stage, phạm vi lô), AND ở cấp luật. Không nhận biểu thức tự do/code JavaScript từ UI. Cần chốt các điều kiện chính xác trước khi làm form.
4. **Đề xuất và lập lịch:** người quản lý chỉnh bản nháp đề xuất trước khi lập lịch; phê duyệt một phiên bản phương án. Cần chốt thao tác được sửa, số công nhân/thiết bị/vật tư demo, khoảng thời gian phun, và có cho phép phê duyệt khi còn việc chưa xếp hay không.
5. **Figma:** link ViFarm đã được cung cấp trước đó. Tài liệu này phân chia màn hình theo nghiệp vụ và API; kích thước, thứ tự panel, tên component trình bày và trạng thái popup cuối cùng cần đối chiếu Figma trước khi code UI chi tiết. Giữ nền Web hiện có, chưa dựng giao diện bằng giả định.

Nếu một lựa chọn trong mục này khác báo cáo, sửa lại thiết kế/báo cáo hoặc thống nhất phạm vi MVP rồi mới code phần đó; không lặng lẽ thay đổi công thức, tên mối nguy hay luồng phê duyệt.

## 4. Kiến trúc và thứ tự luồng dữ liệu

```text
Excel → IoT simulator → MQTT broker → telemetry ingest → observation / ingest issue
Open-Meteo → weather adapter → forecast
Swagger/Postman (sau này Mobile/AI Service) → image result adapter → leaf_image
observation + forecast + image + crop stage → risk assessment (H, I, R + evidence)
risk assessment + active rule version → rule evaluation → task proposal
proposal + priority policy → SAW score → schedule run → draft plan → Manager approval
```

- Chuẩn hóa đơn vị ở gateway/adapter, backend vẫn kiểm tra đơn vị chuẩn, miền giá trị, nguồn, lô, thời điểm và idempotency. Thiết bị thật sau này chỉ cần gửi qua adapter tương ứng, không phụ thuộc file Excel.
- Mỗi lần đánh giá lưu `asOf`, cửa sổ, phiên bản cấu hình, ID bằng chứng và trạng thái. Bản ghi rủi ro không đủ dữ liệu không được tạo đề xuất như một rủi ro bằng 0.
- Ảnh chỉ bổ sung bằng chứng cho các bệnh được báo cáo cho phép; *stress nhiệt* không cần ảnh. Do đó nhánh demo đầu tiên vẫn chạy được trước khi merge AI Service.
- Dự báo có `issuedAt` và `validAt`; không dùng dữ liệu dự báo tương lai như quan trắc đã xảy ra. Thời gian từ API/DB dùng ISO 8601 có offset hoặc UTC, Web hiển thị theo timezone trang trại.
- Ingest issue chỉ giữ mã lỗi và định danh đọc được. Lỗi DB/kết nối là lỗi vận hành, không gán thành bản tin cảm biến sai. Bản tin không đọc được `sourceId` không thể gộp vào trạng thái của một nguồn đã đăng ký; xem qua log hoặc truy vấn kỹ thuật.

## 5. Hợp đồng API — hiện có và dự kiến

### 5.1 API hiện đã có trong source

| API | Ý nghĩa và dữ liệu chính |
| --- | --- |
| `GET /api/health` | Health đơn giản, công khai |
| `GET /api/farms` | Danh sách trang trại của Manager: `id,name,location,timezone,status` |
| `POST /api/farms` | Tạo trang trại; ngoài luồng demo chính |
| `GET /api/farms/{farmId}/zones` | Danh sách lô: `id,name,area,status` |
| `POST /api/farms/{farmId}/zones` | Tạo lô; ngoài luồng demo chính |
| `GET /api/zones/{zoneId}/cycles` | Danh sách vụ: `id,cultivar,plantingDate,currentStage,status` |
| `POST /api/zones/{zoneId}/cycles` | Tạo vụ; ngoài luồng demo chính |
| `GET /api/farms/{farmId}/sources` | Nguồn dữ liệu: `id,name,sourceType,status` |
| `GET /api/farms/{farmId}/sources/status` | Theo nguồn: lần quan trắc hợp lệ gần nhất, lần nhận hợp lệ gần nhất, số hợp lệ/lỗi 24 giờ, lỗi gần nhất |
| `GET /api/zones/{zoneId}/observations?metric=&from=&to=` | Tối đa 200 bản ghi, mới nhất trước; `observedAt`, `receivedAt`, `qualityStatus` |

HTTP Basic hiện dùng email/mật khẩu Manager cho các `/api/**` trừ health. Swagger ở `/swagger-ui.html`. API nguồn chỉ trả nguồn thuộc trang trại của Manager; API quan trắc kiểm tra quyền với lô. API nguồn **không** trả raw bản tin lỗi.

### 5.2 API đề xuất để hiện thực các màn hình (chưa có code)

Các đường dẫn và payload dưới đây là bản thảo cho người làm backend/frontend cùng duyệt. Không coi là hợp đồng đã chạy trong Swagger.

| Màn hình | API dự kiến | Đầu vào/đầu ra tối thiểu |
| --- | --- | --- |
| Đăng nhập | `GET /api/auth/me` | Kiểm tra credential, trả `id,email,role`; có thể dùng HTTP Basic tạm thời, nhưng cần thống nhất cách Web giữ credential trước khi code |
| Dữ liệu | `GET /api/zones/{zoneId}/weather?from=&to=` | Giá trị, đơn vị, `issuedAt`, `validAt`, nguồn, trạng thái; tách quan trắc và dự báo |
| Dữ liệu | `GET /api/cycles/{cycleId}/image-results?from=&to=` | Trạng thái xử lý, nhãn, độ tin cậy, thời điểm chụp, model version; không có nút upload Web |
| Giả lập ảnh | `POST /api/dev/image-results` **chỉ profile dev** | Payload sau khi chốt với AI Service; gọi bằng Swagger/Postman, không từ Web |
| Rủi ro | `POST /api/cycles/{cycleId}/assessments` | `asOf`, danh sách hazard cần xét; trả ID kết quả hoặc trạng thái thiếu dữ liệu, không tạo 0 giả |
| Rủi ro | `GET /api/cycles/{cycleId}/assessments?asOf=&hazardType=` | `status,hazardType,H,I,R,riskLevel,evidence,missingReasons,configVersion,evaluatedAt` |
| Quy tắc | `GET /api/farms/{farmId}/rules` | ID, tên, hazard, scope, active version, trạng thái |
| Quy tắc | `POST /api/farms/{farmId}/rules`; `PUT /api/rules/{ruleId}/draft`; `POST /api/rules/{ruleId}/activate` | Điều kiện có cấu trúc, hành động sinh việc, validation; sửa luật đã dùng phải tạo version mới |
| Quy tắc | `POST /api/rules/{ruleId}/evaluate` | `cycleId`/`asOf`; trả `matched`, lý do không khớp, `evaluationId`, ID đề xuất; phải idempotent theo phiên bản + bằng chứng |
| Đề xuất | `GET /api/farms/{farmId}/proposals?zoneId=&status=` | Tên việc, lô, nguồn sinh/luật, H/I/R, hạn, trạng thái, SAW và bốn thành phần H/I/U/A |
| Đề xuất | `PATCH /api/proposals/{proposalId}` | Chỉ các trường cho Manager sửa trong bản nháp; lưu ai sửa và lúc sửa |
| Lập lịch | `GET /api/farms/{farmId}/resources?date=` | Nhân công, thiết bị, vật tư khả dụng và thời gian không phun do dự báo |
| Lập lịch | `POST /api/farms/{farmId}/schedule-runs` | Ngày, tập đề xuất/ghim; trả `runId`, phương án nháp, việc chưa xếp và `reasonCode` |
| Lập lịch | `GET /api/schedule-runs/{runId}` | Lịch theo giờ, phân công, vật tư, điều kiện không phun, lý do từng việc chưa xếp |
| Phê duyệt | `POST /api/schedule-runs/{runId}/approve` | `planVersion`/optimistic lock; kiểm tra lại trạng thái nguồn lực rồi ghi phê duyệt trong một transaction |

**Quy ước trả lỗi đề xuất:** `400` trường/điều kiện sai; `401` chưa xác thực; `403` không có quyền; `404` không thuộc trang trại Manager hoặc không tồn tại; `409` version thay đổi, trùng thao tác hoặc xung đột nguồn lực; `422` dữ liệu hợp lệ về cú pháp nhưng chưa đủ để đánh giá/lập lịch (nếu dùng HTTP lỗi cho trường hợp này). Với đánh giá thiếu dữ liệu, ưu tiên trả bản ghi `status=INSUFFICIENT_DATA` và `missingReasons[]` để UI hiện rõ, không chỉ một thông báo lỗi chung. Cần thống nhất error DTO trước khi làm nhiều API.

### 5.3 Ví dụ kết quả rủi ro để thống nhất UI/backend

```json
{
  "id": "assessment-uuid",
  "cycleId": "cycle-uuid",
  "hazardType": "HEAT_STRESS",
  "status": "INSUFFICIENT_DATA",
  "asOf": "2026-12-15T09:00:00+07:00",
  "hazardScore": null,
  "impactScore": null,
  "riskScore": null,
  "riskLevel": null,
  "missingReasons": ["TEMPERATURE_COVERAGE_BELOW_THRESHOLD"],
  "evidence": {"observationCount": 12, "requiredWindowHours": 72},
  "configVersion": "heat-v1"
}
```

Đây là **ví dụ đề xuất**, không phải JSON đang được backend trả. Nếu dữ liệu đủ: `hazardScore=H`, `impactScore=I`, `riskScore=H×I`; giữ `evidence` và phiên bản cấu hình để giải thích. Không tự chọn ngưỡng/độ phủ ở code UI.

## 6. Backend: chia module và trách nhiệm

Giữ các package hiện có `auth`, `farm`, `telemetry`. Mở thêm module theo trách nhiệm nghiệp vụ khi bắt đầu slice tương ứng; dùng Spring Modulith để kiểm tra ranh giới. Tránh controller gọi thẳng EntityManager cho logic lớn; đặt nghiệp vụ trong service, repository chỉ truy vấn.

| Module/package gợi ý | Chứa gì | Không chứa gì |
| --- | --- | --- |
| `weather` | Open-Meteo client, chuyển đơn vị, lưu forecast, kiểm tra issued/valid time | Công thức H/I/R |
| `image` | Hợp đồng kết quả AI, xác minh zone/cycle, lưu trạng thái và kết quả | Upload Web hoặc mã mô hình AI của Khánh |
| `risk` | Lấy dữ kiện, kiểm tra độ phủ, công thức từng hazard, H/I/R, bằng chứng và version | HTTP gọi Open-Meteo trực tiếp trong công thức |
| `rules` | Draft/version, validation điều kiện, evaluate, giải thích match | Tự quyết định thứ tự lịch |
| `proposals` | Sinh/chống trùng đề xuất, chỉnh draft, SAW và bốn thành phần điểm; đọc bộ trọng số AHP mặc định đang hiệu lực | Màn so sánh cặp/chỉnh AHP giai đoạn 1 |
| `scheduling` | Snapshot nguồn lực, ràng buộc, phương án, lý do chưa xếp, approve transaction | Tự động approve/replan giai đoạn 1 |

Một hành động người dùng phải có transaction rõ: lưu kết quả đánh giá trước rồi xét rule theo ID/version; tạo đề xuất idempotent; phê duyệt kiểm tra lại tài nguyên và version trong transaction. Endpoint trả DTO rõ ràng, không trả JPA entity hay cấu trúc JSONB thô cho Web.

## 7. Frontend: cấu trúc vừa đủ, chờ Figma để chốt phần trình bày

Không cần xóa app React hiện tại. Khi bắt đầu UI, đặt router, API client và layout trước; sau khi đối chiếu Figma mới code CSS/chi tiết từng màn. Đề xuất cây thư mục:

```text
apps/web/src/
  app/
    App.tsx                  # router + providers
    routes.tsx               # 5 route nghiệp vụ
    AppShell.tsx             # header/sidebar/content desktop
  shared/
    api/http.ts              # base URL, auth header, lỗi, JSON/date
    api/types.ts             # kiểu dùng chung; không chứa DTO mọi feature
    components/              # Button, Select, DataTable, StatusBadge, EmptyState,
                             # ErrorState, LoadingState, ConfirmDialog
    hooks/                   # hooks thuần, chỉ thêm khi tái sử dụng thật
    utils/date.ts             # hiển thị timezone trang trại
  features/
    auth/                    # LoginPage, login form, session state
    farm-context/            # Farm/Zone/Cycle/Stage/AsOf selectors
    data-risk/               # DataRiskPage; ObservationTable, WeatherPanel,
                             # ImageResultPanel, RiskSummary, EvidenceDrawer
    rules/                   # RulesPage; RuleTable, RuleEditor, EvaluationResult
    proposals/               # ProposalsPage; filters, proposal table/detail,
                             # SawBreakdown, thông tin bộ trọng số mặc định
    scheduling/              # SchedulingPage; calendar/timeline, ResourcePanel,
                             # UnscheduledList, PlanReviewDialog
  locales/vi.json            # nhãn tiếng Việt; tên biến/code tiếng Anh
  styles/                    # token nền + style theo màn khi có Figma
```

**Đặt gì ở đâu:** `AppShell` giữ sidebar/header và vùng nội dung; `farm-context` giữ lựa chọn trang trại/lô/vụ dùng chung cho nhiều màn; mỗi feature sở hữu API function, DTO, state, component riêng. `shared/components` chỉ đưa vào khi ít nhất hai feature dùng thật, tránh tạo design system lớn trước Figma. Form quy tắc và lịch đặt trong feature của nó, không nhét vào component chung. Một trang có thể tách panel theo nghiệp vụ, nhưng data fetching và filter nên ở cấp page/feature để tránh mỗi card tự gọi API trùng.

| Màn | Bố cục nghiệp vụ dự kiến | State/API đặt ở đâu |
| --- | --- | --- |
| Đăng nhập | Form email/mật khẩu, lỗi xác thực ngay dưới form, trạng thái đang đăng nhập | `features/auth`; `AppShell` chỉ render sau khi xác thực |
| Dữ liệu và rủi ro | Bộ lọc ngữ cảnh ở đầu; thẻ dữ liệu môi trường/thời tiết/ảnh; bảng lịch sử; thẻ H/I/R và drawer bằng chứng; trạng thái thiếu dữ liệu rõ ràng | `farm-context` sở hữu lựa chọn; `data-risk` sở hữu các truy vấn và cách ghép dữ liệu của trang |
| Quy tắc | Danh sách + lọc trạng thái; form tạo/sửa ở drawer hoặc vùng riêng; xem version; nút đánh giá lại và kết quả | `features/rules`; không chia form rule vào `shared` |
| Đề xuất | Filter lô/trạng thái; bảng đề xuất; detail nguồn sinh, hạn, H/I/R; phần giải thích điểm SAW và bốn tiêu chí | `features/proposals`; điểm do backend tính, Web chỉ trình bày |
| Lập lịch/phê duyệt | Ngày và nguồn lực bên trái; timeline/phương án ở giữa; việc chưa xếp và lý do bên phải; dialog rà soát trước duyệt | `features/scheduling`; trạng thái nháp/đã duyệt theo version server |

Các vị trí trong bảng là **bố cục nghiệp vụ để chia component**, chưa phải kết luận pixel/layout từ Figma. Sau khi xem Figma, có thể đổi vị trí panel nhưng giữ ranh giới dữ liệu và trách nhiệm component.

**Route gợi ý:** `/login`, `/data-risk`, `/rules`, `/proposals`, `/scheduling`. Query string giữ `farmId`, `zoneId`, `cycleId`, `asOf` nếu cần chia sẻ link; kiểm tra quyền ở backend. Chọn `asOf` cố định trong lúc xem một kết quả để IoT đến thêm không làm số liệu trên nhiều panel lệch nhau. Gọi API theo ngữ cảnh, cho thấy loading/empty/error riêng. `null` hiển thị “Chưa có dữ liệu” hoặc lý do cụ thể, không định dạng thành `0`.

**Auth hiện tại:** Core quản lý phiên phía máy chủ; Web nhận cookie `JSESSIONID` `HttpOnly` và giữ CSRF token trong bộ nhớ để gửi kèm yêu cầu thay đổi dữ liệu. Bật `VIFARM_SESSION_COOKIE_SECURE` khi triển khai qua HTTPS. Web không lưu mật khẩu hay mã phiên trong `localStorage`; logout hủy phiên và xóa cache phía client. HTTP Basic vẫn dành cho các client tích hợp. Backend tiếp tục kiểm tra vai trò và quyền trên từng tài nguyên.

**Dữ liệu phía Web:** TanStack Query đã được dùng để lưu đệm và tải lại dữ liệu server trên các màn Tổng quan, Rủi ro và Quan trắc. Sau thao tác cập nhật, Web làm mới các truy vấn liên quan; màn Quan trắc kiểm tra phiên bản dữ liệu mỗi 30 giây và chỉ tải lại chuỗi số đo khi có dữ liệu mới, đáp ứng NFR-14. Chưa cần Redux; trạng thái bộ lọc và biểu mẫu tiếp tục do từng màn hình quản lý.

## 8. Seed và kịch bản demo

**Seed đang có thật** (`services/core-service/src/main/resources/db/dev/seed.sql`): 1 Manager từ seed Java, 1 trang trại, 1 lô `Dev Zone A`, 1 vụ và 1 nguồn simulator. Chưa có chuỗi 72 giờ, trọng số SAW, nguồn lực hay rule được seed. Không ghi đè dữ liệu seed này bằng ID cứng; bổ sung idempotent để chạy lại không nhân bản.

**Seed cần bổ sung theo lát cắt:**

| Giai đoạn | Bộ dữ liệu | Mục đích |
| --- | --- | --- |
| Màn đăng nhập | Giữ Manager/trang trại/lô/vụ hiện có; tài khoản lấy từ biến môi trường dev | Đăng nhập và thấy tài khoản thực, không hardcode mật khẩu trên Web |
| Dữ liệu và rủi ro | Lô B và vụ tương ứng; nguồn IoT cho từng lô; lịch sử nhiệt độ đủ cửa sổ 72 giờ, một cửa sổ thiếu quan trắc; forecast có `issuedAt/validAt`; cấu hình stress nhiệt và mức I theo giai đoạn | Có ca đủ dữ liệu, thiếu dữ liệu và hai lô để thử bộ lọc |
| Quy tắc/đề xuất | Rule phiên bản đầu và action mẫu, một đề xuất sinh từ rủi ro, một ca rule không khớp; **bộ trọng số AHP mặc định từ khảo sát chuyên gia** trong `priority_policy_version`, `ACTIVE`, có `pairwise_matrix`, `consistency_ratio`, `effective_from` hợp lệ | Truy vết từ rule tới task và điểm SAW, không tính lại AHP trên Web |
| Lập lịch | 2 nhân công, thiết bị và vật tư tối thiểu, lịch khả dụng, một khoảng cấm phun, một việc xếp được và một việc không xếp được | Chứng minh phương án, lý do, duyệt |

Chưa tìm thấy **bốn trị số trọng số H/I/U/A, sáu so sánh cặp và CR của bộ mặc định** trong các file báo cáo/source hiện có; báo cáo có mô tả AHP và nút khôi phục mặc định nhưng không in bộ số. Vì schema bắt buộc lưu cả ma trận và CR, không tự bịa số để seed. Khi nhận bộ khảo sát đã chốt, seed đúng một phiên bản mặc định cho mỗi trang trại, rồi dùng chính phiên bản đó tính SAW. Màn AHP không thuộc MVP.

**Kịch bản demo tách riêng để chạy có chủ đích:**

| Mã | Dữ liệu/kích hoạt | Kỳ vọng hiển thị |
| --- | --- | --- |
| D1 | Đăng nhập Manager được seed | Vào app, chỉ thấy trang trại của mình |
| D2 | Lô A có nhiệt độ 72 giờ đủ độ phủ, vượt ngưỡng nóng theo cấu hình | Thấy chuỗi IoT, H/I/R và bằng chứng; đánh giá rule khớp, sinh đề xuất |
| D3 | Lô B thiếu một khoảng dữ liệu bắt buộc | `INSUFFICIENT_DATA` và lý do; không sinh đề xuất từ lần đánh giá đó |
| D4 | Gửi một bản tin hợp lệ, gửi lại cùng `sourceId+messageId`, rồi gửi bản tin sai đơn vị | Quan trắc hợp lệ tăng một lần; bản tin trùng bị bỏ qua; lỗi tiếp nhận tăng một lần và hiện ở trạng thái nguồn |
| D5 | Có dự báo mưa/khoảng không phun và nguồn lực giới hạn | Lịch có việc xếp được, việc chưa xếp có `reasonCode`; Manager duyệt bản phương án hợp lệ |
| D6 | Kết quả ảnh giả lập được gửi qua Swagger/Postman, không qua Web | Màn dữ liệu hiển thị kết quả và trạng thái ảnh; nhánh stress nhiệt không phụ thuộc ảnh |

Mỗi D2/D3 dùng mốc thời gian `asOf` cố định theo lượt demo, tránh dữ liệu thay đổi giữa các panel. Tạo dữ liệu lịch sử bằng thời điểm **tương đối với lúc chạy seed** hoặc dùng kịch bản phát lại có mốc chuẩn; không để file Excel ngày cố định hết hạn sau vài tuần. Giữ file happy path và file lỗi riêng để bấm demo có kiểm soát.

Simulator hiện đọc `Observations` trong Excel và gửi **ngay từng dòng** qua MQTT; chưa tự phát 5 phút một lần và chưa có chế độ nén thời gian. Để demo: nạp trước lịch sử có thời điểm tuyệt đối hoặc tương đối với lúc demo, rồi gửi 1–2 bản tin mới; nếu cần phát chậm, thêm tùy chọn tốc độ trong simulator, không thay công thức 72 giờ. Cần tránh timestamp tương lai quá 5 phút vì backend sẽ từ chối.

## 9. Thứ tự làm theo lát cắt kiểm chứng được

1. **Chốt hợp đồng đầu vào và dữ liệu demo:** xác nhận hazard đầu tiên, ngưỡng/độ phủ theo báo cáo, nguồn I theo giai đoạn, Excel lịch sử, tên DTO. Kiểm tra end-to-end MQTT → DB → API trạng thái nguồn bằng Docker. Đây là nền hiện đã code một phần.
2. **Dữ liệu và stress nhiệt:** Open-Meteo adapter hoặc dữ liệu dự báo seed, API tra cứu; risk service 72 giờ trả đủ/thiếu dữ liệu, H/I/R và evidence; test công thức, biên thời gian, dữ liệu thiếu. Web chỉ làm màn này sau khi đối chiếu Figma.
3. **Rule → đề xuất:** một loại rule cho stress nhiệt, version/draft/activate/evaluate; sinh đề xuất idempotent; Manager sửa bản nháp; SAW với bốn tiêu chí H/I/U/A và **version mặc định từ khảo sát chuyên gia**, không làm màn cấu hình AHP.
4. **Lịch → duyệt:** seed nguồn lực; tạo phương án và lý do chưa xếp; kiểm tra khoảng cấm phun; duyệt với kiểm tra xung đột/version, test transaction. Sau đó hoàn thiện màn Web theo Figma.
5. **Nhánh ảnh/AI:** hợp đồng giả lập qua Swagger/Postman và adapter để merge AI Service; bổ sung bệnh có ảnh vào dung hợp khi công thức, bảng LR và dữ liệu kiểm chứng đã chốt. Không để nhánh này chặn demo stress nhiệt.

Mỗi lát cắt hoàn thành khi có API chạy trong Swagger, DB lưu/trả dữ liệu đúng, test cho tính toán hoặc trạng thái quan trọng, và màn tương ứng xử lý đủ loading/empty/error/thiếu dữ liệu. Không lấy số phần trăm hoàn thành từ số bảng hoặc số file được tạo.

## 10. Điểm dễ lệch báo cáo cần rà soát công khai

- Báo cáo mô tả mô hình thiếu nước cần độ sâu và tầng đại diện; schema và Excel hiện chưa lưu các thuộc tính đó. Chưa tuyên bố `soil_moisture` hiện đủ để tính FAO-56.
- Báo cáo mô tả Open-Meteo, ảnh, rule, SAW, lập lịch và phê duyệt ở mức thiết kế; source hiện chưa có service/API tương ứng. Không ghi chúng là đã hiện thực.
- Báo cáo dùng AHP để xác định trọng số SAW. MVP dùng **bộ trọng số AHP mặc định từ khảo sát chuyên gia**, chỉ bỏ màn người dùng tự so sánh cặp/chỉnh AHP. Chưa thấy trị số/ma trận/CR mặc định trong file đang có, nên chưa được thay bằng trọng số đều hoặc tự chọn số.
- Schema có nhiều bảng cho phạm vi dài hạn. Chỉ map JPA và viết nghiệp vụ cho lát cắt đang làm; không xóa bảng trước khi rà lại quan hệ/ERD và dữ liệu demo.
- `source status` hiện là tổng hợp số liệu và trạng thái đăng ký `ACTIVE/INACTIVE`, chưa định nghĩa “nguồn mất kết nối”. Muốn cảnh báo mất tín hiệu phải chốt chu kỳ kỳ vọng theo nguồn/metric và ngưỡng quá hạn; không suy từ 0 bản tin trong 24 giờ.
- Chưa kiểm thử sống MQTT → PostgreSQL trong môi trường hiện tại; Maven test và kiểm tra cú pháp không thay thế phép thử đó.

## 11. Bàn giao khi hết quota phiên

Đưa cho phiên làm việc tiếp theo **file này**, link Figma, `report/Contents/Chuong5.tex`, `infra/db/reset-schema.sql`, và chỉ định **một lát cắt** trong mục 9. Yêu cầu họ đọc source trước khi sửa, báo mọi điểm lệch báo cáo/Figma, cập nhật ô “đã có/còn thiếu” sau khi code, và ghi lệnh test cùng kết quả. Nếu quota sắp hết, dừng ở ranh giới lát cắt, ghi vào file: commit/trạng thái git, lệnh chạy, lỗi đang gặp và bước kế tiếp; đừng bắt đầu thêm một feature dang dở.
