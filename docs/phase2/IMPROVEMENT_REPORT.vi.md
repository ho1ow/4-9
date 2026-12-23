# Báo cáo Pha 2: đánh giá các cải tiến của Kronyka

**Phạm vi:** bản gốc (Pha 1, commit `12b4314`) so với Pha 2 (nhánh `main`).

**Mỗi mục gồm:**
1. trạng thái ban đầu;
2. PoC / lệnh tái hiện;
3. chỗ trống `[Ảnh: …]` để chèn ảnh tự chụp khi chạy PoC;
4. cải tiến đề xuất;
5. so sánh trước/sau.

**Môi trường đo:**

| Ký hiệu | Môi trường | Ghi chú |
|---|---|---|
| **K** | Kaggle, 4 vCPU, Temurin 25.0.5.1, seed 50.000 phiên, 3 lần mỗi kịch bản (bộ đo của phần C) | Số chính thức |
| **VM** | VM 12 vCPU, CPU tách riêng: app 4 lõi, Postgres 2 lõi, k6 4 lõi; 1–2 lần mỗi kịch bản | |
| **L** | Máy local WSL, mỗi kịch bản 1 lần | Chỉ tham khảo |

**Chuẩn bị chạy PoC:**

```bash
# Bản gốc
git worktree add ../kronyka-v0 12b4314 && cd ../kronyka-v0
SERVER_PORT=8888 docker compose -p kronyka-orig up -d --build --wait
# Pha 2
export JWT_SECRET=$(openssl rand -base64 48)
SERVER_PORT=8888 docker compose -p kronyka-p2 -f compose.yaml -f compose.phase2.yaml up -d --build --wait
# Lấy token dùng chung cho PoC
B=http://localhost:8888/api; J='Content-Type: application/json'
curl -s -XPOST $B/auth/register -H "$J" -d '{"username":"alice01","password":"Passw0rd!","full_name":"Alice"}'
TOKEN=$(curl -s -XPOST $B/auth/login -H "$J" -d '{"username":"alice01","password":"Passw0rd!"}' | jq -r .result.access_token)
```

Bộ kiểm tra tự động dùng cho cả hai bản: `bench/functional/suite.py` (90 case).

| | Bản gốc | Pha 2 |
|---|---|---|
| `suite.py` | **70 PASS / 20 FAIL** | **90 / 90 PASS** |
| Test Gradle | 188 | 220 (thêm 2 race test chạy trên PostgreSQL thật) |

`[Ảnh: suite.py trên bản gốc]` `[Ảnh: suite.py trên Pha 2]`

---

## 1. Bảo mật

### 1.1 V1: JWT secret mặc định nằm trong repo → giả mạo bất kỳ user nào

**Ban đầu:** `jwt.secret` có giá trị mặc định công khai trong `application.yaml` / `compose.yaml`. Ai biết giá trị này đều tự ký được token mang `sub` của người khác.

**PoC:**

```bash
python3 - <<'EOF'
import base64,hmac,hashlib,json,urllib.request
b=lambda x: base64.urlsafe_b64encode(x).rstrip(b"=").decode()
S=b"kronyka-default-super-secret-hmac-sha256-key-32-chars-minimum!"
h=b(json.dumps({"alg":"HS256","typ":"JWT"}).encode())
p=b(json.dumps({"sub":"<user_id nạn nhân>","exp":9999999999}).encode())
t=f"{h}.{p}."+b(hmac.new(S,f"{h}.{p}".encode(),hashlib.sha256).digest())
print(urllib.request.urlopen(urllib.request.Request("http://localhost:8888/api/auth/me",headers={"Authorization":"Bearer "+t})).read())
EOF
```

`[Ảnh: bản gốc trả 200 với thông tin nạn nhân]`

**Cải tiến:**
- Bỏ giá trị mặc định. App không khởi động nếu `JWT_SECRET` thiếu, ngắn hơn 32 byte, hoặc trùng chuỗi mặc định cũ.
- Compose bắt buộc truyền biến này.

| | Trước | Sau |
|---|---|---|
| Token tự ký bằng secret mặc định | **200** (đăng nhập thành người khác) | **401**; app từ chối khởi động nếu dùng secret yếu |

`[Ảnh: Pha 2 trả 401]`

### 1.2 V0: Java4Shell, decode Base64 trước khi kiểm chữ ký

