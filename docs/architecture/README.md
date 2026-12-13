# Tài liệu kiến trúc

Kiến trúc hiện tại được tham chiếu từ phần phụ lục kiến trúc trong báo cáo.

## Quyết định sơ bộ

- Toàn hệ thống dùng Service-Based Architecture.
- Core Service là một ứng dụng Spring Boot được chia module theo nghiệp vụ.
- AI Service tách riêng vì vòng đời model và môi trường suy luận khác Core Service.
- Web và Mobile dùng chung Core API.
- PostgreSQL là nguồn dữ liệu nghiệp vụ trung tâm.

Các quyết định này còn có thể điều chỉnh khi nhóm chốt API và data model.
