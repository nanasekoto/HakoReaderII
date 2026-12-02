# Hako Pocket (HakoReaderII) — hướng dẫn cho Claude

Trả lời người dùng bằng tiếng Việt. Quy tắc gốc nằm ở các file dưới; file này chỉ là bản đồ và không thay thế chúng.

@AGENTS.md

Đọc trước khi đổi hành vi: [docs/OPERATING_RULES.md](docs/OPERATING_RULES.md), [docs/ARCHITECTURE_INVARIANTS.md](docs/ARCHITECTURE_INVARIANTS.md). Đổi giao diện: [docs/DESIGN.md](docs/DESIGN.md). `docs/history/` và các file `*_07xx.md`, `*_0xxx.md` là lịch sử, không phải cấu hình hiện tại.

## Ứng dụng

- Android Java thuần, package `vn.nanase.hako`, min 26 / target 34, APK ARM32 (`armeabi-v7a`).
- Phiên bản duy nhất: `version.properties` (`VERSION_CODE`, `VERSION_NAME`). Engine Gecko cố định: `gecko-version.txt`.
- Hai thiết bị, hai layout riêng, chung dữ liệu: **Xteink S4** (e-ink, chỉ chữ, Gecko cho nguồn web) và **Redmi K60** (ảnh màu, System WebView).
- Server đồng bộ duy nhất: repo `HakoReaderServer` (Ubuntu `nana@192.168.1.10`).

## Bản đồ mã (`app/src/main/java/vn/nanase/hako/`)

| Khu vực | File |
| --- | --- |
| Màn hình chính, điều hướng, phần lớn UI (≈2.200 dòng) | `MainActivity.java` |
| Đọc offline native, phân trang | `NativeReader.java`, `PageBreaks.java`, `RenderedPage.java`, `ReadingNavigation.java` |
| Danh sách truyện, kệ | `PagedBookList.java`, `ListPaging.java`, `BookUi.java`, `Shelf*.java` |
| Hồ sơ thiết bị S4/K60 | `DeviceProfile.java` |
| Dữ liệu, SQLite v3 | `Store.java`, `Repository.java`, `LibraryState.java` |
| Đồng bộ vị trí | `ReadSync.java`, `ContentAnchor.java` |
| Tải chương | `DownloadService.java`, `Download*.java`, `FetchPolicy.java` |
| Gecko / web | `Gecko*.java`, `assets/gecko-bridge/`, `assets/extract.js` |

UI dựng bằng code Java, không có `res/layout`. Tra trước khi đọc: `grep -n "class \|void " <file>` rồi đọc đúng khoảng dòng; không đọc trọn `MainActivity.java`.

## Kiểm thử và build

- Test JVM + JS: `bash test.sh` (cần JDK 17 + Node). Thêm: `node tests/report-relay-test.cjs`, `node tests/read-button-test.cjs`.
- Build release: `bash build.sh` (Gradle 9.3.1, AGP 9.1.0, SDK 36). Chi tiết: [docs/BUILDING.md](docs/BUILDING.md).
- **Máy Windows hiện tại và server Ubuntu chưa có JDK/Gradle.** Bản phát hành trước được build qua GitHub Actions (`.github/workflows/`). Nếu không build được tại chỗ thì ghi `UNVERIFIED`, không được ghi là đã đạt.
- Kiểm trên S4 thật: skill `/hako-s4-check` (adb trên máy Windows; S4 serial `SA4B03CN2608082929X`). JVM/emulator không chứng minh hành vi trên S4.

## Phát hành (tóm tắt BUILDING.md)

1. Tăng `VERSION_CODE` và `VERSION_NAME`. Không hạ versionCode, không đổi khóa ký: cài đè phải giữ dữ liệu.
2. Lên server: upload vào `/mnt/media/hako-reader/releases/pocket-<ver>.apk.upload`, kiểm SHA256, thay nguyên tử `pocket.apk`, ghi `pocket-version.txt` và `pocket-<ver>.SHA256.txt`. Mẫu script: `~/publish_layout_103.py` trên server.
3. Cài đè lên S4, đối chiếu hash S4 = server = bản build.
4. Bản build GPT cũ nằm ở `D:\GPT\Projects\g-p-6ac56688513c81919866b191fbed8b74\deliverables\` (lối tắt `D:\GPT\Latest`).

## Nơi lưu thông tin

| Loại | Nơi |
| --- | --- |
| Quy tắc bắt buộc | `AGENTS.md`, `docs/OPERATING_RULES.md`, `docs/ARCHITECTURE_INVARIANTS.md` |
| Quyết định giao diện | `docs/DESIGN.md` |
| Việc cần làm | Beads, prefix `hakoapp` (`bd ready`, `bd create`, `bd close`) |
| Ghi chép mỗi bản phát hành | `CHANGELOG.md` + `docs/<CHỦ_ĐỀ>_<ver>.md` |
| Dữ liệu người dùng, khóa ký, phiên | Không bao giờ đưa vào Git |

## Không tự làm

- Commit, push, phát hành APK lên server, cài APK lên S4 khi chưa được yêu cầu.
- Làm việc trực tiếp trên `main`: dùng nhánh `feature/...` hoặc `fix/...`.
- Xóa dữ liệu app, gỡ app, `pm clear`, hạ phiên bản, đổi package hoặc chữ ký.