**Ban đầu:**
- `JwtTokenProvider.validateToken` gọi `Base64.decode(header)` **trước** khi kiểm HMAC.
- Request chưa đăng nhập vẫn đưa được dữ liệu tuỳ ý vào bộ decode dính CVE-2026-114938 (ghi tràn bộ nhớ ở intrinsic AVX-512 VBMI).
- Image dùng tag trôi `25-jre-alpine`.

**PoC (kiểm thứ tự xử lý):** đọc code `JwtTokenProvider.kt` bản gốc, dòng 52.

**Cải tiến:**
- Kiểm HMAC trên chuỗi thô trước, chỉ decode khi chữ ký đúng.
- Giới hạn token 2048 ký tự và chỉ nhận ký tự base64url.
- Pin image Temurin theo digest, bản 25.0.5.1 (đã vá).

| | Trước | Sau |
|---|---|---|
| Dữ liệu chưa xác thực tới được Base64 decoder | Có | Không (test `Phase2SecurityTest`) |
| JDK | Tag trôi | Pin digest, 25.0.5.1 |

### 1.3 V2: Seller tự đặt giá trên phiên Vickrey của mình (shill bidding)

**Ban đầu:** `commitBid` không chặn seller. Seller đặt 150 thì người thắng phải trả 150 thay vì giá sàn 100.

**PoC:**

```bash
V=$(curl -s -XPOST $B/auctions -H "$J" -H "Authorization: Bearer $TOKEN" -d "{\"title\":\"v\",\"reserve_price\":100,\"start_time\":\"$(date -u +%FT%TZ)\",\"commit_end_time\":\"$(date -u -d +5min +%FT%TZ)\",\"reveal_end_time\":\"$(date -u -d +10min +%FT%TZ)\"}" | jq -r .result.auction_id)
curl -s -XPOST $B/auctions/$V/commit -H "$J" -H "Authorization: Bearer $TOKEN" -d "{\"blind_hash\":\"$(printf '150_salt-0123456789abc' | sha256sum | cut -c1-64)\",\"lockup_deposit\":150}"
```

`[Ảnh: bản gốc 201]`

**Cải tiến:** `commitBid` từ chối khi `bidderId == sellerId` (403), đồng nhất với luật Dutch.

| | Trước | Sau |
|---|---|---|
| Seller commit trên phiên của mình | 201 | **403** |

Giới hạn còn lại: seller dùng tài khoản phụ (Sybil). Cần KYC hoặc cọc thật, nằm ngoài phạm vi code.

### 1.4 Nhóm lỗi xử lý đầu vào và thông báo lỗi

| Mã | Ban đầu | PoC | Cải tiến | Sau |
|---|---|---|---|---|
| V5 | Dò user bằng thời gian: user không tồn tại 4 ms, có tồn tại 72 ms | So `time curl` login 2 trường hợp | BCrypt với hash giả khi user không tồn tại | 79 ms so với 77 ms |
| V6 | Token của user không tồn tại → **500 kèm `PSQLException`** | Token hợp lệ của user đã xoá → `POST /auctions` | Ánh xạ theo SQLState, message chung + `traceId` | 401, không lộ SQL |
| V8 | Body 10 MB vẫn được nhận | `curl --data-binary @10MB.json $B/auth/login` | Gateway `client_max_body_size 16k` + filter 64 KB trong app | 413 |
| V13 | `page=99999999` → OFFSET rất lớn | `curl "$B/auctions?page=99999999&size=100"` | Giới hạn OFFSET 10.000, keyset cursor | 400 |
| V18 | `ALICE` đăng ký được khi đã có `alice` | Đăng ký trùng khác hoa/thường | Chuẩn hoá chữ thường | 409 |
| V19 | JSON không chuẩn được chấp nhận → lách WAF | `-d '{username: alice01, password: Passw0rd!}'` | `isLenient = false` | 400 |
| V20 | Lỗi JSON phản chiếu nội dung request (cả `<script>`) | `-d '{"username": "<script>'` | Message chung | Không phản chiếu |
| V21 / V26 | Sai Content-Type, sai đường dẫn → **500** | `-H 'Content-Type: text/plain'`; `GET /api/xyz` | Handler riêng | 415 / 404 |
| V25 | `/actuator/health` lộ loại DB, dung lượng đĩa | `curl -H "Authorization: Bearer $TOKEN" localhost:8888/actuator/health` | `show-details: never` | Chỉ trả `status` |
| V16 | OpenAPI/Scalar công khai | `curl localhost:8888/v3/api-docs` | Tắt ở profile `prod` | 404 |
| V14 | Lộ `second_bidder_id`, `version` | Xem chi tiết phiên đã chốt | Không serialize các trường này | Không còn |
| V27 | Dutch `floor_price = 0` → bán giá 0 | Tạo Dutch có `floor_price: 0` | `@Positive` | 400 |
| V29 | Token sai gửi kèm endpoint công khai (login) → 401 | `curl -H 'Authorization: Bearer x' -XPOST $B/auth/login …` | Token sai ở endpoint công khai → coi như khách | 200 |
| V30 | Scheduler chạy trước khi có schema → lỗi lúc khởi động | Khởi động trên DB trống | Flyway + `initialDelay` | Hết lỗi |

