# AI Service

Nhận diện bệnh lá cà chua (10 lớp), hiệu chỉnh xác suất và tính LR.
Có code train, đánh giá, dự đoán và API (`src/serve.py`).

## Cài đặt

Python 3.12

```bash
pip install -r requirements.txt
```

Có GPU thì cài torch bản CUDA theo pytorch.org.

## Trọng số

Tải `best_fp16.pt` (175 MB): https://drive.google.com/file/d/1QHXUcClMEAqp5yznxdpDGNcQqG5QsEW2/view?usp=sharing

Đặt vào `models/convnext_base/best_fp16.pt`. Cùng thư mục đã có `calib_lr.json` (T, ngưỡng, bảng LR).

## Dự đoán

```bash
python src/predict.py anh1.jpg anh2.jpg
```

Ra JSON:

- `label`, `prob`: lớp có xác suất cao nhất
- `probs`: xác suất 10 lớp, đã hiệu chỉnh bằng T
- `evidence`: 4 bệnh dùng bằng chứng ảnh (tylcv, late_blight, septoria, early_blight), mỗi bệnh có `level` (Rõ / Nghi ngờ / Không thấy) và `LR`

Dùng trong code:

```python
from PIL import Image
from predict import Predictor
pred = Predictor()            # nạp mô hình 1 lần
out = pred(Image.open(path))
```

## API

```bash
uvicorn serve:app --app-dir src --port 8000
```

Hoặc chạy bằng Docker cùng cả hệ thống (từ thư mục gốc repo):

```bash
docker compose -f infra/compose/docker-compose.yml up --build -d ai
```

Thư mục `models/` được gắn vào container, nên đặt `best_fp16.pt` vào là dùng, không cần build lại (chỉ cần `restart ai`). Core gọi AI qua `http://ai:8000`.

`serve.py` dùng `Predictor` trong `predict.py` nên xử lý ảnh giống lúc train. `/predict` trả thêm `evidence` (mức bằng chứng và LR của 4 bệnh).

Xem `/health`: `modelLoaded: true` là đang dùng mô hình thật. Chưa đặt trọng số thì `modelVersion` có chữ `dev-fallback`, kết quả là giả.

## Dữ liệu

Gom từ nhiều bộ public, link và giấy phép ở `configs/sources.yaml`. Ảnh gốc khoảng 7 GB nên không để trên git.

`data/manifest.csv` ghi từng ảnh: nguồn, nhãn, tập (train / val / calib / lr_test). Tải ảnh gốc về `data/raw/<mã nguồn>/` là dựng lại đúng bộ dữ liệu đã dùng.

Lưu ý: KUTomaDATA phải email xin tác giả, Tomato-Village không ghi giấy phép.

## Train lại

```bash
python src/data/build_manifest.py
python src/data/dedupe.py
python src/data/split.py
python src/run_all.py                    # train hết, hoặc: src/train.py --model convnext_base
python src/test_plantdoc.py
python src/measure_lr.py
python src/bench_infer.py
```

Kết quả ra `outputs/runs/<model>/`.

## Kết quả ConvNeXt-Base

| Tập | Accuracy |
|---|---|
| val | 88,7% |
| test PlantDoc | 57,6% |

CPU: P95 khoảng 216 ms/ảnh.
