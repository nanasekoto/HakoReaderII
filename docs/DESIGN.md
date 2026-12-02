# Thiết kế giao diện Hako Pocket

Nơi ghi **quyết định giao diện đang có hiệu lực**. Mỗi lần đổi giao diện: cập nhật mục liên quan và thêm một dòng vào "Nhật ký quyết định". Chi tiết từng đợt vẫn viết ở `docs/<CHỦ_ĐỀ>_<ver>.md`; file này chỉ giữ kết luận.

## Thiết bị

| | Xteink S4 | Redmi K60 |
| --- | --- | --- |
| Màn hình | E-ink 480×800 px, mật độ 219 dpi, Android 11 | LCD màu, cảm ứng |
| Nhận diện | `DeviceProfile.eink()`: hãng `xteink` hoặc model `S4`, đổi được bằng cài đặt `eink_mode` | Mọi máy còn lại |
| Ảnh | Không tải, không giải mã | Bìa, minh họa màu, đúng tỷ lệ |
| Điều hướng | Phím âm lượng lật màn; giữ ~700 ms để khóa cảm ứng | Cuộn cảm ứng, vuốt ngang chuyển chương |
| Danh sách | Phân màn cố định, không cuộn tự do | Cuộn tự do |

Hai layout tách riêng, dùng chung dữ liệu. Sửa layout S4 không được làm đổi layout K60, và ngược lại.

## Nguyên tắc cho S4 (e-ink)

1. **Chỉ đen trắng, tương phản cao.** Không dùng màu hay xám nhạt để truyền đạt thông tin. Nhấn mạnh dùng nền đen chữ trắng (ví dụ badge Yêu thích).
2. **Không hiệu ứng động.** Mỗi lần vẽ lại trên e-ink chậm và để lại bóng mờ; tránh hoạt ảnh, thanh tiến độ chạy liên tục, vẽ lại cả màn khi chỉ đổi một dòng.
3. **Phân màn, không cuộn.** Lật theo hàng đo được; trang cuối giữ truyện từ đầu màn và chèn vùng trắng phía dưới, không kéo truyện trang trước lên lấp chỗ.
4. **Không cắt chữ.** Tên dài, tag nhiều thì hàng cao lên; không cố định số dòng, không thu nhỏ chữ để ép vừa.
5. **Vùng bấm tối thiểu 48dp.**
6. **Chừa sẵn chỗ cho trạng thái.** Khi tiến độ hoặc dòng trạng thái xuất hiện, kích thước danh sách không được đổi.
7. **Không tự gọi mạng khi đã có bản lưu.** Người dùng bấm nút làm mới thì mới lấy lại.
8. **Chuyển màn một lần.** Chờ đủ dữ liệu rồi mới chuyển trang, không dựng trang trống rồi dựng lại.

## Cỡ chữ S4 đang dùng (từ 1.0.3)

| Thành phần | Cỡ |
| --- | --- |
| Tên truyện ở trang chi tiết | 22sp |
| Chữ thông tin | 15sp |
| Giá trị thống kê | 16sp |
| Tag | 14sp |
| Giới thiệu truyện | Theo cài đặt font/cỡ/giãn dòng của trình đọc |

## Bố cục các màn S4 hiện có

- **Mới cập nhật / Khám phá:** nút làm mới hình mũi tên vòng ở góc phải tiêu đề. Bấm tựa truyện thì dòng trạng thái hiện "Đang lấy thông tin…", giữ danh sách cho tới khi chi tiết sẵn sàng. Bộ đếm trang nhỏ ở góc dưới.
- **Chi tiết truyện:** Yêu thích / Mục lục / Tải chữ chung một hàng; thống kê ngay dưới. Giới thiệu bắt đầu ở màn tiếp theo.
- **Vừa đọc / Yêu thích / Tủ sách:** dòng nhỏ cuối màn ghi trang hiện tại, dải truyện/tổng số, chữ "Cuối" khi hết. Badge Yêu thích bên phải dòng phụ.

## Cách làm khi sửa giao diện

1. Chụp màn hình hiện tại trên S4 (`/hako-s4-check` có lệnh chụp) và ghi rõ chỗ muốn đổi.
2. Ghi quyết định vào file này trước khi viết code.
3. UI dựng bằng code Java (chủ yếu `MainActivity.java`, `BookUi.java`, `PagedBookList.java`); không có `res/layout`.
4. Build, cài đè lên S4, chụp lại màn hình để so trước và sau. Build thành công không có nghĩa giao diện đạt; người dùng xác nhận trên máy thật.

## Nhật ký quyết định

| Ngày | Phiên bản | Quyết định | Chi tiết |
| --- | --- | --- | --- |
| 2026-10-21 | 1.0.2 | Badge Yêu thích đen nền phải; bỏ bộ chọn Tổng quan; bộ đếm nhỏ thay hai nút lớn | [S4_LAYOUT_102.md](S4_LAYOUT_102.md) |
| 2026-10-21 | 1.0.3 | Nút làm mới góc phải; cỡ chữ chi tiết; vùng trắng cuối danh sách | [S4_NAVIGATION_103.md](S4_NAVIGATION_103.md) |
