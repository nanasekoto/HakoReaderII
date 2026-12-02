---
name: hako-s4-check
description: Use when checking whether the Xteink S4 runs the right Hako Pocket version, comparing the APK on the S4 with the Ubuntu server release, a local or GPT build, or GitHub tags, taking an S4 screenshot before/after a UI change, or installing a new Pocket APK onto the S4 - "S4 đúng phiên bản chưa", "kiểm tra bản build", "chụp màn S4", "cài đè S4".
---

# Kiểm tra Hako Pocket trên S4

Một script so bốn nguồn bằng **SHA256 của file APK**, không chỉ so số phiên bản: S4 (adb), server Ubuntu (ssh), file APK trên máy (tùy chọn) và tag GitHub.

## Lệnh

Chạy từ gốc repo (bản local: `D:\GPT\Projects\g-p-6ac56688513c81919866b191fbed8b74\HakoReaderII-bridge`). Gọi được từ PowerShell hoặc Bash (`/d/...`):

```powershell
python -I .claude\skills\hako-s4-check\scripts\s4_check.py status
python -I .claude\skills\hako-s4-check\scripts\s4_check.py status --apk <đường dẫn APK>
python -I .claude\skills\hako-s4-check\scripts\s4_check.py screenshot --out <file.png>
python -I .claude\skills\hako-s4-check\scripts\s4_check.py install --apk <đường dẫn APK>
```

| Lệnh | Làm gì | Ghi dữ liệu? |
| --- | --- | --- |
| `status` | In JSON: phiên bản, mã hash từng nơi, `verdict` | Không |
| `screenshot` | Chụp màn S4 ra PNG | Chỉ file PNG trên máy |
| `install` | `adb install -r` (giữ dữ liệu), chặn khi versionCode thấp hơn, so hash sau khi cài | **Có, chỉ chạy khi người dùng yêu cầu cài** |

Mặc định: S4 `SA4B03CN2608082929X` (cắm USB vào máy Windows, không phải server), server `nana@192.168.1.10` với khóa `~/.ssh/hako-reader-deploy`, thư mục phát hành `/mnt/media/hako-reader/releases`. Đổi bằng `--serial`, `--host`, `--key`.

## Đọc kết quả `status`

| Trường `verdict` | Ý nghĩa |
| --- | --- |
| `same_hash` | Danh sách nơi có APK giống hệt từng byte (cần ít nhất 2 nơi, nếu không là `null`). Đây là bằng chứng chính. |
| `hash_mismatch: true` | Có ít nhất hai nơi khác file: nói rõ nơi nào lệch, đừng kết luận "đúng phiên bản" |
| `versions_agree` | Các số phiên bản **đọc được** trùng nhau. Giá trị `null` bị bỏ qua, nên `true` không có nghĩa đã đọc versionCode của file local |

"Bản server phát hành" là `releases/pocket.apk` (file điện thoại tải về) cùng `pocket-version.txt`. Các file `pocket-X.Y.Z.apk` là bản lưu theo phiên bản.
| `missing` | Nơi không đọc được (S4 chưa cắm, ssh lỗi…): ghi `UNVERIFIED` cho nơi đó |

Mã thoát 0 khi mọi nơi khớp và không thiếu nơi nào; 1 trong mọi trường hợp còn lại.

GitHub chỉ có tag, không có hash: "khớp GitHub" nghĩa là cùng số phiên bản, không phải cùng file.

## Lỗi thường gặp

- **S4 không thấy trong adb:** chưa cắm, chưa bật USB debugging, hoặc chưa bấm cho phép trên S4. Đừng chuyển sang kiểm qua server: S4 cắm vào máy Windows.
- **Ảnh chụp đen hoặc mã thoát 2:** S4 đang ngủ. Nhờ người dùng bấm nút nguồn, không tự đánh thức bằng `input keyevent`.
- **`local_apk.versionName` là null:** máy không có `aapt`; vẫn so được hash, ghi rõ chưa đọc versionCode của file.
- **Bản build do GPT làm (D:\GPT):** bản mới nhất là `D:\GPT\Latest\Hako-1.0.3\Hako-Pocket-APK-3\Hako-Pocket-1.0.3.apk` (`Latest\Hako-1.0.3` là liên kết tới `D:\GPT\Projects\g-p-6ac56688513c81919866b191fbed8b74\deliverables\Hako-1.0.3\`). Các bản trước 1.0.3 ở `D:\GPT\Archive\2026-10-29\Hako-old-releases\`. Bản build mới sau này ở `build/deliver/Hako-Pocket-<ver>.apk` trong repo.
- **`install` không bao giờ dùng `-d` (hạ cấp), `pm clear` hay gỡ app:** mất dữ liệu đọc. Khi bị chặn vì versionCode thấp, báo người dùng, không tìm cách vượt.

## So sánh giao diện trước và sau

1. `screenshot --out before.png` trước khi cài bản mới.
2. Cài theo yêu cầu, mở đúng màn đó trên S4 (người dùng thao tác).
3. `screenshot --out after.png`, đặt cạnh nhau và ghi quyết định vào `docs/DESIGN.md`.
