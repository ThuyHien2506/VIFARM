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

Gom từ nhiều bộ public, ảnh gốc khoảng 7 GB nên không để trên git.

| Mã | Bộ dữ liệu | Link | Giấy phép |
|---|---|---|---|
| pv, pv_other | PlantVillage | https://github.com/spMohanty/PlantVillage-Dataset | CC BY-SA 3.0 |
| pk | Tomato Leaf Disease (Pakistan) | https://data.mendeley.com/datasets/3mbnb82mxd/2 | CC BY 4.0 |
| ku | KUTomaDATA | email tác giả bài TomFormer (arXiv:2312.16331) | |
| pd | PlantDoc | https://github.com/pratikkayal/PlantDoc-Dataset | CC BY 4.0 |
| bd1 | Tomato leaf diseases (Bangladesh) | https://data.mendeley.com/datasets/93h9p62kg4/1 | CC BY 4.0 |
| bd2 | Tomato Leaf Dataset (Bangladesh) | https://data.mendeley.com/datasets/bpfd9cns5g/2 | CC BY 4.0 |
| wur | Spider mite damage (Wageningen) | https://data.4tu.nl/datasets/2f504942-4d23-462f-a3a9-ded817017bbb | CC0 1.0 |
| gtld | GTLD | https://data.mendeley.com/datasets/2bdfjb99k5/1 | CC BY 4.0 |
| tv | Tomato-Village | https://github.com/mamta-joshi-gehlot/Tomato-Village | không ghi |

Chi tiết từng bộ ở `configs/sources.yaml`.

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
