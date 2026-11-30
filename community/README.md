# Dữ liệu dịch cộng đồng

App đọc `community/catalog.json` trên nhánh `main`. Khi người chơi chọn game trong Kho game, app tìm game đó trong danh mục, tải dữ liệu, kiểm tra rồi lưu vào bộ nhớ dịch riêng của game. Người chơi không phải nhập hay xuất file.

**Hiện danh mục chưa có gói nào.** Tab "Việt hóa" chỉ liệt kê game thật sự có dữ liệu: game trong danh mục này, game đã tải về máy, và Grand Theft Auto VI khi kho riêng của game đó (`cloudflare/dichgame-gta6-api`) có câu đã duyệt.

## Thêm một game

Chỉ đăng bản dịch bạn có quyền phân phối.

### 1. Tệp dữ liệu (tối đa 24 MB, 100.000 câu)

CSV UTF-8, đúng ba cột, mỗi câu một dòng, một game mỗi tệp:

```csv
source,vi,game
"We need to leave before they find us.","Ta phải đi trước khi chúng tìm ra ta.","Elden Ring"
```

Hoặc thư viện JSON, xem [`docs/samples/sample-game.library.json`](../docs/samples/sample-game.library.json).

Câu còn biến số (`{name}`, `%s`...), câu chưa dịch và dòng không có chữ bị bỏ khi lưu.

### 2. Manifest (tên tệp kết thúc bằng `.dichgame.json`)

```json
{"schema":1,"game":"Elden Ring","version":1,"url":"https://raw.githubusercontent.com/OWNER/REPO/main/community/packs/elden-ring.csv","bytes":1234,"sha256":"64_ky_tu_hex_viet_thuong"}
```

`bytes` lấy từ `wc -c < tệp`, `sha256` lấy từ `sha256sum tệp`. Mỗi lần đổi dữ liệu phải tăng `version`.

### 3. Mục trong `catalog.json`

```json
{
  "schema": 2,
  "games": [
    {
      "game": "Elden Ring",
      "source_platform": "PC",
      "target_platforms": ["PS5", "PS4", "XBOX"],
      "manifest": "https://raw.githubusercontent.com/OWNER/REPO/main/community/packs/elden-ring.dichgame.json"
    }
  ]
}
```

- `game` phải trùng tên trong Kho game (không phân biệt hoa thường). Mỗi game chỉ một mục.
- `target_platforms` bắt buộc, chỉ gồm `PS5`, `PS4`, `XBOX`. Máy người chơi đang chọn phải nằm trong danh sách.
- Mọi link phải là HTTPS trực tiếp. App không đi theo chuyển hướng.

Xem thêm [`docs/mobile-pack-catalog.md`](../docs/mobile-pack-catalog.md).