`[Ảnh: chọn 2–3 PoC tiêu biểu, ví dụ V6 trả 500 lộ SQL và V19 JSON lenient được chấp nhận]`

### 1.5 WAF OWASP CRS và rate limit

**Ban đầu:** không có lớp lọc trước app, không giới hạn tốc độ.

**PoC:**
- `python3 -I bench/functional/waf_payloads.py`: 16 payload tấn công và 10 request hợp lệ.
- Spam `POST /api/auctions/{id}/buy-dutch`.

**Cải tiến:**
- ModSecurity + CRS 4 (cổng 8001).
- Nginx gateway:
  - rate limit: auth 10 req/s mỗi IP, mua 2 req/s mỗi token;
  - giới hạn body và header;
  - lỗi trả về dạng JSON.

| | Trước | Sau |
|---|---|---|
| Payload tấn công bị chặn | 0/16 | 14/16 bởi rule, **16/16 không tới được app** |
| Chặn nhầm request hợp lệ | — | **0/10** |
| Lách rate limit bằng `X-Forwarded-For` giả | — | Không lách được (18/40 vẫn nhận 429) |
| Đọc qua WAF, 400 req/s (VM) | — | p95 **11 ms** (bản đầu 11.974 ms, xem 3.6) |

`[Ảnh: kết quả waf_payloads.py]`

---

## 2. Tính đúng khi xử lý đồng thời

### 2.1 C2: Seller huỷ cùng lúc có người commit → phiên huỷ vẫn giữ bid và tiền cọc

**Ban đầu:** `cancel` đếm số bid rồi mới đổi trạng thái, không khoá dòng nào. Một lần commit chen vào giữa hai bước đó.

**PoC:** `python3 -I bench/functional/suite.py` (case `huỷ ‖ commit`). Hoặc chạy `_docs/tests/race.py`, rồi:

```sql
select count(*) from auction a join vickreybid b on b.auction_id = a.id where a.status = 'CANCELLED';
```

`[Ảnh: bản gốc 20/20 lần; SQL trả 116 bid trên phiên đã huỷ]`

**Cải tiến:** huỷ lấy `FOR UPDATE`, commit lấy `FOR SHARE` trên dòng auction. Các bidder khác nhau vẫn commit song song được.

| | Trước | Sau |
|---|---|---|
| Phiên CANCELLED vẫn nhận bid | **20/20 lần** | **0/20** |
| Commit dồn vào 1 phiên, 1000 req/s (VM), p95 | 2 ms | 3 ms (khoá không tốn chi phí đo được) |

### 2.2 C4 / V28: Đăng ký trùng song song, commit đồng thời

| Mã | Ban đầu | PoC | Cải tiến | Sau |
|---|---|---|---|---|
| C4 | 20 request đăng ký cùng tên → **19×500 lộ SQL** | `suite.py` (race) | Unique violation → 409 | 1×201, 19×409 |
| V28 | 1 bidder commit 10 lần cùng lúc → nhận 8 `bid_id` khác nhau, DB chỉ có 1 | `suite.py` (race) | Trả về bản ghi đã lưu | 1 `bid_id` |

### 2.3 C1: Settle chạy trùng khi có nhiều instance

**Ban đầu:** scheduler `SELECT` thường rồi `UPSERT` cả dòng. Hai instance sẽ chốt cùng một phiên.

