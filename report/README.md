# Báo cáo ViFarm

Thư mục này chứa source LaTeX của báo cáo đồ án ViFarm, gồm tám chương, phần mở đầu, tài liệu tham khảo, phụ lục và hình minh họa. Tệp chính là `main.tex`; các nội dung chương nằm trong `Contents/`, hình trong `Images/`.

## Cài công cụ

Chọn một trong hai bộ phân phối LaTeX sau:

- **MiKTeX** trên Windows: cài MiKTeX và bật tùy chọn tự cài package còn thiếu. Cập nhật các package trong MiKTeX Console nếu gặp lỗi package.
- **TeX Live**: cài bản đầy đủ hoặc bảo đảm các package mà source sử dụng đã được cài.

Để dùng lệnh build bên dưới, cần có:

- XeLaTeX để biên dịch tiếng Việt và nội dung báo cáo.
- BibTeX để tạo danh mục tài liệu tham khảo.
- `latexmk` để tự chạy các lượt biên dịch cần thiết và cập nhật tham chiếu.

Mở PowerShell và kiểm tra các lệnh đã có trong `PATH`:

```powershell
xelatex --version
bibtex --version
latexmk -version
```

Nếu một lệnh chưa được nhận diện, hãy kiểm tra cài đặt LaTeX và cấu hình `PATH`, sau đó mở lại terminal.

## Biên dịch báo cáo

Chạy các lệnh sau từ thư mục gốc repository:

```powershell
Set-Location report
New-Item -ItemType Directory -Force build | Out-Null
latexmk -xelatex -interaction=nonstopmode -file-line-error -synctex=1 -outdir=build main.tex
```

PDF được tạo tại `report/build/main.pdf`. Thư mục `build/` chứa các tệp trung gian và đã được loại khỏi Git.

`latexmk` sẽ gọi XeLaTeX và BibTeX theo nhu cầu để cập nhật mục lục, trích dẫn và danh mục tài liệu tham khảo. Khi sửa nội dung, chạy lại cùng lệnh để cập nhật PDF.

## Biên dịch thủ công

Nếu không dùng được `latexmk`, có thể chạy từ thư mục `report`:

```powershell
New-Item -ItemType Directory -Force build | Out-Null
xelatex -interaction=nonstopmode -file-line-error -output-directory=build main.tex
bibtex build/main
xelatex -interaction=nonstopmode -file-line-error -output-directory=build main.tex
xelatex -interaction=nonstopmode -file-line-error -output-directory=build main.tex
```

Các lượt XeLaTeX sau BibTeX cập nhật trích dẫn và tham chiếu chéo.

## Lưu ý

- Giữ nguyên cấu trúc thư mục tương đối vì `main.tex` nạp nội dung và hình từ các thư mục con.
- Hình logo bìa hiện được tham chiếu tại `Images/hcmut.png`.
- Không chỉnh sửa hoặc đưa các tệp sinh trong `build/` vào source; chỉnh sửa các tệp `.tex`, `.bib` và hình nguồn tương ứng.
- Nếu bản PDF hiển thị dấu tiếng Việt hoặc trích dẫn chưa cập nhật, xem thông báo lỗi trong output của XeLaTeX/BibTeX rồi chạy lại sau khi khắc phục.
