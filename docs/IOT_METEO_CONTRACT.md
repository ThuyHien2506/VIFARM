# Hợp đồng dữ liệu IoT và Open-Meteo

## Ranh giới nguồn

| Đại lượng | Quan trắc IoT qua MQTT | Dự báo Open-Meteo |
| --- | --- | --- |
| Nhiệt độ không khí | `air_temperature`, `degC`; dùng cho stress nhiệt và điều kiện bệnh | `air_temperature`, `degC`; hiển thị và xem trước thời tiết |
| Độ ẩm tương đối | `relative_humidity`, `percent`; dùng cho Wallin và ước lượng lá ướt khi thiếu cảm biến | `relative_humidity`, `percent`; hiển thị dự báo |
| Độ ẩm đất | `soil_moisture`, `m3/m3`; bắt buộc có `channel_key` gắn tầng đất | Không có; dự báo không thay VWC đo tại lô |
| Lá ướt | `leaf_wetness_1h`, `min`, 0–60; bắt buộc có `channel_key`; `observed_at` là cuối giờ đo | Không có |
| Mưa | `rainfall_1h`, `mm` của giờ vừa kết thúc; có nếu trang trại lắp thiết bị đo mưa | `precipitation`, `mm` cho giờ dự báo; Open-Meteo định nghĩa là tổng giáng thủy trong giờ trước mốc dự báo |
| Gió | `wind_speed`, `km/h` nếu có cảm biến | `wind_speed`, `km/h` cho giờ dự báo |

Core lưu quan trắc trong `observation` và dự báo trong `forecast`. `forecast.issued_at` hiện là thời điểm Core đồng bộ, không phải giờ phát hành của mô hình thời tiết. Dữ liệu dự báo không thay quan trắc đã xảy ra để tính rủi ro hiện trạng. `leaf_wetness_1h` là số phút được tổng hợp từ cảm biến trong một giờ, chưa phải DSV hay LWD ngày. Khi thiếu số đo này, Core dùng RH IoT của cùng giờ: RH từ 90% trở lên tương ứng 60 phút ướt, thấp hơn tương ứng 0 phút. Kết quả đánh giá lưu `leafWetnessMethod` và số giờ ước lượng. Không có cả cảm biến lá ướt lẫn RH thì kết quả thiếu dữ liệu. Gateway chỉ phát bản tin cảm biến, không phát giá trị ước lượng của Core.

`GET /api/zones/{zoneId}/weather/history?from=YYYY-MM-DD&to=YYYY-MM-DD` tra Open-Meteo Historical Weather API cho tối đa 31 ngày. API dùng tọa độ đã lưu của trang trại; nếu chưa có, truyền thêm `latitude` và `longitude`. Kết quả ghi nguồn `OPEN_METEO_REANALYSIS`, được trả riêng và không lưu như bản tin IoT hoặc tự thay đầu vào risk. Open-Meteo lấy nhiệt độ/RH ở 2 m và gió ở 10 m; số đo thiết bị đặt ở độ cao khác cần được diễn giải riêng. Gateway chuẩn hóa một số đơn vị được liệt kê trong `simulator.py`; thiết bị thật có định dạng khác cần adapter chuyển về cùng hợp đồng MQTT.

Hồ sơ đất nhập qua `PUT /api/zones/{zoneId}/soil-layers` thay toàn bộ tầng của khu vực. Nếu chưa có hồ sơ, Core dùng bộ FC/WP tham khảo và gắn `soilProfileMethod=REFERENCE_SIMULATED`; nếu hồ sơ đã nhập nhưng thiếu tầng vùng rễ thì trả `INSUFFICIENT_DATA`, không trộn tầng tham khảo vào. Số đo VWC của từng tầng vẫn bắt buộc.

## Kịch bản Excel

| File trong `services/iot-gateway/scenarios` | Mục đích |
| --- | --- |
| `dev_observations_units.xlsx` | Đơn vị chuẩn, chuyển đổi và từ chối đơn vị không hỗ trợ |
| `dev_monitoring_zone_a_72h.xlsx` | Dữ liệu mẫu cho khu vực mặc định: nhiệt độ, RH, mưa theo giờ, gió và VWC gắn hai tầng đất; chạy `services/iot-gateway/load_monitoring_demo.ps1` để đưa 72 giờ gần nhất về hiện tại |
| `dev_heat_stress_*.xlsx` | Nóng, lạnh, an toàn và thiếu độ phủ 72 giờ |
| `dev_water_deficit_dry.xlsx`, `dev_water_deficit_watered.xlsx` | Gửi lần lượt và đánh giá giữa hai lần để thấy H thay đổi |
| `dev_water_deficit_missing_layer.xlsx` | Khu B thiếu kênh VWC tầng sâu |
| `dev_water_deficit_stale_layer.xlsx`, `dev_water_deficit_outside_model.xlsx` | Số đo quá hạn và VWC ngoài miền tính FAO-56 |
| `dev_disease_environment_7d.xlsx` | Chuỗi quan trắc nhiệt độ, RH, lá ướt, mưa và gió đủ bảy ngày |
| `dev_disease_missing_leaf_7d.xlsx` | Không có cảm biến lá ướt; Core ước lượng từ RH IoT |
| `dev_disease_partial_leaf_7d.xlsx` | Cảm biến lá ướt có ở một số giờ; Core ưu tiên số đo rồi ước lượng các giờ còn lại |
| `dev_disease_missing_leaf_and_rh_7d.xlsx` | Thiếu cả lá ướt và RH; nhánh bệnh cần lá ướt trả thiếu dữ liệu |
| `dev_bacterial_spot_48h.xlsx` | Khoảng lá ướt kéo dài và nhiệt độ thuận lợi trong 48 giờ |
| `dev_bacterial_spot_estimated_48h.xlsx` | Cùng điều kiện nhưng không có cảm biến lá ướt; kiểm tra nhánh ước lượng |

Các file bệnh kiểm tra hợp đồng đầu vào và nhánh tính TOM-CAST, Wallin, đốm lá vi khuẩn. Chạy `--shift-to-now` để đưa mốc cuối về giờ hiện tại và tạo `message_id` mới cho mỗi lượt demo. Cần bật MQTT subscriber của Core; thông báo gửi tới broker không xác nhận Core đã lưu bản tin.
