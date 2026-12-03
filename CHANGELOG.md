# 1.0.4 · S4 display

- S4 bố cục truyện: trang Thông tin truyện đưa giới thiệu lên trang đầu, có nút sang trang, nút đọc ghim đáy; danh sách truyện dùng khung cao bằng nhau (tên 2 dòng), Mới cập nhật xếp ♡ ↓ chồng bên phải.
- S4 tối ưu chung: màn đứng yên không tự vẽ lại (bỏ bộ đếm giây khi đồng bộ); danh sách tập/chương có dòng "Trang x · a–b / tổng" và chỉ ghi "chưa tải" khi cần; lưới màn chính giãn kín màn; dải báo trạng thái dưới đáy chỉ hiện khi có nội dung; hộp thoại giữ đủ khung viền; ô chọn cao đủ 48dp.
- S4 sau vòng 3: nút quay về luôn nhận chạm (dải vuốt mép, thanh hệ thống nuốt chạm); chữ bật làm mịn, bỏ viền và mục "Độ đậm chữ đọc" để nét đều.
- S4 vòng 3: mỗi lần chuyển màn chỉ vẽ một lần; thanh hệ thống luôn ẩn; khung nút không dính nhau; trình đọc bỏ Menu và chữ dưới icon, ô vuông, lề trên, dòng cuối chạm đáy trang.

Đo màn S4 rồi áp dụng: chữ và nét không khử răng cưa, chỉ đen trắng (nền nhấn `#CECECE`); toàn màn; giờ/pin/nút làm mới màn trong hàng tiêu đề; tự làm mới sau N trang (mặc định 10); đóng thanh thông báo khi khóa cảm ứng; trình đọc bỏ dòng đầu, tên chương ở trang đầu; danh sách bỏ dòng phụ, phản hồi vào dòng đếm. Sửa rà soát: một nút đóng bảng, ẩn Trước/Sau khi một trang. K60 không đổi. [Chi tiết](docs/S4_DISPLAY_104.md).

# 1.0.3 · S4 navigation

Nút làm mới ở góc phải Khám phá/Mới cập nhật; lấy chi tiết trước khi rời danh sách. Chi tiết S4 có chữ lớn hơn và phân bổ khoảng trống, giữ đủ tên/tag; giới thiệu dùng font/cỡ chữ/giãn dòng đang chọn của trình đọc. Bỏ nút làm mới thông tin. Danh sách S4 có đuôi trắng để trang cuối giữ truyện ở đầu màn hình, thêm bộ đếm trang/dải truyện và nhãn Cuối. Build-only và cài đè S4 theo yêu cầu; không test/giả lập. [Chi tiết](docs/S4_NAVIGATION_103.md).

# 1.0.2 · S4 layout

Điều chỉnh theo 9 ảnh của chủ sở hữu: badge chưa đọc bên phải, dòng Vừa đọc gọn, khám phá gọn và bộ đếm nhỏ, các nút chi tiết chung hàng, giới thiệu phân màn riêng. Sửa nhận thứ tự kệ từ server. Build-only; không chạy test, chủ sở hữu kiểm tra. [Chi tiết](docs/S4_LAYOUT_102.md).

# Thay đổi

## 1.0.1 — khôi phục khóa cảm ứng

- Giữ Volume Up mở khóa cả khi khóa còn lưu ở Home, trước xử lý phím của danh sách.
- Đường thoát khóa không phụ thuộc tùy chọn volume lật trang; xử lý đủ sự kiện thả để giữ lần tiếp theo vẫn hoạt động.
- Có ca QA khởi động lại khi khóa và hồi quy chuỗi giữ/thả.

## 1.0.0 — mốc chốt đầu tiên

- Pocket/Reader II là app chính, ưu tiên Ubuntu; không phụ thuộc Cloudflare.
- Layout riêng S4/K60; S4 chỉ chữ, K60 ảnh màu. Sửa chiều cao thanh công cụ đọc và nhãn chưa đọc S4.
- Native offline, snapshot thư viện, pack nội dung, tách sửa ảnh/chữ, tải15/trigger14.
- Vị trí ưu tiên, outbox thử lại, neo chữ chung, nhận neo trước file và chặn phản hồi cũ.
- Upload nội dung local theo manifest/chunks/hash với ACK riêng; dọn cache bảo vệ dữ liệu đọc.
- Viết lại tài liệu sử dụng, build, vận hành và giới hạn; giữ lịch sử.

Kế thừa mã chức năng ứng viên0.12.1; versionCode72/versionName1.0.0. Xem VALIDATION để phân biệt phần đã chạy và phần chưa nghiệm thu đủ.
