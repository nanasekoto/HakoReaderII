# Đo màn S4 (bản thử, sẽ bỏ)

App nhỏ, gói `vn.nanase.hako.s4probe`, cài song song với Hako Pocket, không đụng dữ liệu hay chữ ký của app chính.
Dùng để đo trên Xteink S4: số mức xám nhìn thấy, kiểu vẽ chữ nét nhất theo cỡ, nét kẻ/biểu tượng,
làm mới màn bằng `android.epd.ENoteSetting.setEpdFullModeOnce`, và chế độ toàn màn hình.

Build: workflow `S4 screen probe APK` (chỉ chạy trên nhánh `spike/**`). Kết quả máy ghi ở logcat tag `S4PROBE`.
Kết quả đo bằng mắt ghi vào `docs/DESIGN.md`; sau đó xóa thư mục này.
