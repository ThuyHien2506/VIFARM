# Biên dịch báo cáo ViFarm

Nguồn LaTeX chính là `main.tex`; nội dung nằm trong `Intro/`, `Contents/`, `Outro/`, hình ở `Images/`, tài liệu tham khảo ở `references.bib`. Chạy lệnh từ **thư mục `report/`** để đường dẫn `\input`, hình và BibTeX hoạt động đúng.

## Cần cài gì?

Trên Windows, cài [MiKTeX](https://miktex.org/howto/install-miktex), mở **MiKTeX Console** để hoàn tất thiết lập/cập nhật và bật cài gói còn thiếu tự động. Cần các lệnh `latexmk`, `xelatex` và `bibtex` trong PATH. Có thể kiểm tra:

```powershell
Get-Command latexmk, xelatex, bibtex
```

File này dùng `babel` tiếng Việt với font encoding `T5`, `newtxtext/newtxmath`, `tikz`, `algorithm2e`, `IEEEtran.bst` cùng các gói liệt kê ở đầu `main.tex`. MiKTeX có thể tải gói thiếu khi biên dịch; nếu gặp lỗi `*.sty not found` hoặc `IEEEtran.bst not found`, cài gói đó bằng MiKTeX Console rồi chạy lại. Trình soạn thảo như VS Code là tùy chọn, không bắt buộc để biên dịch.

## Lệnh biên dịch

```powershell
cd D:\DACN\report
latexmk -pdfxe -bibtex -interaction=nonstopmode -file-line-error -outdir=build main.tex
```

`latexmk` tự gọi XeLaTeX, BibTeX và chạy lại số lần cần thiết cho mục lục, trích dẫn và tham chiếu. PDF nằm ở `report/build/main.pdf`. Báo cáo này dùng **BibTeX**, không dùng Biber. Khi đổi `references.bib`, chạy lại chính lệnh trên.

## Lưu ý khi gặp lỗi

- Nếu MiKTeX báo *fresh TeX installation*, mở MiKTeX Console hoàn tất setup và cập nhật trước khi thử lại.
- Nếu không tìm thấy ảnh hoặc `references.bib`, kiểm tra đang đứng trong `report/` và giữ nguyên cấu trúc thư mục.
- `Citation ... undefined` nghĩa là khóa `\cite{...}` chưa có trong `references.bib` hoặc BibTeX chưa chạy xong. Build cũ trong repo còn **6 khóa thiếu**: `lecun2015`, `kamilaris2018`, `dosovitskiy2021`, `liu2021swin`, `keeney1976`, `marler2004`. PDF có thể được tạo nhưng các trích dẫn đó chưa đúng; cần bổ sung nguồn trước khi nộp.
- Các file trong `build/` là sản phẩm biên dịch. Không chỉnh tay PDF rồi trông đợi thay đổi quay lại `.tex`.

Tài liệu MiKTeX: [cài đặt](https://miktex.org/howto/install-miktex), [quản lý gói](https://miktex.org/howto/miktex-console). Tài liệu `latexmk`: [CTAN](https://ctan.org/pkg/latexmk).
