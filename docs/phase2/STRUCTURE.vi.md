# Cấu trúc code Pha 2 và phân công

Bản tiếng Việt của `STRUCTURE.md` (bản tiếng Anh là bản chính).

Ba người, chia theo thuộc tính chất lượng: **A** dữ liệu & tính đúng, **B** bảo mật & gateway,
**C** đo lường, Redis & sẵn sàng.

## Quy tắc

1. **Toggle tắt = Pha 1.** Mọi cải tiến nằm sau `kronyka.feature.<tên>.enabled` (mặc định `false`,
   biến môi trường `KRONYKA_FEATURE_<TÊN>`), để đo trước/sau trên cùng một bản build.
2. **Code khung an toàn.** Lớp mới là pass-through, no-op, hoặc chỉ được tạo khi bật toggle;
   phần chưa làm sẽ báo lỗi rõ bằng `TODO("<mã việc>: ...")`.
3. **Tầng.** `presentation -> application -> domain <- infrastructure`; `domain/` không import framework.
4. **Redis là tuỳ chọn.** Mọi lời gọi Redis đi qua `ResilientCall`; DB vẫn là nguồn sự thật.
5. **Không hồi quy.** `bench/functional/suite.py` phải giữ 70 PASS của baseline ở mọi PR.

Sơ đồ thư mục, bảng toggle, hợp đồng giữa các người và dependency cần thêm: xem `STRUCTURE.md`.
