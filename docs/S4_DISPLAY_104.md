# Hako Pocket 1.0.4 · hiển thị S4 theo số đo

Thiết kế: [superpowers/specs/2026-12-02-s4-display-104-design.md](superpowers/specs/2026-12-02-s4-display-104-design.md). Chỉ áp dụng khi `DeviceProfile.eink()`; layout K60 giữ nguyên.

## Đo trên S4 (2026-12-02, app đo riêng, hai vòng, chủ sở hữu nhìn bằng mắt)

| Hạng mục | Kết quả | Quy tắc |
| --- | --- | --- |
| Mức xám (32 bậc) | 1–12 ra đen, 28–32 ra trắng, 13–27 phân biệt được | Chữ chỉ đen hoặc trắng; nền nhấn duy nhất `#CECECE` (bậc 26) |
| Chữ đọc 22sp | Không khử răng cưa; viền 0,5px đọc dễ nhất, 0,3px nét nhất | Thay sau vòng 3: có làm mịn, không viền (chủ sở hữu chọn trên máy) |
| Chữ giao diện | Không khử răng cưa, 14sp | Cỡ nền 14sp; có làm mịn từ sau vòng 3 |
| Nét kẻ | Không khử răng cưa; ngang/tròn/bo 1px, chéo 2px | Khung, đường kẻ 1px; mọi icon 2px (icon 1px trông xám trên màn thật, ảnh chủ sở hữu) |
| Toàn màn | `WindowInsetsController` cho 480×800 (+52px) | App ẩn thanh hệ thống; vuốt mép mới hiện tạm |
| Làm mới màn | Lệnh hãng không xóa bóng; khung đen 250ms rồi trắng 250ms xóa được | Nút làm mới = khung đen → trắng, chặn chạm 500ms |
| Khóa thanh hệ thống | Lệnh khóa của hãng không cho app dùng; `collapsePanels()` đóng trong ~10ms | Khi khóa cảm ứng: kéo thanh xuống thì đóng ngay; có thể còn chớp |

## Thay đổi

- **Đầu màn danh sách:** giờ · pin và nút làm mới màn nằm trong hàng tiêu đề. Giờ/pin chỉ đọc khi màn được vẽ, không có hẹn giờ (mỗi lần vẽ e-ink tốn điện).
- **Danh sách:** bỏ dòng trạng thái tải và dòng thông tin phụ; phản hồi thao tác ("Đang cập nhật nền") hiện trong dòng đếm cuối màn, không đổi số truyện trên màn.
- **Trình đọc (bố cục A):** bỏ dòng đầu; tên chương in đậm ở đầu trang đầu của chương. Dòng cuối: trang bên trái, giữa là "15:23 · 87%" (thêm "Khóa · " khi khóa, "Tải N%" khi đang tải, thông báo khi có), phải là số chương còn lại. Ngắt trang trang đầu tính phần tên chương nhưng vẫn giữ mốc vị trí đã lưu.
- **Tự làm mới màn** sau 5/10/20 trang (mặc định 10, có thể tắt); menu đọc có "Làm mới màn". Cài đặt đọc thêm "Độ đậm chữ đọc: Vừa/Mảnh".
- **Rà soát:** bảng cài đặt chỉ còn nút quay lại ở đầu; ẩn Trước/Sau khi chỉ một trang; thanh công cụ đọc có chữ dưới icon; menu đọc có tiêu đề; "Mới cập nhật" có icon riêng.

## Sửa sau ảnh chụp màn thật (vòng 2)

Ảnh `screencap` không cho thấy bóng mờ, độ nhạt và chữ nhỏ trên panel; vòng này dựa trên ảnh chụp bằng điện thoại.

- Tên màn bị ô giờ/pin chiếm chỗ: ở Vừa đọc, Tủ sách, Yêu thích, chi tiết, mục lục, tiêu đề chỉ còn nút làm mới màn; giờ · pin chuyển sang bên phải dòng đếm cuối màn. Màn chính "HAKO POCKET" một dòng; giờ · pin nằm cạnh nút Nguồn.
- Nút làm mới màn có icon riêng (khung nửa đen), không trùng mũi tên vòng của "Cập nhật"/làm mới danh sách.
- Chữ trên S4 tối thiểu 14sp ở mọi màn; dòng cuối trình đọc 14sp.
- Mọi icon nét 2px; chừa 4dp mép trên, 2dp mép dưới vì viền máy che mép màn.
- Lưới màn chính giãn kín màn. Hai thanh công cụ đọc có chữ dưới icon và đường viền đen ngăn với chữ truyện.

## Sửa sau ảnh vòng 3

- **Màn vẽ hai lần:** đo trên S4 (`dumpsys gfxinfo`) mỗi lần chuyển màn có 2 khung hình; khung thứ hai do bộ ép chữ S4 đổi cỡ/màu sau khi màn đã vẽ. Giờ bộ ép chạy trước khi vẽ và bỏ khung chưa đúng kiểu; mỗi cửa sổ chỉ một bộ (trước đây mỗi màn thêm một bộ, tích lại). Bảng và hộp thoại ẩn thanh hệ thống trước khi hiện.
- **Thanh hệ thống:** dùng chế độ ẩn "sticky" cũ mà ROM S4 tôn trọng (ROM bỏ qua cách ẩn mới nên dùng lần chạm kế tiếp để gọi thanh ra). Bản đầu vòng 3 tự ẩn lại thanh, gây vòng lặp nuốt chạm; đã bỏ.
- **Khung không dính nhau:** nút và icon vẽ khung lùi vào 3dp, hai nút cạnh nhau cách nhau 6dp; khung icon luôn vuông.
- **Chữ giao diện nhiều dòng:** giãn dòng 1,2.
- **Trình đọc:** bỏ nút Menu (thay bằng "Làm mới màn"), bỏ chữ dưới icon, ô vuông; chừa 10dp trên dòng đầu; trang đầy thì phần dư chưa đủ một dòng được chia đều giữa các dòng để dòng cuối chạm đáy.

