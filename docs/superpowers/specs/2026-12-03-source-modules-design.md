# Thiết kế — Nguồn truyện dạng module (Hako, web khác, truyện riêng)

Ngày: 2026-12-03 · Trạng thái: **chờ người dùng duyệt** · Nền: nhánh `feature/s4-display-104` (PR #18, chưa merge) · Chưa sửa mã.

## 1. Mục đích

Người dùng nói: *"sau này tôi muốn thêm con đường có thể bỏ truyện riêng vào đọc, thêm vài đường cho những trang web khác ngoài hako nữa nên phải chừa đường ra trước, tất cả nên chỉ là module"*.

Hôm nay app chỉ biết Hako: cách nhận diện truyện, mục lục, tải chương, tủ sách và đánh dấu đã đọc đều gọi thẳng `HakoParser`/`ServerSource`/`GeckoClient` từ `Repository` và `MainActivity`. Mục tiêu là **chừa đường**: mỗi nguồn truyện là một module sau cùng một giao diện, để sau này thêm

1. trang web truyện khác ngoài Hako;
2. truyện riêng của người dùng, ví dụ bản dịch tiếng Việt xuất ra từ app dịch light novel trên máy tính.

Tủ sách, yêu thích, trình đọc, tải nền, đồng bộ vị trí giữa các máy không cần biết truyện đến từ nguồn nào.

**Mục tiêu**
- Một giao diện `BookSource` duy nhất; Hako là module đầu tiên.
- Giai đoạn 1 chỉ "bọc" Hako sau giao diện đó: **không đổi hành vi**, không đổi dữ liệu, toàn bộ test hiện có giữ xanh.
- Thêm nguồn mới về sau = thêm một file module + đăng ký, không sửa trình đọc hay tủ sách.

**Không làm (non-goals)**
- Không viết nguồn web thứ hai hay chức năng nhập truyện riêng trong giai đoạn 1.
- Không tải module từ ngoài (plugin APK, script tải về). Module là code Java nằm trong app.
- Không đổi giao diện màn hình ở giai đoạn 1.

**Coi là hỏng dù chạy được (anti-goals)**
- Đổi schema SQLite v3, đổi ID truyện/chương hay đường cache `files/chapters/<id>/content.html` — mất tiến độ đọc trên S4.
- Nguồn offline (truyện riêng) khởi động Gecko/WebView. Bất biến hiện hành: đọc offline không khởi browser.
- Hako chạy chậm hơn hoặc mất bước bảo vệ cũ (kiểm nội dung, scope trước priority, ACK vị trí…).

## 2. Ràng buộc

- Không có JDK trên máy Windows lẫn server; build và test chạy trong GitHub Actions `build.yml` (JVM `test.sh` + emulator S4 và điện thoại).
- Giữ `vn.nanase.hako`, khóa ký, SQLite v3, ID và đường cache (AGENTS.md, ARCHITECTURE_INVARIANTS.md).
- `StoryInfo` và `Store.dir()` chỉ nhận ID khớp `[a-z0-9-]+`.
- Không làm yếu test. Không hạ phiên bản/gỡ app trên máy.
- K60 không ưu tiên nhưng không được làm hỏng (cùng code dữ liệu).
- `MainActivity.java` ~200 KB và đang được PR #18 sửa nhiều → giai đoạn 1 nên chạm `MainActivity` ít nhất có thể.

## 3. Hiện trạng: Hako nằm ở đâu

Dữ liệu trong `Store` **đã gần như trung lập**: bảng `books(id,title,url,current,pos,fraction,followed,pinned,…)`, `chapters(id,book,title,url,ord,ready,error)`, `read_chapters(id)`, file chương `files/chapters/<chapterId>/content.html`. Trình đọc (`NativeReader`, `PageBreaks`, `ContentAnchor`) chỉ đọc file HTML đã làm sạch. Phần dính Hako là **cách lấy dữ liệu và cách đặt ID**:

| Việc | Code hiện tại (Hako) |
| --- | --- |
| Nhận diện URL → ID | `HakoParser.storyId/chapterId/storyUrl/normalize/isOrigin`. ID dạng `truyen-123`, `ai-dich-45`, `sang-tac-6`; chương `truyen-123-789` (`<loại>-<số truyện>-<số chương>`) |
| Danh sách truyện / tìm kiếm | `MainActivity.searchStories` → `onlineList(…, ORIGIN+"/tim-kiem?keywords=…")` → `HakoParser.storyList`; `ServerSource.discover` |
| Tủ sách (theo dõi) | `Repository.importShelf` → `/ke-sach` nhiều trang, `HakoParser.shelf/shelfPages/shelfUpdateOrder`, hoặc `ServerSource.shelf` |
| Thêm truyện + mục lục | `Repository.add(url)`, `Repository.catalog(book, force)` → `ServerSource.catalog` hoặc `HakoParser.title/chapters` trên trang truyện; `StoryInfo.parse/prepared` |
| Tải nội dung chương | `Repository.downloadChapter` → `ServerSource.download/pack` hoặc `RenderedPage.chapter` (Gecko S4 / WebView K60) → `HakoParser.content`, `validContent`, ảnh qua `imageFetchUrl/imageAllowed/offlineImageName` |
| Lấy trang thô | `Repository.fetch/page/pageAt` (server → Gecko/WebView) |
| Đánh dấu đã đọc trên web nguồn | `ReadSync.web` (interface nhỏ có sẵn!): `catalog` + `action("read:<số>")` trên `/ke-sach`; `ReadSync.observeShelf` |
| Đăng nhập, cookie, đổi tên miền | `GeckoBrowserActivity`/`SystemBrowserActivity`, `HakoParser.ORIGIN`, `autoSiteOrigin`, `Store.rebase(origin)`, nhập lịch sử đọc trong `MainActivity` (onActivityResult) |
| Đồng bộ vị trí giữa các máy | `ServerBridge`, `RelayClient`, `ContentUpload` — dùng ID truyện/chương, **không** phụ thuộc Hako trừ `offlineImageName/imageAllowed` |

Đếm lời gọi `HakoParser.`: `MainActivity` 39, `Repository` 30, `Store` 20, `ServerSource` 9, các file Gecko ~11, còn lại lẻ tẻ.

Có hai loại "đồng bộ" khác nhau, thiết kế giữ tách:
- **Đồng bộ giữa máy** (S4 ↔ K60 qua server Ubuntu): của app, dùng chung cho mọi nguồn.
- **Báo đã đọc về trang nguồn** (bấm "đọc" trên kệ Hako): năng lực riêng của từng nguồn, nguồn nào không có thì bỏ qua.

## 4. Các cách đã cân nhắc

**A. Giao diện Java + bộ đăng ký trong app, định tuyến theo tiền tố ID (đề xuất).**
`BookSource` là interface; `Sources` giữ danh sách module và trả module theo ID truyện hoặc URL. ID Hako giữ nguyên (`truyen-`, `ai-dich-`, `sang-tac-` thuộc Hako); nguồn mới dùng tiền tố riêng (`local-…`, `<mã web>-…`). Không đổi schema, không di trú dữ liệu.
Đổi lại: phải giữ quy ước tiền tố không trùng; mỗi nguồn mới vẫn cần build APK mới.

**B. Thêm cột `source` vào bảng `books`.** Rõ ràng hơn về dữ liệu, nhưng đổi schema v3 (bị cấm trong bất biến) và phải di trú dữ liệu trên S4. Loại.

**C. Mọi nguồn đi qua server Ubuntu; app chỉ nói chuyện với server.** Server đã chuẩn bị nội dung Hako (`/v3/pocket/...`), nên nguồn mới và truyện riêng có thể đều làm ở server, app chỉ có một "nguồn server". Gọn cho app, nhưng S4 mất khả năng đọc nguồn trực tiếp khi không có server, và Hako hiện vẫn có đường trực tiếp (Gecko) phải giữ. Không chọn làm khung chính, nhưng **giữ làm một cách vận chuyển bên trong module** (xem 5.4): một module có thể lấy dữ liệu từ server.

**D. Plugin ngoài (APK phụ/JS tải về).** Linh hoạt nhất nhưng thêm bảo mật, ký, IPC; quá mức cho một người dùng. Loại.

→ Chọn **A**, có thêm "server" làm cách vận chuyển tùy chọn của từng module (lấy phần tốt của C).

## 5. Thiết kế

### 5.1 Giao diện

Gói mới `vn.nanase.hako.source`:

```java
public interface BookSource {
  String id();                      // "hako", "local", ...
  String label();                   // tên hiện cho người dùng
  Set<Capability> capabilities();   // SEARCH, SHELF, LOGIN, REMOTE_READ_MARK, IMAGES, NEEDS_BROWSER
  boolean ownsBookId(String bookId);
  String bookIdForUrl(String url);  // "" nếu không phải của nguồn này
  String chapterIdForUrl(String url);

  List<BookLink> search(Context c, String query) throws Exception;      // SEARCH
  ShelfResult shelf(Context c, ShelfRequest r) throws Exception;         // SHELF (danh sách theo dõi)
  Catalog catalog(Context c, Store.Book book, boolean force) throws Exception; // thông tin + mục lục
  ChapterContent chapter(Context c, Store.Chapter ch, boolean force, boolean imagesOnly) throws Exception;
  void markRead(Context c, Store.Book book, String chapterId) throws Exception; // REMOTE_READ_MARK
}
```

- `BookLink` = `HakoParser.Link` hiện tại đổi chỗ (giữ các trường `info`, `latestKey`, `updatedAt`, `readButtonAvailable`); giai đoạn 1 có thể để `HakoParser.Link` kế thừa/alias để không phải sửa hàng chục chỗ.
- `Catalog` = tiêu đề, `StoryInfo`, danh sách chương theo thứ tự. Việc **ghi** vào `Store` (gộp mục lục, giữ chương cũ khi nguồn xóa — `CatalogPolicy.merge`) vẫn ở `Repository`, không ở module. Module chỉ trả dữ liệu.
- `ChapterContent` = HTML chương đã làm sạch + danh sách ảnh. Việc kiểm nội dung (`validContent`), ghi file, giới hạn dung lượng, ảnh nhỏ cho e-ink vẫn ở `Repository`/`Store` dùng chung.
- Năng lực không có thì gọi sẽ ném `UnsupportedOperationException`; UI hỏi `capabilities()` trước để ẩn nút (ví dụ truyện riêng không có "Tủ sách Hako", không có "Đăng nhập").

### 5.2 Bộ đăng ký và định tuyến

```java
final class Sources {
  static BookSource forBook(String bookId);  // theo tiền tố ID
  static BookSource forUrl(String url);      // nguồn đầu tiên nhận URL
  static List<BookSource> all();
}
```

Quy ước ID (không đổi dữ liệu cũ):

| Nguồn | Tiền tố truyện | Ví dụ chương |
| --- | --- | --- |
| Hako (giữ nguyên) | `truyen-`, `ai-dich-`, `sang-tac-` | `truyen-123-789` |
| Truyện riêng (sau) | `local-` | `local-<mã>-<số thứ tự>` |
| Web khác (sau) | mã ngắn riêng, ví dụ `w1-` | `w1-<mã>-<mã chương>` |

Tất cả khớp `[a-z0-9-]+` nên `Store.dir()` và `StoryInfo` dùng được ngay. Nguồn mới không được dùng ba tiền tố của Hako; có test JVM kiểm không trùng.

### 5.3 Phần nào chuyển đi đâu (giai đoạn 1)

| Hiện tại | Sau giai đoạn 1 |
| --- | --- |
| `HakoParser` | Giữ nguyên tên và vị trí (nhiều test và file Gecko dùng). Chỉ `HakoSource` và code riêng Hako gọi nó. |
| `ServerSource` (API `/v3/pocket/...`) | Giữ nguyên; trở thành cách vận chuyển nội bộ của `HakoSource`. |
| `Repository.add/catalog/importShelf/downloadChapter` | Giữ chữ ký công khai. Phần "lấy dữ liệu" (nhánh server → Gecko/WebView → parse) chuyển vào `HakoSource`; phần "ghi Store, khóa, hàng chờ, chống trùng, báo cáo" ở lại. |
| `Repository.fetch/page/pageAt` | Chuyển vào `HakoSource` (giữ hàm cũ ủy quyền để không vỡ lời gọi). |
| `ReadSync.web` | Cài đặt mặc định gọi `Sources.forBook(id).markRead/catalog`; Hako giữ đúng hành vi `read:<số>` trên `/ke-sach`. |
| `MainActivity.searchStories`, `addUrl` | Giai đoạn 1: chỉ đổi điểm vào (`Sources.forUrl`) nếu không xung đột PR #18; nếu xung đột thì để giai đoạn 2. |
| Đăng nhập, đổi tên miền, nhập lịch sử Hako | Ở lại code Hako (Gecko*/SystemBrowser*), gắn cờ `LOGIN`. Không tổng quát hóa sớm. |
| `ServerBridge`, `ContentUpload`, `RelayClient` | Không đổi. Chỗ gọi `HakoParser.offlineImageName/imageAllowed` đổi sang hàm chung ở `Store`/`IllustrationPolicy` ở giai đoạn 2 (không cần cho giai đoạn 1). |

### 5.4 Tủ sách, yêu thích, trình đọc vẫn trung lập thế nào

- **Trình đọc**: chỉ đọc `files/chapters/<id>/content.html` + vị trí neo nội dung. Không đổi. Truyện riêng ghi file đúng chỗ đó là đọc được, không cần browser.
- **Tủ sách/yêu thích**: dựa trên `books.followed`, `books.pinned`, `shelf_rank`. "Theo dõi" là khái niệm của nguồn có `SHELF` (Hako). Truyện riêng dùng `pinned` (yêu thích) và lịch sử đọc; nhập kệ Hako chỉ được đụng truyện Hako. **Điểm cần sửa khi có nguồn web thứ hai có kệ riêng**: `Store.replaceShelf` bỏ theo dõi mọi truyện `followed=1` không có trên kệ vừa tải, nên sẽ bỏ theo dõi nhầm truyện của web kia; phải lọc theo `HakoSource.ownsBookId`. Truyện riêng không dùng `followed` nên không bị ảnh hưởng. Giai đoạn 1 chưa có truyện nguồn khác nên không đổi hành vi.
- **Tải nền**: `DownloadScope`/`FetchPolicy`/hàng chờ giữ nguyên; chỉ bước "lấy chương" gọi `Sources.forBook(book).chapter(...)`. Truyện riêng đã có sẵn nội dung → module trả ngay, không mạng.
- **Đồng bộ giữa máy**: dùng ID nên tự chạy cho mọi nguồn. Truyện riêng cần máy kia cũng có truyện đó; nếu thiếu, máy nhận giữ vị trí (đúng quy tắc "máy nhận giữ locator trước khi có file").

### 5.5 Hướng cho hai loại nguồn sau này (chưa làm, để chừa đường)

**Truyện riêng (`LocalSource`)**: người dùng đã chốt **đi qua server Ubuntu**: app dịch đẩy gói truyện (ví dụ zip gồm `book.json` + `chapters/NNN.html`, hoặc EPUB) lên server; server liệt kê truyện riêng cho Pocket; Pocket tải mục lục + chương qua kết nối server hiện có. Không cần Gecko/WebView. Phần server (nơi nhận gói, API liệt kê) thuộc repo `HakoReaderServer`, thiết kế riêng. Module chép vào kho chương, đặt ID `local-…`, cờ năng lực chỉ có đọc (không `SEARCH`, `SHELF`, `LOGIN`, `NEEDS_BROWSER`). Nhập lại cùng truyện thì cập nhật chương, giữ vị trí đọc.

**Web khác**: một lớp `XxxSource` + parser riêng (như `HakoParser`), chọn cách vận chuyển: trực tiếp qua Gecko/WebView (dùng lại `GeckoClient.request`) hoặc qua server. Cookie theo từng origin đã có sẵn.

## 6. Kế hoạch theo giai đoạn

**Giai đoạn 0 — khóa hành vi trước khi dời code** (chỉ thêm test JVM, không đổi code app)
- Test định tuyến: mọi ID/URL Hako trong `ParserTest`, fixture QA được `HakoSource` nhận; tiền tố không trùng.
- Ghi baseline CI hiện tại của nhánh nền (số test đạt/không đạt theo tên).

**Giai đoạn 1 — bọc Hako sau giao diện, không đổi hành vi**
1. Thêm `source/BookSource`, `Sources`, các lớp dữ liệu nhỏ (`BookLink`, `Catalog`, `ChapterContent`, `Capability`).
2. Thêm `HakoSource`: dời phần lấy dữ liệu từ `Repository` (fetch/page, nhánh lấy mục lục, nhánh lấy chương, đọc kệ) vào đây, **giữ nguyên thứ tự server → trực tiếp, thông báo, Diagnostics, khóa**.
3. `Repository` gọi `Sources.forBook(...)`/`Sources.forUrl(...)` thay vì gọi thẳng; giữ mọi hàm công khai cũ.
4. `ReadSync.web` mặc định gọi qua `Sources`.
5. Không đổi `MainActivity` trừ khi PR #18 đã merge và chỗ sửa nhỏ.
- **Xong khi**: `test.sh` xanh như baseline; toàn bộ `tests/android` (gồm `FixtureJourneyTest`, `GeckoSmokeTest`, `SmokeTest`…) xanh trên cả emulator S4 và điện thoại trong `build.yml`; không đổi `version.properties` trừ khi phát hành; diff không đụng schema, ID, đường cache. Kiểm trên S4 thật bằng `/hako-s4-check` nếu cài thử (chỉ khi người dùng cho phép cài).

**Giai đoạn 2 — truyện riêng (đọc offline)**: `LocalSource` kéo truyện riêng từ server Ubuntu (cần API mới bên `HakoReaderServer`), nút theo `capabilities()`, test: nhập kệ Hako không đổi truyện `local-`, mở truyện `local-` không khởi Gecko. Cần người dùng chốt định dạng gói (mục 7).

**Giai đoạn 3 — một trang web thứ hai**: khi người dùng chọn trang cụ thể; viết parser + test fixture riêng; sửa `replaceShelf` lọc theo nguồn nếu trang đó có kệ.

## 7. Cần người dùng quyết định

1. ~~Truyện riêng đến máy bằng đường nào?~~ **Đã chốt (2026-12-03): qua server Ubuntu.** App dịch trên máy tính đẩy gói truyện lên server; Pocket kéo về như truyện Hako (dùng lại đường `ServerSource`/kết nối server sẵn có). Chép tệp trực tiếp vào S4 không làm ở giai đoạn 2.
2. **Định dạng gói xuất từ app dịch**: zip HTML + `book.json` (đề xuất, app dịch đã xuất HTML) hay EPUB.
3. **Trang web thứ hai cụ thể** là trang nào — chỉ ảnh hưởng giai đoạn 3.
4. ~~Thời điểm~~ **Đã chốt (2026-12-03):** người dùng xác nhận phần giao diện S4 (PR #18) đã xong. Giai đoạn 1 làm trên nhánh mới tách từ `main` **sau khi PR #18 được merge**, không làm trên `feature/s4-display-104`.

## 8. Quyết định do người thiết kế tự chọn (để người dùng soát)

- Định tuyến theo tiền tố ID, không thêm cột `source` (giữ SQLite v3).
- Module chỉ trả dữ liệu; ghi `Store`, kiểm nội dung, hàng chờ vẫn dùng chung ở `Repository`.
- Không đổi tên/chuyển `HakoParser` ở giai đoạn 1 để diff nhỏ và test cũ chạy nguyên.
- Đăng nhập/đổi tên miền giữ riêng cho Hako, chưa tổng quát hóa.
- Module biên dịch sẵn trong APK, không plugin ngoài.

## 9. Để lại cho người làm

- Ranh giới chính xác giữa "lấy dữ liệu" và "ghi Store" trong `Repository.importShelf` (đoạn dòng ~109–205 trộn cả hai, có `ReadSync.observeShelf` ở giữa) — tách sao cho thứ tự ghi prefs/Store không đổi.
- `HakoParser.Link` → `BookLink`: kế thừa hay alias, chọn cách ít diff nhất.
- Có cần `Store.rebase(origin)` biết nguồn không (hiện chỉ Hako đổi tên miền).

## 10. Ghi chú khi lập kế hoạch và làm giai đoạn 1 (2026-12-03)

Kế hoạch: `docs/superpowers/plans/2026-12-03-source-modules-phase1.md`. Các điểm lệch so với mục 5, đã chốt khi lập kế hoạch:

- Các lớp mới (`SourceRoutes`, `BookSource`, `Sources`, `HakoSource`) nằm trong gói `vn.nanase.hako`, không tách gói `.source`: các hàm của `ServerSource` là package-private, không mở rộng quyền truy cập.
- Giao diện giai đoạn 1 gồm `add`, `refreshCatalog`, `deliverChapter`, `chapterHtml`, `repairImages`, `markRead`. `HakoSource` vẫn tự ghi `Store` ở chỗ Hako đã làm (mục lục từ server ghi một lần). "Module chỉ trả dữ liệu" là đích cho nguồn mới, không phải việc của giai đoạn 1.
- Tủ sách (`importShelf`), tìm kiếm và `Repository.fetch/page/pageAt` giữ nguyên chỗ cũ: chỉ Hako dùng, có trạng thái riêng của `Repository` hoặc được `MainActivity` gọi. Sẽ dời khi có nguồn thứ hai cần.
- Chưa có danh sách năng lực (`Capability`): giao diện giai đoạn 2 mới cần.
- `Sources.forBook` trả Hako cho mọi ID trong giai đoạn 1 (kể cả ID lạ do server đưa về), để không truyện nào bắt đầu báo lỗi.
- Máy Windows có Java đi kèm Android Studio (JBR 25): test JVM và biên dịch thử với `android.jar` chạy được tại chỗ; CI `build.yml` vẫn là cổng kiểm chính.
