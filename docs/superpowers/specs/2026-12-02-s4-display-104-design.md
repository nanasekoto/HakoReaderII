# Thiết kế 1.0.4 — Tối ưu hiển thị cho màn Xteink S4

Ngày: 2026-12-02 · Trạng thái: **chờ người dùng duyệt** · Beads: `hakoapp-8cm`

## 1. Mục đích

Người dùng đọc truyện hằng ngày trên Xteink S4 (e-ink 4,3", 480×800, 219 dpi). Mục tiêu không phải "đẹp hơn" mà là **tối ưu cho phần cứng**:

- màn nhỏ, PPI thấp, ít mức xám, hệ thống bật dither;
- tiết kiệm điện (trên e-ink, điện tốn chủ yếu khi vẽ lại màn);
- tận dụng toàn bộ màn hình;
- đưa giờ, pin và nút làm mới màn vào trong app cho gọn;
- khi khóa cảm ứng (bỏ túi), vuốt không gọi được thanh hệ thống.

Bố cục lại các màn danh sách (gộp 3 kiểu dòng truyện, 3 kiểu đầu trang, sắp lại Trang chủ) **không thuộc 1.0.4**. Đó là bản 1.0.5, thiết kế riêng sau khi 1.0.4 chạy ổn, dựa trên các quy tắc ở mục 3.

## 2. Số đo trên máy thật (2026-12-02)

Đo bằng app thử `tools/s4-probe` (nhánh `spike/s4-display-probe`), người dùng nhìn bằng mắt trên S4.

| Hạng mục | Kết quả |
| --- | --- |
| Phần cứng | Rockchip RK3326, bộ điều khiển e-ink Wetao, `sys.eink.dither=1`, density 1,36875 |
| Mức xám | Giá trị < ~100/255 đều hiện **đen**; > ~220/255 đều hiện **trắng**. Phân biệt được khoảng 15 mức ở giữa (dải 13–27/32) |
| Nền đánh dấu | Tốt nhất xám 26/32 (≈ #CECECE). Chữ trên nền tách kém hơn chữ trên trắng |
| Chữ đọc (Tinos) | Không khử răng cưa. 22sp: **F** (tô thêm viền 0,5px) đọc tốt nhất; **E** (0,3px) mảnh, rõ nhất. 18sp: B (không viền) đều |
| Chữ giao diện (Liberation Sans) | Không khử răng cưa, kiểu B. **14sp** (ở 15sp dấu chồng như "Nguyễn" vẽ xấu) |
| Nét kẻ, biểu tượng | Không khử răng cưa. Ngang 1px, chéo 2px, tròn 1px, ô bo 1px; ô bo nhấn mạnh: khử răng cưa 1,5px |
| Toàn màn hình | `WindowInsetsController.hide(statusBars|navigationBars)` chạy: vùng app 480×748 → 480×800 (+52px, +7%) |
| Làm mới màn | Tự vẽ một lớp **đen 250 ms rồi trắng 250 ms** phủ cả cửa sổ: xóa hết bóng mờ. `ENoteSetting.setEpdFullModeOnce` gọi được nhưng **không** xóa bóng mờ. Tín hiệu `com.wetao.screen_full_refresh`, `com.flash.force_epd_full` bị hệ thống chặn |
| Khóa vuốt | `ENoteSetting.setStatusbarPanelLock` **không dùng được** (lỗi ghi cài đặt bảo mật, kể cả khi cấp đủ quyền qua adb). Cách dùng được: khi khóa, mỗi lần cửa sổ mất tiêu điểm thì gửi `ACTION_CLOSE_SYSTEM_DIALOGS` và gọi `StatusBarManager.collapsePanels()` (quyền thường `EXPAND_STATUS_BAR`): bảng thông báo bị đóng sau ~10 ms. Bảng **vẫn có thể lóe lên** một thoáng rồi tự đóng; không ngăn được hoàn toàn với app thường |

## 3. Quy tắc hiển thị S4 (đưa vào `docs/DESIGN.md`)

1. **Ba tông màu** cho giao diện: đen `#000`, xám đánh dấu `#CECECE` (chỉ làm nền dòng đang chọn hoặc nút đang bật, dùng ít), trắng `#FFF`. Không dùng xám làm màu chữ: xám đậm hiện thành đen, xám nhạt mất chữ. Mọi chỗ đang dùng xám trên S4 (ví dụ `rgb(80,80,80)` ở chân trình đọc, chữ phụ xám ở danh sách) đổi thành đen; phân cấp bằng cỡ chữ và độ đậm, không bằng màu.
2. **Chữ không khử răng cưa** trên S4 (cả `TextView` lẫn `Paint`). Chữ đọc: cỡ ≥ 20sp mặc định kiểu F (viền 0,5px), có tùy chọn "Mảnh" (E, 0,3px); cỡ < 20sp kiểu B. Chữ giao diện: 14sp kiểu B làm cỡ chuẩn.
3. **Nét kẻ, biểu tượng không khử răng cưa**: ngang/dọc/tròn/bo góc 1px, chéo 2px. Ngoại lệ duy nhất: viền ô bo nhấn mạnh khử răng cưa 1,5px.
4. **Toàn màn hình** trên S4: ẩn thanh trạng thái và thanh điều hướng của hệ thống ở mọi màn của app.
5. **Không vẽ lại khi màn đứng yên.** Không có bộ đếm giờ nào vẽ lại màn. Giờ và pin chỉ cập nhật khi màn đổi vì lý do khác (lật trang, chuyển màn, mở menu). Ngoại lệ đã có: phần trăm tải chương được cập nhật trong lúc đang tải, và chỉ ô chữ đó được vẽ lại.
6. Giữ nguyên 8 nguyên tắc S4 đang có trong `docs/DESIGN.md`.

Layout K60 (điện thoại) **không đổi**: mọi thay đổi chỉ áp dụng khi `DeviceProfile.eink()` đúng.

## 4. Thay đổi trong 1.0.4

### 4.1 Toàn màn hình và thanh trạng thái riêng của app

- Mọi Activity/Dialog của app trên S4 chạy toàn màn hình (rule 4). Dialog (Cài đặt, menu, hộp xác nhận) cũng không làm thanh hệ thống hiện lại.
- **Màn danh sách, chi tiết, cài đặt: không thêm dòng mới.** Giờ, pin và nút **làm mới màn** (vùng bấm 48dp) gộp vào chính dòng tiêu đề đang có. Bỏ dòng kỹ thuật "Thư viện sẵn · chuẩn bị …ms"; dòng mô tả phụ (ví dụ "Lịch sử đọc dùng chung · 14 bộ") gộp vào bộ đếm trang ở chân. Mỗi màn danh sách được thêm khoảng một dòng truyện.

```text
Hiện tại (1.0.3)                    1.0.4
┌──────────────────────────────┐   ┌──────────────────────────────┐
│⟳        15:23        ⚡100   │   │Vừa đọc  15:23 87% [⟳][⌂][⋯] │
│Vừa đọc        [⌂] [🕓] [⋯]  │   │…danh sách…                   │
│Lịch sử đọc dùng chung · 14 bộ│   │                              │
│Thư viện sẵn · chuẩn bị 0ms   │   │                              │
│…danh sách…                   │   │Trang 1 · 1–6 / 14            │
```

  Khi tiêu đề dài không đủ chỗ cho giờ/pin, tiêu đề xuống dòng (không cắt chữ, rule S4 số 4); giờ/pin không bao giờ bị bỏ.

- **Trình đọc: kiểu A "một dòng chân"** (người dùng chọn 2026-12-02).
  - Bỏ dòng đầu trang hiện có (tên truyện/chương, 16dp) và thanh hệ thống: chữ bắt đầu từ mép trên (trừ lề trên). Thêm khoảng 2 dòng chữ mỗi trang ở cỡ 22sp.
  - Một dòng chân duy nhất, chữ 12sp đen: trái `12/23`, giữa `15:23 · 87%`, phải `Còn 98 ch`. Khi đang khóa cảm ứng thêm `Khóa` trước giờ. Khi đang tải chương, phần giữa thành `Tải 45%`. Ký hiệu "Ⅱ" bỏ.
  - Tên chương hiện **một lần ở trang đầu mỗi chương** (đậm, cỡ chữ đọc), không lặp ở các trang sau. Tên truyện và tên chương đầy đủ xem trong menu trình đọc.
  - Trang cuối chương không chừa nửa dòng trống: dòng cuối khít trên dòng chân. Kiểm trên máy thật; nếu phân trang hiện tại đã khít thì giữ nguyên.
  - Lề trái/phải đã chỉnh được trong Cài đặt (`margin`); giữ nguyên, không đổi mặc định.
  - Nút làm mới màn nằm trong menu trình đọc.

```text
┌────────────────────────────┐
│Chương 94. Muốn hết tự ti…  │  ← chỉ ở trang đầu chương
│chữ chữ chữ chữ chữ chữ chữ │
│…                           │
│12/23     15:23 · 87%  Còn 98 ch│
└────────────────────────────┘
```

### 4.2 Làm mới màn (xóa bóng mờ)

- Một hàm dùng chung: phủ cửa sổ hiện tại bằng lớp đen 250 ms, đổi sang trắng 250 ms, gỡ lớp. Chặn chạm trong 500 ms đó.
- Gọi khi: bấm nút làm mới (dòng trạng thái hoặc menu trình đọc); và **tự động sau mỗi N lần lật trang** trong trình đọc.
- Cài đặt mới trong "Hiển thị & thao tác đọc": "Tự làm mới màn sau: Tắt / 5 / 10 / 20 trang", mặc định **10** (bằng giá trị trình đọc của hãng `sys.wetao.reader.fullmode_cnt=10`).

### 4.3 Khóa cảm ứng chặn vuốt gọi thanh hệ thống

- Giữ cách khóa/mở hiện có (giữ Âm lượng lên ~700 ms, `TOUCH_LOCK_101`).
- Khi đang khóa: thêm quyền thường `EXPAND_STATUS_BAR`; khi cửa sổ mất tiêu điểm mà không phải do app tự mở cửa sổ khác, gửi `ACTION_CLOSE_SYSTEM_DIALOGS` và gọi `collapsePanels()` qua reflection; khi thanh hệ thống hiện lại thì ẩn lại (giới hạn tối đa 2 lần/giây).
- Giới hạn ghi rõ cho người dùng trong `docs/USER_GUIDE.md`: bảng thông báo có thể lóe lên một thoáng rồi tự đóng.

### 4.4 Vẽ chữ và nét theo số đo

- Áp dụng rule 1–3 cho: trình đọc (`NativeReader`), danh sách (`BookUi`, `PagedBookList`), các nút biểu tượng (`IconButton`), menu, cài đặt.
- Thêm cài đặt "Độ đậm chữ đọc: Vừa (mặc định) / Mảnh".

### 4.5 Sửa lỗi từ đợt rà soát

1. Cài đặt › Hiển thị: dòng "Khoảng cách đoạn" bị thanh Trước/Sau che (nút −/+ chỉ còn 13px). Không được cắt: chia trang đủ chỗ.
2. Cài đặt: ẩn Trước/Sau khi chỉ có 1 trang; bỏ trùng "Quay lại" và "Đóng" (giữ một).
3. Menu trình đọc: 12 nút chỉ có biểu tượng → thêm chữ ngắn dưới biểu tượng (cỡ 12sp) hoặc chuyển thành danh sách có chữ; quyết định khi làm, theo rule chiều cao 48dp.
4. Trang chủ: "Mới cập nhật" và "Cập nhật" dùng hai biểu tượng khác nhau.
5. (Đã gộp vào 4.1) Dòng kỹ thuật "Thư viện sẵn · chuẩn bị 0ms" chuyển vào Báo cáo.
6. Menu "⋯" có tiêu đề.
7. Kiểm lại: Back từ trình đọc có hiện ngay hộp "Thoát ứng dụng?" không; nếu có thì Back từ trình đọc chỉ về màn trước.

## 5. Cách làm đã cân nhắc

| Cách | Đánh đổi | Chọn |
| --- | --- | --- |
| 1. Đo trước rồi làm theo số đo | Mất thêm 2 vòng đo, nhưng mọi quyết định có số liệu | **Người dùng chọn** |
| 2. Làm theo thông số e-ink chung | Nhanh hơn; sai ở đúng những chỗ đã đo ra khác (dither, lệnh hãng không xóa bóng mờ, khóa thanh của hãng không dùng được) | Bỏ |
| 3. Chỉ gom giờ/pin/làm mới + toàn màn | Nhỏ nhất, không tối ưu chữ và nét | Bỏ |

## 6. Kiểm chứng

- Test tự động (CI): thêm vào `FixtureJourneyTest` cho cấu hình S4: chữ và nét không khử răng cưa; không còn màu chữ xám; dòng tiêu đề danh sách có giờ, pin, nút làm mới và không còn dòng "chuẩn bị …ms"; trình đọc không còn dòng đầu, chân có trang/giờ/pin/số chương còn lại, tên chương chỉ ở trang đầu chương, số dòng mỗi trang tăng so với 1.0.3; toàn màn hình (cửa sổ cao 800px trên giả lập S4); làm mới màn chặn chạm 500 ms rồi gỡ lớp; khóa cảm ứng gọi đóng bảng thông báo khi mất tiêu điểm; Cài đặt Hiển thị không còn hàng bị cắt. Giả lập điện thoại: layout không đổi so với 1.0.3.
- Trên S4 thật (người dùng xác nhận): chụp trước/sau các màn đã rà; đọc 30 phút xem bóng mờ và độ dễ đọc; bỏ túi khi khóa.
- Điện: so % pin sau 30 phút đọc cùng điều kiện giữa 1.0.3 và 1.0.4 (ghi `UNVERIFIED` nếu không đo được chặt chẽ).

## 7. Quyết định của Claude (người dùng xem lại)

- Chữ giao diện 14sp (người dùng phân vân 14/15; 14 vẽ dấu tốt hơn).
- Chữ đọc mặc định F, có tùy chọn E.
- Tự làm mới sau 10 trang, có thể tắt.
- Trình đọc kiểu A là người dùng chọn; các chi tiết (chân 12sp, tên chương chỉ ở trang đầu chương, mô tả phụ của danh sách gộp vào bộ đếm trang) là Claude đề xuất.
- Nền đánh dấu `#CECECE` chỉ dùng cho dòng "đang đọc" trong Mục lục và nút đang bật.

## 8. Để người làm tự quyết

- Cách tổ chức mã (hàm vẽ dùng chung, chỗ đặt hằng màu), miễn là không đổi layout K60.
- Có tách một phần `MainActivity.java` khi sửa không (`hakoapp-bo3`) — chỉ khi cần cho thay đổi này.

## 9. Sau 1.0.4

- Xóa `tools/s4-probe`, workflow `s4-probe.yml` và nhánh `spike/s4-display-probe`; gỡ app "Đo màn S4" khỏi S4.
- Thiết kế 1.0.5: thống nhất dòng truyện, đầu trang, Trang chủ.
