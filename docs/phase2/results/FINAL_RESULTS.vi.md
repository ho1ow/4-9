# Kết quả đo cuối (23/12/2026)

## Cách đo

- **Script:** `bench/scripts/run_all_results.sh`, mỗi kịch bản k6 chạy 2 lần.
- **Phiên bản:** Pha 2 = `main@995d942`; bản gốc = `12b4314`.
- **Máy:** VM 12 vCPU Intel Xeon, tách CPU như sau:

| Thành phần | Lõi CPU |
|---|---|
| App | 0–3 |
| Postgres primary | 4–5 |
| Replica, Redis, gateway, WAF, Prometheus, Grafana, Loki… | 6–7 (dùng chung) |
| k6 | 8–11 |

- **Dữ liệu:** seed 5.000 phiên.

Log văn bản nằm cùng thư mục: `final_20261223/`. JSON thô của k6 nằm trên VM: `~/4-9/bench/results/final_20261223T003731Z/`.

> **Lưu ý khi đọc:** app có 4 lõi riêng và Postgres có 2 lõi riêng nên đủ mạnh. Vì vậy **bản gốc chưa bão hoà ở 1000 req/s trên VM này**. Mức cải thiện lớn về đọc và đăng nhập chỉ thấy rõ khi tài nguyên hạn chế như trên Kaggle 4 vCPU dùng chung, xem `docs/phase2/OBSERVED_RESULTS_20261209.vi.md` (phần C). Bảng dưới đây cho thấy Pha 2 ở trạng thái **chưa quá tải**.

## 1. Chức năng, bảo mật, tính đúng

| Hạng mục | Bản gốc | Pha 2 |
|---|---|---|
| `suite.py` gọi thẳng app (90 case) | **72 PASS / 18 FAIL** (\*) | **90 / 90** |
| `suite.py` qua gateway | — | 89 / 90: case còn lại là 429 do rate limit, đúng thiết kế |
| Test Gradle (H2) | 188 | **220 pass**, 0 fail (7 skip) |
| Race test trên PostgreSQL thật | — | **2 / 2 pass** |
| WAF: payload bị chặn / chặn nhầm | — | Rule chặn 14/16, **16/16 không tới được app**; chặn nhầm **0/10** |
| Thấy "đã bán" khi hỏi giá qua gateway | — | **0,06–0,11 s** (trung vị 0,07 s) |
| SSE, 200 client | — | 200/200 nhận được thay đổi giá và sự kiện `closed` |

(\*) Lần chạy này bản gốc dùng JWT secret riêng của VM, nên case V1 (secret mặc định) không bị tính là FAIL. Khi chạy với secret mặc định của repo, bản gốc là 70/20.

## 2. Hiệu năng (k6, trung vị của 2 lần)

| Kịch bản | Bản gốc p95 / p99 (ms) | Pha 2 p95 / p99 (ms) | Ghi chú |
|---|---|---|---|
| Đọc 200 req/s | 4 / 5 | 3 / 3 | |
| Đọc 600 req/s | 4 / 6 | 2 / 3 | |
| Đọc 1000 req/s | 7 / 15 | **2 / 3** | Cả hai đạt khoảng 973 req/s |
| Đọc 1000 req/s qua gateway | — | 6 / 17 | |
| Đọc 800 req/s qua WAF | — | 42 / 94 | WAF dùng chung 2 lõi |
| Đọc 300 + đăng nhập 40 req/s: phần đọc | 7 / 10 | **3 / 6** | |
| Đăng nhập 40 req/s | 74 / 81 | 73 / 80 | 4 lõi đủ, bulkhead không phải từ chối |
| Flash Dutch 500 người mua: người mua | 142 / 151 | **114 / 120** | Cả hai đúng 1 thắng / 499 nhận 409 |
| Commit dồn vào 1 phiên, 1000 req/s | 4 / 6 | 4 / 9 | Khoá `FOR SHARE` không tốn chi phí đáng kể |
| Reveal dồn, 500 bidder | 289 / 297 | **338 / 347** | **Chậm hơn khoảng 17%**, xem mục 4 |
| Chi tiết phiên có 5.000 bid, 1000 req/s | 6 / 13 | 242 / 281 → sau khi sửa **3 / 6** (tắt replica) | Xem mục 4 |
| Hỏi giá 1000 req/s (gọi thẳng app) | 1 / 2 | 1 / 1 | |