## Sửa sau vòng 3 (nút quay về, kiểu chữ)

- **Nút quay về đôi khi không nhận:** S4 vuốt cử chỉ có dải 30px sát mép để "vuốt quay lại"; nút trong 100dp trên/dưới màn được loại khỏi dải này (`setSystemGestureExclusionRects`). Đo trên S4: 5/5 lần chạm nhận, kể cả sát mép trái.
- **Chữ chỗ đậm chỗ nhạt:** do tắt khử răng cưa cộng viền 0,5px trên màn mật độ thấp, mỗi nét làm tròn thành 1 hoặc 2 điểm ảnh. Chủ sở hữu so 4 kiểu trên S4 (hiện tại, cùng phông có làm mịn, Bitter Medium, Literata) và chọn **cùng phông, có làm mịn, không viền**. Mọi chữ trên S4 (đọc và giao diện) bật làm mịn, tắt subpixel; bỏ viền và mục "Độ đậm chữ đọc". Icon và khung vẫn không khử răng cưa.

## Tối ưu chung (sau vòng 3)

- Đo trên S4 (bản 145): màn chính và trình đọc để yên 20s vẽ 0 khung; lật trang bằng phím 1 khung, ~26ms; hết chương phím tự sang chương sau; mở app ~1,4s.
- Nhãn đồng bộ không còn đếm giây trên S4 và chỉ đổi khi chữ đổi. Danh sách tập/chương có dòng trang như tủ sách; ký hiệu "(↓✓)" thay bằng "· chưa tải" khi chưa tải. Lưới màn chính không nằm trong khung cuộn khi cỡ chữ hệ thống thường, nên giãn kín. Dải báo trạng thái dưới đáy (đang tải, đã xong) ẩn khi trống, hiện lại khi có chữ; chủ sở hữu chấp nhận nội dung nhích lên xuống khi dải hiện.

## Rà các màn còn lại

- Hộp thoại mất viền hai bên và viền dưới: ROM S4 vẽ khung bằng nền của từng phần, còn app thay khung cuộn bằng `EinkScrollView` mà không chép nền và id. Đã chép cả hai.
- Ô chọn/radio cao khoảng 32dp: đặt tối thiểu 48dp.
- Đo tiêu tốn khi để yên (bản 145, cắm USB): 0 tick CPU trong 60s ở màn trước và khi chạy nền; không wakelock, không alarm; tác vụ tải chỉ chạy khi sạc. Mở app lạnh tốn khoảng 7s CPU trong 5s đầu rồi dừng. Chưa đo dòng pin thật.

## Trang Thông tin truyện và khung danh sách (chủ sở hữu duyệt 2026-12-03)

- Thông tin truyện: tên, số chương, tình trạng, loại, ngày cập nhật, tác giả, họa sĩ, nhóm dịch, đánh giá, lượt xem, số từ, tag, rồi giới thiệu ngay trang đầu. Giới thiệu dài nối sang trang sau bằng phím cứng hoặc hai nút "← Trang trước" / "Trang sau →". "Đọc ngay / Yêu thích / Mục lục / Tải chữ" ghim ở đáy, không đổi vị trí giữa các trang.
- Danh sách truyện: mọi khung cao bằng nhau; tên đúng 2 dòng (dài hơn kết thúc bằng "…", mở truyện thấy đủ). Tủ sách đưa "+N mới" xuống dòng trạng thái. Mới cập nhật/Tìm kiếm xếp ♡ và ↓ chồng nhau bên phải, phần chữ còn lại cho chương mới nhất, trạng thái và ngày.
- Giới thiệu ngắn cũng bắt đầu ngay dưới tiêu đề và ngắt theo dòng, không bị đẩy cả đoạn sang trang sau.
- Danh sách tập/chương và giao diện điện thoại không đổi.

## Kiểm chứng

- JVM: `PageBreaks` trang đầu ngắn hơn, mốc vẫn là ranh giới trang, dòng quá cao không lặp vô hạn.
- Giả lập S4/điện thoại (`FixtureJourneyTest`, ca `s4-display` và kiểm tra bảng): chữ đen/trắng có làm mịn (cả chữ đọc, không viền), toàn màn, ô giờ/pin, khung làm mới, đếm trang tự làm mới, đóng thanh khi khóa (không đóng khi hộp thoại của app đang mở), trình đọc không dòng đầu và có tên chương ở trang đầu, các hàng cài đặt không bị cắt, Back từ trình đọc không hỏi thoát. Điện thoại: không có ô trạng thái S4.
- Chưa kiểm bằng máy: độ chớp thực tế khi kéo thanh hệ thống lúc khóa; chủ sở hữu xác nhận trên S4.
