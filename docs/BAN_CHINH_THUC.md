# Bản chính thức: Google Play và APK dùng riêng

Workflow **Bản chính thức (Google Play + APK dùng riêng)** ở tab Actions tạo hai file ký bằng khóa riêng của bạn:

| File | Dùng để | Khác biệt |
| --- | --- | --- |
| `DichGame-Play.aab` | Tải lên Google Play | Nhắm Android 16 (API 36). Không có bộ tự cập nhật, không có quyền cài APK (Play cấm hai thứ này). |
| `DichGame-rieng.apk` | Cài trực tiếp để dùng riêng | Giống bản thường, có bộ tự cập nhật. |

Cả hai nhắm API 36, cùng `versionCode` (`100020 + số lần chạy`, luôn tăng, lớn hơn mọi bản dựng thường) và cùng khóa ký.

## 1. Tạo khóa ký (làm một lần)

Khóa cũ trong repo đã lộ công khai, workflow từ chối ký bằng nó. Tạo khóa mới trên máy có JDK (hoặc Termux), tự đặt mật khẩu mạnh:

```bash
keytool -genkeypair -v -keystore dichgame-release.jks -storetype PKCS12 -alias dichgame-release -keyalg RSA -keysize 4096 -validity 10000
base64 -w 0 dichgame-release.jks
```

**Sao lưu file `.jks` và mật khẩu ở hai nơi an toàn, ngoài repo.** Mất khóa thì không ký được bản kế tiếp (với Play, xin Google đặt lại khóa tải lên).

Thêm 4 Actions secrets (Settings → Secrets and variables → Actions):

- `KEYSTORE_BASE64`: chuỗi Base64 ở trên
- `KEYSTORE_PASSWORD`: mật khẩu keystore
- `KEY_ALIAS`: `dichgame-release`
- `KEY_PASSWORD`: mật khẩu khóa

Có đủ 4 secret này, Build APK ký bằng khóa mới. Khi chứng thư khác Release gần nhất, Build APK bỏ qua việc tạo Release (build vẫn đạt, APK nằm trong artifact) để người dùng bản cũ không bị lỗi cập nhật; người đó phải gỡ rồi cài lại (xem `ANDROID_SIGNING_KEY_ROTATION.md`).

## 2. Chạy workflow

Actions → **Bản chính thức** → Run workflow. Ô `version_name` là số phiên bản hiển thị (ví dụ `2.1.0`). Chờ khoảng 15 phút, tải artifact `DichGame-CHINH-THUC`. Trang tóm tắt của lần chạy ghi chứng thư SHA-256 của khóa, package, versionCode và API mục tiêu.

Ô `selftest` chạy thử quy trình bằng khóa tạm. File ra ở chế độ này **không** dùng để phát hành.

Ô `publish_release` (mặc định bật) đăng `DichGame.apk` và `DichGame-TV.apk` lên Releases với tag `build-<100000 + số lần chạy>` để bản cài sẵn tự báo cập nhật; AAB chỉ nằm trong artifact. Chỉ chạy từ nhánh `main`, không bao giờ ở chế độ `selftest`. Sau khi dãy bản chính thức đã có Release, Build APK thường không tạo Release nữa (APK vẫn nằm trong artifact của lần chạy), vì số build thường luôn thấp hơn.

## 3. APK dùng riêng

Cài `DichGame-rieng.apk`. Vì khác khóa ký với các bản build cũ, Android không cho cài đè: gỡ bản cũ trước (mất cài đặt trong app, hãy ghi lại khóa API).

## 4. Google Play

1. Play Console → Tạo ứng dụng, package `com.dichgame.app`. Giữ **Play App Signing** (bắt buộc với AAB); khóa ở bước 1 là khóa tải lên.
2. Tải `DichGame-Play.aab` lên **Kiểm thử nội bộ** trước để dùng thử riêng tư với vài tài khoản, rồi mới lên Sản xuất.
3. Điền các mục bắt buộc:
   - Chính sách quyền riêng tư (đường dẫn công khai). App gửi chữ ra Gemini/máy chủ dịch khi người dùng bật dịch AI, cần nói rõ.
   - An toàn dữ liệu (Data safety): chữ trên màn hình và âm thanh gửi đi dịch, khóa API do người dùng nhập, dữ liệu cộng đồng của Kho game.
   - Khai báo dịch vụ nền loại `mediaProjection` và `microphone` (thường cần video demo), quyền hiển thị trên ứng dụng khác (`SYSTEM_ALERT_WINDOW`) và `RECORD_AUDIO`.
   - Phân loại nội dung, đối tượng người dùng, mục không có quảng cáo.
4. Bản Play và APK dùng riêng có chứng thư khác nhau (Play ký lại bằng khóa của Google), không cài đè lên nhau được.

## Chưa kiểm thử

- Máy thật và Android 16 thật: giao diện và nút Back chỉ được thử trên máy ảo Android 15 trong CI, cập nhật trong app thử trên Android 14.
- Việc Google duyệt: app chụp màn hình, vẽ đè lên ứng dụng khác, ghi âm và có engine Remote Play, nên có thể bị hỏi thêm khi duyệt.