## 3. Settle, replica, sẵn sàng

| Hạng mục | Bản gốc | Pha 2 |
|---|---|---|
| Chốt 2.000 phiên cùng hết hạn | **201,8 s** | **4,6 s** (2 instance + `SKIP LOCKED`); 0 lần chốt trùng; 0 sai giá |
| Replica (C10) | — | Streaming, độ trễ 0 byte; dữ liệu ghi ở primary thấy trên replica sau 92 ms; tắt replica thì đọc 100/100 |
| Tắt `app2` / Redis / replica / restart primary (đọc 200 req/s) | Không có dự phòng | **Lỗi 0%** cả 4 trường hợp; p95 3–5 ms |

## 4. Phát hiện từ lần đo này

### 4.1 Xem chi tiết phiên: connection pool bị cạn (đã sửa một phần)

**Triệu chứng:** chi tiết phiên có 5.000 bid, 1000 req/s: p95 **242 ms** (bản gốc 6 ms), có request bị bỏ.

**Nguyên nhân 1, đã sửa:**
- Use case `detail` mở **một transaction bao cả request**, giữ connection suốt request, kể cả khi dữ liệu phiên đã có trong cache.
- Prometheus đo được: pool có 183–249 request chờ, có request chờ tới 3,1 s.
- Sửa: bỏ transaction ở mức use case cho list và detail; mỗi câu truy vấn tự mở transaction ngắn.
- Kết quả: p95 242 → **152 ms**.

**Nguyên nhân 2, cần quyết định:**
- Câu `COUNT` của chi tiết phiên đi sang **replica**, mà replica chỉ có 2 lõi dùng chung với khoảng 10 container.
- Pool của replica có **242 request chờ**, pool primary không có ai chờ.
- **Tắt định tuyến replica: p95 còn 3 ms** (tốt hơn bản gốc).

**Kết luận:** với máy tách CPU như trên, replica làm chậm luồng đọc. Replica chỉ có lợi khi chạy trên **máy hoặc lõi riêng**. Khi triển khai một máy như Kaggle, nên **tắt `read-replica`** (giữ replica làm bản dự phòng).

### 4.2 Reveal dồn chậm hơn khoảng 17%

- Bản sửa race thêm vào mỗi reveal: khoá `FOR SHARE` trên dòng auction, `FOR UPDATE` trên dòng bid, và một câu lấy giờ DB. Tổng cộng thêm 2–3 lượt gọi DB.
- 500 reveal dồn vào cùng một phiên: p95 289 → 338 ms.
- Đây là **chi phí của tính đúng**: trước khi sửa có thể mất bid đã reveal, hoặc reveal thành công mà không được tính.
- Có thể giảm bằng cách gộp lấy giờ DB vào câu khoá (`SELECT …, clock_timestamp() … FOR SHARE`).

### 4.3 Đăng nhập không còn bị từ chối

Trên VM, app có 4 lõi riêng, nên đăng nhập 40 req/s không vượt năng lực: 0 lần 503 hoặc 429. Mức 27% bị từ chối đo trên Kaggle là do 4 vCPU dùng chung cho cả app, Postgres và k6.

## 5. Danh sách file log (`final_20261223/`)

| File | Nội dung |
|---|---|
| `k6_summary.md` | Toàn bộ bảng k6 của bản gốc và Pha 2 |
| `followup_detail.md` | Đo lại chi tiết phiên (trước / sau sửa, bật / tắt replica) |
| `p1_suite_direct.txt`, `p2_suite_direct.txt`, `p2_suite_gateway.txt` | Kết quả 90 case |
| `p2_gradle_tests.txt`, `p2_race_tests.txt` | Test Gradle và race test |
| `p2_waf_payloads.txt`, `p2_price_staleness.txt`, `p2_sse.txt` | WAF, độ trễ thấy "đã bán", SSE |
| `p1_settle.txt`, `p2_settle.txt` | Thông lượng settle |
| `p2_c10.txt`, `p2_availability.txt` | Replica, test tắt thành phần |
| `host.txt`, `*_seed.txt` | Thông tin máy, dữ liệu seed |
