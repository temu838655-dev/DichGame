# Định dạng gói Việt hóa trên máy chủ HTTPS

App lấy gói qua **danh mục cộng đồng** (xem [`community/README.md`](../community/README.md)). Người chơi chỉ cần chọn game trong Kho game; người dùng một danh mục khác đặt địa chỉ ở **Bộ nhớ dịch → Địa chỉ danh mục cộng đồng**.

## Manifest schema 1

```json
{"schema":1,"game":"GTA VI","version":1,"url":"https://YOUR_HOST/gta6.csv","bytes":1234,"sha256":"REPLACE_WITH_64_HEX_DIGITS"}
```

Tên tệp manifest kết thúc bằng `.dichgame.json`. File CSV phải có tiêu đề `source,vi,game` và mỗi dòng thuộc đúng một game. `bytes` là kích thước tệp thật, `sha256` là SHA-256 của chính tệp đó (`wc -c < gta6.csv`, `sha256sum gta6.csv`). Đặt tệp và manifest ở URL HTTPS trực tiếp, không qua trang HTML hay chuyển hướng. App kiểm tra game, kích thước và SHA-256 rồi mới lưu. Giới hạn 24 MB mỗi tệp và 100.000 câu cho một game. Tải lỗi thì dữ liệu đang lưu không đổi.

SHA-256 chỉ kiểm tra toàn vẹn so với manifest, không thay thế chữ ký số hay xác thực nhà phát hành.

## Lưu trên máy

- Dữ liệu cộng đồng lưu riêng theo game và hồ sơ, thay thế nguyên tử khi có phiên bản mới hơn.
- Cùng phiên bản và SHA-256 thì không tải lại tệp dữ liệu. Phiên bản cũ hơn, hoặc cùng phiên bản nhưng khác nội dung, bị từ chối.
- Câu người chơi tự sửa nằm ở lớp riêng và luôn được ưu tiên.
- App nhớ link manifest đã dùng. Muốn đổi nguồn: xóa dữ liệu cộng đồng của game đó rồi tải lại.
- Khi đang chơi, app tự kiểm tra bản mới mỗi 30 phút (tắt được). Người chơi đã xóa dữ liệu của game thì app không tự tải lại.
- App không gửi bản dịch cá nhân lên máy chủ.

## Thư viện JSON theo từng game (schema 1)

Ngoài CSV, tệp dữ liệu mà manifest trỏ tới có thể là một thư viện JSON của đúng một game (xem `docs/samples/sample-game.library.json`):

```json
{"schema":1,"game":"Sample Game","version":1,"items":[
  {"id":"000001","en_normalized":"press x to open the door","en_raw":"Press X to open the door.","vi":"Nhấn X để mở cửa."}
]}
```

- `id` duy nhất trong tệp, không trống. `en_raw` là câu gốc, `vi` là bản Việt hóa, cả hai không trống.
- `en_normalized` là câu gốc đã chữ thường, bỏ dấu câu thừa và dấu nháy trong từ, gộp khoảng trắng. App luôn tự chuẩn hóa lại từ `en_raw`, nên trường này chỉ để người làm dữ liệu đối chiếu.
- Tối đa 100.000 mục, `en_raw` tối đa 2.000 ký tự, `vi` tối đa 4.000 ký tự. Sai một mục là từ chối cả gói.
- Manifest, SHA-256, kích thước và phiên bản dùng đúng như gói CSV. App nhận ra JSON qua nội dung, không dựa vào đuôi tệp.
- Khi tra: khớp chính xác trước, rồi khớp gần đúng (độ giống từ 0,92 với câu ngắn, 0,88 với câu dài, cùng số và cùng từ phủ định, không mơ hồ). Không khớp thì mới gọi AI.