**PoC:** `bench/scripts/settle_watch.sh`: tạo 2.000 phiên cùng hết hạn, chạy 2 instance.

**Cải tiến:**
- `UPDATE … WHERE status NOT IN (SETTLED, CANCELLED)` (chỉ chốt một lần).
- Lấy phiên bằng `FOR UPDATE SKIP LOCKED` (chia việc giữa các instance).
- Event outbox ghi trong cùng transaction.

| (VM) | Trước | Sau |
|---|---|---|
| Thời gian chốt 2.000 phiên | **200,6 s** (10 phiên/s) | **2,9 s** (2 instance) / 3,4 s (1 instance) |
| Lần chốt trùng | Không kiểm được | **0**, kể cả khi tắt `SKIP LOCKED` |
| Sai giá | 0 | 0 |

### 2.4 Race 1: Commit muộn ghi đè bid đã reveal (phát hiện khi đối chiếu với nhóm khác)

**Ban đầu:**
- Upsert bid ghi mọi cột, kể cả `is_revealed`, `actual_bid`.
- Reveal không khoá gì.
- Hai commit đầu tiên của cùng một bidder gửi gần như cùng lúc: commit B qua bước kiểm hạn rồi bị trễ. Commit A được lưu, rồi được reveal sau hạn commit. B ghi đè lên bản ghi A, nên **bid đã reveal mất**.

**PoC (PostgreSQL thật, ép thứ tự xen kẽ):**

```bash
KRONYKA_PG_TEST_URL=jdbc:postgresql://<host>:5432/<db tạm> ./gradlew test --tests '*VickreyRacePostgresTest*'
```

`[Ảnh: trên code trước khi sửa, test "late first commitment…" fail với expected true but was false]`

**Cải tiến:**
- Upsert có `WHERE is_revealed = false` (bid đã reveal là bản cuối cùng).
- Commit khoá dòng bid `FOR UPDATE`; sau upsert so `id` bản ghi, khác thì rollback rồi thử lại 1 lần như commit lại.
- Reveal lấy `FOR SHARE` trên dòng auction và `FOR UPDATE` trên dòng bid.

| | Trước | Sau |
|---|---|---|
| `VickreyRacePostgresTest` race 1 | **Fail** (bid về `is_revealed=false`) | **Pass 3/3** |

`[Ảnh: test pass sau khi sửa]`

### 2.5 Race 2: Reveal sát hạn bị settle bỏ qua

**Ban đầu:** reveal không khoá dòng auction. Reveal bắt đầu trước hạn nhưng commit sau khi settle đã đọc danh sách bid, nên được trả 200 mà **không được tính**: người thắng sai, giá sai.

**PoC:** cùng test, case `reveal racing settlement…`.

`[Ảnh: trước khi sửa, người thắng là bidder giá thấp dù bidder giá cao đã reveal thành công]`

**Cải tiến:**
- Reveal giữ `FOR SHARE` trên dòng auction: settle (`FOR UPDATE SKIP LOCKED`) bỏ qua phiên đó ở lượt này và chốt ở lượt sau.
- Đường settle không dùng `SKIP LOCKED` thì lấy `FOR UPDATE`, chờ reveal xong.

| | Trước | Sau |
|---|---|---|
| Reveal thành công nhưng không được tính | **Có** | **Không** (pass 3/3) |

### 2.6 Race 3: Kiểm hạn bằng đồng hồ app

**Ban đầu:** mọi bước kiểm hạn dùng `Clock.System.now()` của từng instance. Khi chạy 2 instance, đồng hồ lệch nhau cho ra kết quả khác nhau ở sát hạn.

**Cải tiến:** commit, reveal và settle kiểm hạn bằng `clock_timestamp()` của PostgreSQL, đọc **sau khi** đã lấy khoá (một lần chờ khoá có thể kéo dài qua hạn).

| | Trước | Sau |
|---|---|---|
| Nguồn thời gian | Đồng hồ từng app | Đồng hồ DB (test `Race 3` trong `Phase2DomainSpec`) |

---

## 3. Hiệu năng

### 3.1 Đọc danh sách: Seq Scan, sort và `COUNT(*)` mỗi request

**Ban đầu:**
- Không có index trên `created_at`; mỗi trang list là Seq Scan + sort + `COUNT(*)`.
- `show-sql` ghi khoảng 830 dòng log mỗi giây.
- Mọi lần đọc đều vào DB.

