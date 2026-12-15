# AI Service

Nhận diện bệnh lá cà chua (10 lớp), hiệu chỉnh xác suất và tính LR.
Phần này mới có code train và đánh giá, chưa có API.

## Cài đặt

PyTorch (CUDA), torchvision, timm, scikit-learn, numpy, pandas, pillow, pyyaml, matplotlib

## Chạy

Đặt ảnh vào `data/raw/<mã nguồn>/` (xem `configs/classes.yaml`), rồi chạy trong thư mục này:

```bash
python src/data/build_manifest.py
python src/data/dedupe.py
python src/data/split.py
python src/run_all.py                              # train hết, hoặc: src/train.py --model convnext_base
python src/test_plantdoc.py                        # test PlantDoc
python src/measure_lr.py --run outputs/runs/convnext_base
python src/bench_infer.py --ckpt outputs/runs/convnext_base/best.pt
```

Data và trọng số không để trên git.

## Kết quả ConvNeXt-Base

| Tập | Accuracy |
|---|---|
| val | 88,7% |
| test PlantDoc | 57,6% |