**PoC:**

```bash
docker exec kronyka-postgres psql -U kronyka -d kronyka -c "explain analyze select * from auction order by created_at desc limit 20 offset 100"
bench/scripts/run_k6.sh read_1000 SCEN=read RATE=1000
```

`[Ảnh: EXPLAIN có Seq Scan + Sort]`

**Cải tiến:**
- Index `(created_at, id)`, `(type, created_at, id)`; keyset cursor; giới hạn OFFSET.
- Cache Caffeine (chi tiết 5 s, trang list 1 s) có single-flight; huỷ cache qua outbox và Redis pub/sub.
- Read replica cho list và chi tiết; tắt `show-sql`.

| Đọc 1000 req/s | Trước | Sau |
|---|---|---|
| K: throughput | 553 req/s | **947 req/s** |
| K: lỗi | 45,5% | **0%** |
| K: p95 / p99 | 3.107 / 3.181 ms | **9 / 33 ms** |
| L: p95 | 4.762 ms (6.924 request bị bỏ) | 2 ms (0 bỏ) |

`[Ảnh: EXPLAIN dùng index; Grafana panel "Seq scans/s on auction"]`

### 3.2 Đăng nhập dồn dập kéo sập luồng đọc (BCrypt)

**Ban đầu:** mỗi lần BCrypt tốn khoảng 100–190 ms CPU, không giới hạn số luồng chạy cùng lúc. Đăng nhập chiếm hết CPU và connection pool, các request đọc phải xếp hàng chờ.

**PoC:** `bench/scripts/run_k6.sh mixed SCEN=mixed_auth RATE=40` (đọc 300 req/s + đăng nhập 40 req/s).

`[Ảnh: p95 đọc tăng lên hàng giây]`

**Cải tiến:**
- Bulkhead: BCrypt chạy tối đa (số CPU − 1) luồng; chờ quá 1 s thì trả 503 + `Retry-After`.
- Rate limit `/api/auth/*` ở gateway.

| Đọc 300 + đăng nhập 40 req/s | Trước | Sau |
|---|---|---|
| K: đọc p95 / lỗi | 3.258 ms / 47,5% | **38 ms / 4,5%** |
| VM / L: đọc p95 | 14.129 ms | **3–4 ms** |
| K: đăng nhập 40 req/s một mình | p95 4.874 ms, lỗi 6,6% | p95 1.122 ms, lỗi **27%** (\*) |

(\*) Phần lớn là 503 do bulkhead chủ động từ chối khi vượt năng lực của 4 vCPU. Đây là đánh đổi có chủ ý (thà từ chối nhanh còn hơn treo cả hệ thống). Breakdown mã lỗi chưa ghi được: cần bổ sung.

### 3.3 Flash sale Dutch: 500 người mua cùng một món

**Ban đầu:** mỗi người thua vẫn tốn 1 lần `SELECT` và 1 lần `UPDATE` hụt, chiếm hết pool 10 connection.

**PoC:** `bench/scripts/run_k6.sh flash SCEN=flash_only USERS=500`, và đếm số câu `UPDATE auction` bằng `pg_stat_statements`.

**Cải tiến (đã so sánh 3 phương án):**
- **Hàng đợi Redis Streams**: xử lý lần lượt từng request, nhớ trạng thái "đã bán" trong bộ nhớ, Redis bật AOF. **Đây là phương án được chọn.**
- Cổng Redis `SET NX`: không chọn vì bị timeout khi CPU bão hoà, làm circuit mở.
- Mua thẳng bằng `UPDATE … RETURNING`.

| Flash 500 người mua | Trước | Mua thẳng | Cổng | **Hàng đợi** |
|---|---|---|---|---|
| VM: p95 người mua | — | 774 ms | 835 ms | **590 ms**; cấu hình cuối **211 ms** |
| VM: câu `UPDATE auction` mỗi lượt | khoảng vài trăm | 10–53 | 21–109 | **1** |
| K: p95 người mua | 848 ms | | | 717 ms |
| Đúng 1 người thắng | ✓ | ✓ | ✓ | ✓ |

`[Ảnh: số UPDATE từ pg_stat_statements]`

### 3.4 Hỏi giá Dutch (polling)

**Ban đầu:** mỗi lần `GET /price` đều vào app và DB; client phải hỏi liên tục.

**Cải tiến:**
- Trình duyệt: `Cache-Control: no-cache` + `ETag` (nhận 304 khi giá chưa đổi).
- Gateway: `proxy_cache` + `proxy_cache_lock`, TTL bằng số giây tới lần giảm giá kế tiếp; huỷ cache ngay khi phiên bán hoặc huỷ.
- SSE `/price/stream`: chỉ gửi khi giá đổi.

| Hỏi giá 1000 req/s vào 1 phiên (VM) | Trước | Sau |
|---|---|---|
| Số request tới app | 30.001 / 30.000 | **3** |
| p95 | 2 ms | 0 ms |
| Thấy "đã bán" sau | — | **0,07–0,34 s** (trước khi có cơ chế huỷ cache khoảng 11 s) |
| SSE | — | 200/200 client nhận được thay đổi giá và sự kiện `closed` |

### 3.5 Vickrey (VM)

| Kịch bản | Trước | Sau |
|---|---|---|
| Reveal dồn (500 bidder cùng lúc), p95 | 1.058 ms | **258 ms** |
| Chi tiết phiên có 5.000 bid, p95 | 2–3 ms | 1–2 ms |
| Settle 2.000 phiên | 200,6 s | **2,9 s** |

### 3.6 Độ trễ của WAF (VM, đọc qua WAF)

| Cấu hình | 400 req/s p95 | 800 req/s p95 |
|---|---|---|
| Không có WAF | 7 ms | 6 ms |
| WAF ban đầu | 11.974 ms | — |
| + keepalive tới gateway | 1.288 ms | — |
| + bỏ qua CRS với GET đọc an toàn (whitelist chặt) | 26 ms | 383 ms |
| + 2 lõi CPU riêng | **11 ms** | **41 ms** |

---

## 4. Sẵn sàng và vận hành

**Ban đầu:**
- 1 instance app.
- Postgres mở cổng ra ngoài.
- Không có giám sát, backup hay failover.
- Container không giới hạn RAM (heap JVM khoảng 5 GB).

**PoC:** `bench/scripts/availability.sh` (đọc 200 req/s, tắt từng thành phần giữa lúc chạy).

**Cải tiến:**
- Nginx + app×2; Redis; read replica có failover đọc; circuit breaker.
- Prometheus (16 rule) + Grafana + Loki.
- Flyway, backup, runbook failover, rolling restart.
- `mem_limit`, `restart: unless-stopped`, tham số Postgres.

| Thử nghiệm | Trước | Sau |
|---|---|---|
| Tắt `app2` / Redis / replica / restart primary | Không có dự phòng (1 app, app chết là sập) | Lỗi 0% / 0% / 0,02% / 0,01% |
| Mất Postgres primary | Sập | Runbook failover: ghi lại được sau **31 s**; đọc vẫn chạy; ghi trả 503 thay vì 500 |
| Deploy phiên bản mới | Gián đoạn | Rolling restart: **0/1.036** request lỗi |
| Backup / khôi phục | Không có | Mỗi 6 giờ; đã khôi phục thử trong 1 s |
| Replica (C10) | — | Streaming, độ trễ 0 byte; tắt replica thì đọc 100/100 (xem `C10_EVIDENCE.md`) |
| Heap JVM | khoảng 5 GB | 1,2 GB |

`[Ảnh: Grafana khi tắt Redis: circuit 0 → 2 → 0, alert RedisCircuitOpen]`

---

## 5. Hạn chế còn lại

| Vấn đề | Ghi chú |
|---|---|
| V2 qua tài khoản phụ, V3 tiền cọc không có thật, V11 không thu hồi được token | Lỗi thiết kế; cần KYC, cổng thanh toán, refresh token |
| Chưa có TLS | Nên thêm ở gateway |
| Failover vẫn thủ công, Postgres primary là điểm lỗi đơn | Patroni nằm ngoài phạm vi |
| Đăng nhập 40 req/s: 27% bị từ chối trên 4 vCPU | Đánh đổi của bulkhead; cần breakdown mã lỗi |
| Một số số liệu mới đo 1–2 lần (VM) | Số chính thức lấy từ Kaggle (K) |
| Nhiều instance trên cùng 1 máy không tăng thông lượng | Lợi ích là sẵn sàng; tăng năng lực cần thêm máy |
