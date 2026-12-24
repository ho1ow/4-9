# Kronyka — Báo cáo phát triển Phase 2



## Cấu trúc báo cáo

1. Tổng quan ứng dụng
2. Phương pháp đo
3. Phần A — Dữ liệu & tính đúng
4. Phần B — Bảo mật & Gatekeeper
5. Phần C — Đo lường, Redis & sẵn sàng
6. Tổng kết Phase 2

---

## 1. Tổng quan ứng dụng

**Kronyka** là backend đấu giá Kotlin/Spring Boot 4 (JDK 25, PostgreSQL 18, Exposed SQL DSL), phục vụ người bán (tạo và quản lý phiên), người mua (đặt giá hoặc mua ngay) và team Dev (12 REST API).

| Cơ chế | Người thắng và giá thanh toán |
| - | - |
| **Vickrey**: commit giá bí mật (SHA-256), sau đó reveal; scheduler chốt phiên | Giá hợp lệ cao nhất thắng; trả giá cao thứ hai, xét reserve price |
| **Dutch**: giá giảm theo thời gian | Người đầu tiên chấp nhận giá thắng; trả giá tại lúc mua |

**Kiến trúc sau Phase 2:**

```
client → WAF (OWASP CRS) → Nginx gateway (rate limit, cache /price, LB) → app ×2
                                                                          ├─ PostgreSQL primary ⇄ read replica
                                                                          ├─ Redis (hàng đợi Dutch, pub/sub, AOF)
                                                                          └─ outbox → relay → huỷ cache / SSE
Prometheus + Grafana + Loki · backup · Flyway · CI
```

---

## 2. Phương pháp đo

| Ký hiệu | Môi trường | Dùng cho |
|---|---|---|
| **K** | Kaggle: 4 vCPU dùng chung cho app, PostgreSQL, Redis và k6; Temurin 25.0.5.1; seed 50.000 phiên; 3 lượt mỗi kịch bản | Số chính thức trước/sau |
| **VM** | VM 12 vCPU, CPU tách riêng (app 4 lõi, PostgreSQL 2 lõi, dịch vụ khác 2 lõi, k6 4 lõi); seed 5.000 phiên; 2 lượt | Vickrey, settle, giá, WAF, sẵn sàng |
| **Suite** | `bench/functional/suite.py`: 90 case nghiệp vụ, bảo mật, race; kỳ vọng là hành vi đúng | Tính đúng trước/sau |

- Bộ đo k6 dùng mô hình **open model**: có warm-up, tách kết quả nghiệp vụ (200/409/503) khỏi kết quả HTTP.
- Script k6 của Phase 1 không dùng được: nó là một cell Python dán nhầm, và luôn đo reveal lỗi.
- Không gộp số liệu giữa các phiên máy khác nhau.

**Tổng quan tính đúng:**

| | V0 | Phase 2 |
|---|---|---|
| `suite.py` | **70 PASS / 20 FAIL** | **90 / 90** |
| Test Gradle | 188 | **220** + race test trên PostgreSQL |

---

## 3. Phần A — Dữ liệu & tính đúng

**Vấn đề ở V0:**
- Các thao tác ghi Vickrey làm theo kiểu "kiểm tra rồi mới ghi" mà không khoá dòng.
- Settle ghi đè cả dòng và không có transaction.
- Mỗi trang list là Seq Scan + sort + `COUNT(*)`; mọi lần đọc đều vào DB.

### 3.1. Cải tiến và Core Implementation

| Vấn đề / biểu hiện | Giải pháp và Core Implementation | Kết quả kiểm chứng |
|---|---|---|
| **C2:** seller huỷ cùng lúc có người commit → phiên đã huỷ vẫn giữ bid và cọc; kiểm hạn bằng đồng hồ của từng app | **A1:** huỷ lấy `FOR UPDATE`, commit và reveal lấy `FOR SHARE` trên dòng auction, commit/reveal của cùng một bid khoá dòng bid `FOR UPDATE`; hạn được kiểm bằng `clock_timestamp()` của DB **sau khi lấy khoá** ([AuctionService.cancelAuction](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/domain/service/AuctionService.kt), [VickreyAuctionService.commitBid](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/domain/service/VickreyAuctionService.kt), [ExposedAuctionRepository](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/infrastructure/persistence/ExposedAuctionRepository.kt)). Commit với commit không chặn nhau | Suite: **20/20 → 0/20** lần vi phạm; test đồng hồ DB trong [Phase2DomainSpec](https://github.com/ho1ow/4-9/blob/main/src/test/kotlin/example/kronyka/domain/service/Phase2DomainSpec.kt); commit 1000 req/s vào 1 phiên p95 3–4 ms (VM), ngang V0 |
| **C4 / V18:** đăng ký trùng song song → 19×500 lộ SQL; `ALICE` ≠ `alice` | **A2:** unique index là chốt chặn, SQLState 23505 → 409; username chuẩn hoá chữ thường ([ExposedUserRepository](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/infrastructure/persistence/ExposedUserRepository.kt)) | 1×201, 19×409 |
| **V28:** commit đồng thời trả 8 `bid_id` khác nhau; commit bị trễ ghi đè bid vừa reveal | **A3:** upsert rồi đọc lại bản ghi đã lưu, so `id`; khác thì rollback và thử lại 1 lần trong transaction mới ([AuctionCommandService.commitBid](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/application/auction/AuctionCommandService.kt)); upsert có `WHERE is_revealed = false` ([ExposedVickreyBidRepository](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/infrastructure/persistence/ExposedVickreyBidRepository.kt)); commit lại thì đổi thời điểm tie-break (V15) | 1 `bid_id`; [VickreyRacePostgresTest](https://github.com/ho1ow/4-9/blob/main/src/test/kotlin/example/kronyka/integration/postgres/VickreyRacePostgresTest.kt) trên PostgreSQL thật: fail → pass |
| List chậm: Seq Scan + sort + `COUNT`; OFFSET sâu (V13) | **A4:** index `(created_at, id)`, `(type, created_at, id)`, `(type, status, reveal_end_time)`; keyset cursor; OFFSET tối đa 10.000 ([AuctionTable](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/infrastructure/persistence/tables/AuctionTable.kt), [V1__baseline.sql](https://github.com/ho1ow/4-9/blob/main/src/main/resources/db/migration/V1__baseline.sql)) | K, đọc 1000 req/s: xem 3.2 |
| `@Transactional` ở controller; `show-sql` ghi khoảng 830 dòng log/s | **A5:** tầng use case [AuctionCommandService](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/application/auction/AuctionCommandService.kt) / [AuctionQueryService](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/application/auction/AuctionQueryService.kt); tắt `show-sql`; timeout Hikari; list/detail **không giữ transaction suốt request** | Hết cạn connection pool ở 1000 req/s xem chi tiết (p95 242 → 152 ms) |
| Mọi lần đọc đều vào DB | **A6:** cache-aside Caffeine (chi tiết 5 s, trang list 1 s), single-flight chống stampede ([CaffeineAuctionCache](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/infrastructure/cache/CaffeineAuctionCache.kt), [CachingAuctionRepository](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/infrastructure/cache/CachingAuctionRepository.kt)); hàm khoá / ghi có điều kiện luôn đi thẳng DB | 500 lần cache miss cùng lúc → 1 câu `SELECT` |
| Thay đổi trạng thái và việc xoá cache không cùng transaction | **A7:** transactional outbox ([ExposedOutboxRepository](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/infrastructure/persistence/ExposedOutboxRepository.kt), [OutboxRelay](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/infrastructure/scheduler/OutboxRelay.kt)): event ghi cùng transaction; relay `SKIP LOCKED` → xoá cache, Redis pub/sub, làm mới cache Nginx; dọn bản ghi đã publish quá 1 giờ | Không mất event khi Redis chết; thấy "đã bán" sau 0,07 s |
| Settle mỗi 5 s chỉ 50 phiên; 2 instance sẽ chốt trùng; reveal sát hạn có thể bị bỏ qua | **A8:** `UPDATE … WHERE status NOT IN (SETTLED, CANCELLED)` + lấy phiên bằng `FOR UPDATE SKIP LOCKED`, rút liên tục từng lô; phiên đang có reveal chạy dở (giữ `FOR SHARE`) được chốt ở lượt sau, nên reveal thành công luôn được tính ([SettlementService](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/application/auction/SettlementService.kt)) | Xem 3.2 |
| Mua Dutch tốn 3 câu SQL; không có giá trần | **A9:** `UPDATE … RETURNING`, vẫn kiểm `version`; tham số `max_price` | Người thắng: 3 → 2 câu |
| Mọi lần đọc dồn vào primary | **A10:** định tuyến transaction read-only (list/detail) sang replica; giá, mua, ghi đi primary; replica lỗi thì chuyển ngay về primary ([ReadReplicaRouting](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/infrastructure/persistence/routing/ReadReplicaRouting.kt)) | Tắt replica: đọc 100/100 thành công |

### 3.2. Kết quả và trade-off

| Bài đo | V0 | Phase 2 | Nguồn |
|---|---:|---:|---|
| Đọc 1000 req/s: throughput | 553 req/s | **947 req/s** | K |
| Đọc 1000 req/s: lỗi | 45,48% | **0%** | K |
| Đọc 1000 req/s: p95 / p99 | 3.107 / 3.181 ms | **9 / 33 ms** | K |
| Settle 2.000 phiên cùng hết hạn | 201,8 s | **4,6 s**, 0 lần chốt trùng, 0 sai giá | VM |
| Commit dồn vào 1 phiên, 1000 req/s, p95 | 4 ms | 4 ms | VM |
| Reveal dồn (500 bidder), p95 | 289 ms | 338 ms | VM |

<img src="docs/phase2/charts/01_read_throughput.png" alt="Đọc: throughput theo mức tải" width="480">

<img src="docs/phase2/charts/02_read_p95.png" alt="Đọc: p95 theo mức tải" width="480">

<img src="docs/phase2/charts/04_settlement.png" alt="Chốt 2.000 phiên" width="480">

<img src="docs/phase2/charts/08_reveal_tradeoff.png" alt="Reveal dồn: chi phí khoá dòng" width="480">

**Trade-off:**
- Reveal dồn chậm hơn khoảng 17%. Đó là chi phí của khoá dòng bid, khoá dòng auction và lấy giờ DB, để đổi lấy việc không mất bid đã reveal và không bỏ sót reveal khi settle.
- Read replica khi **chạy cùng máy và dùng chung CPU** làm chậm trang chi tiết (p95 152 ms). Tắt định tuyến replica thì còn 3 ms. Nên tắt `read-replica` khi triển khai trên một máy; replica chỉ có lợi khi có máy hoặc lõi riêng.
- Cache list giữ 1 s và chi tiết giữ 5 s: dữ liệu có thể cũ trong khoảng đó nếu Redis mất. Outbox huỷ cache trong khoảng 0,2 s ở trường hợp bình thường.

---

## 4. Phần B — Bảo mật & Gatekeeper

**Vấn đề ở V0:**
- Audit và DAST tìm ra 30 lỗ hổng: JWT secret mặc định công khai, Java4Shell, shill bidding, lỗi lộ SQL, JSON lenient, không có rate limit.
- BCrypt không giới hạn số luồng: đăng nhập dồn dập kéo sập luồng đọc.

### 4.1. Cải tiến và Core Implementation

| Vấn đề / biểu hiện | Giải pháp và Core Implementation | Kết quả kiểm chứng |
|---|---|---|
| **V0 Java4Shell:** Base64 header JWT được decode **trước** khi kiểm chữ ký; JDK dùng tag trôi | **B1:** kiểm HMAC trên chuỗi thô trước, chỉ decode khi chữ ký đúng; token tối đa 2048 ký tự, chỉ nhận ký tự base64url ([JwtTokenProvider](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/infrastructure/security/JwtTokenProvider.kt)); pin Temurin 25.0.5.1 theo digest ([Containerfile](https://github.com/ho1ow/4-9/blob/main/Containerfile)) | [Phase2SecurityTest](https://github.com/ho1ow/4-9/blob/main/src/test/kotlin/example/kronyka/infrastructure/security/Phase2SecurityTest.kt) |
| **V1:** token ký bằng secret mặc định đọc được user khác | **B2:** không có giá trị mặc định; app không khởi động nếu secret thiếu, dưới 32 byte, hoặc trùng chuỗi cũ | **200 → 401** |
| **V2 / V27 / V24:** seller tự đặt giá; bán giá 0; không giới hạn tiền | **B3:** chặn `bidderId == sellerId`; `floor_price ≥ 1`; `@Max` cho các trường tiền | 201 → **403** / **400** |
| **V6, V8, V19, V20, V21, V26:** 500 lộ SQL; body 10 MB được nhận; JSON lenient (lách WAF); phản chiếu input | **B4:** `isLenient = false`; [GlobalExceptionHandler](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/presentation/advice/GlobalExceptionHandler.kt) trả 404/405/413/415, 500 chỉ kèm `traceId`, DB chết → 503 + `Retry-After`; [RequestSizeLimitFilter](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/infrastructure/config/RequestSizeLimitFilter.kt); giới hạn độ dài và ký tự của trường | 14 case suite: FAIL → PASS |
| **V4 / V5:** đăng nhập dồn dập kéo sập luồng đọc; dò được user qua thời gian phản hồi | **B6:** [BoundedPasswordEncoder](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/infrastructure/security/BoundedPasswordEncoder.kt): semaphore (số CPU − 1), chờ tối đa 1 s rồi 503; user không tồn tại vẫn chạy BCrypt với hash giả | Xem 4.2; thời gian 39 / 127 ms → 91 / 85 ms |
| Không có lớp chắn, không giới hạn tốc độ | **B7:** [nginx.conf](https://github.com/ho1ow/4-9/blob/main/gateway/nginx.conf): rate limit (auth 10 r/s mỗi IP, mua 2 r/s mỗi token), body tối đa 16 KB, cân bằng tải app×2, cache `/price` + huỷ cache khi bán, lỗi trả JSON, chỉ mở `/api` | Spam mua → 429; body 20 KB → 413 |
| **V14 / V16 / V25:** lộ `second_bidder_id`, OpenAPI, chi tiết health | **B8:** không serialize các trường này; profile `prod` tắt Scalar; `show-details: never` | 3 case suite PASS |
| Không lọc payload tấn công | **B9:** ModSecurity + OWASP CRS 4 trước gateway; keepalive; bỏ qua CRS với GET đọc an toàn (whitelist chặt, [REQUEST-900](https://github.com/ho1ow/4-9/blob/main/gateway/waf/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf)) | [waf_payloads.py](https://github.com/ho1ow/4-9/blob/main/bench/functional/waf_payloads.py): xem 4.2 |
| Client phải hỏi giá Dutch liên tục | Trình duyệt `no-cache` + ETag (304); Nginx `X-Accel-Expires` = số giây tới lần giảm giá kế tiếp; SSE `/price/stream` ([DutchPriceStreams](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/application/auction/DutchPriceStreams.kt)) | 200/200 client SSE nhận đúng sự kiện |

### 4.2. Kết quả và trade-off

| Bài đo | V0 | Phase 2 | Nguồn |
|---|---:|---:|---|
| Đọc 300 + đăng nhập 40 req/s: đọc p95 | 3.258 ms | **38 ms** | K |
| Đọc 300 + đăng nhập 40 req/s: lỗi | 47,48% | **4,48%** | K |
| Đăng nhập 40 req/s: p95 / lỗi | 4.874 ms / 6,56% | 1.122 ms / **27,23%** | K |
| WAF: payload chặn bởi rule / không tới app / chặn nhầm | — | 14/16 / **16/16** / **0/10** | VM |
| Đọc qua WAF 800 req/s, p95 | — | 42 ms (bản đầu ở 400 req/s: 11.974 ms) | VM |
| Hỏi giá 1000 req/s: số request tới app | 30.000 | **3** | VM |
| Thấy "đã bán" khi hỏi giá qua gateway | — | **0,07 s** (trung vị) | VM |

<img src="docs/phase2/charts/03_read_under_login.png" alt="Đọc khi có đăng nhập dồn dập" width="480">

<img src="docs/phase2/charts/06_price_requests.png" alt="Hỏi giá Dutch: request tới app" width="480">

<img src="docs/phase2/charts/07_waf_tuning.png" alt="WAF: p95 qua các bước tối ưu" width="480">

**Trade-off:**
- Bulkhead **chủ động từ chối** đăng nhập vượt năng lực (27% trên 4 vCPU dùng chung) để bảo vệ luồng đọc. Trên VM có 4 lõi riêng thì tỉ lệ từ chối là 0%.
- WAF tốn CPU: cần lõi riêng. GET đọc an toàn được bỏ qua CRS, vì app đã kiểm tra các tham số này.
- Rate limit theo IP: nhiều người dùng sau cùng một NAT có thể bị giới hạn chung.

---

## 5. Phần C — Đo lường, Redis & sẵn sàng

**Vấn đề ở V0:**
- Một app, PostgreSQL mở cổng ra ngoài.
- Không có giám sát, backup, failover; container không giới hạn RAM (heap JVM khoảng 5 GB).
- Flash sale Dutch: mỗi người thua vẫn tốn một lượt DB.

### 5.1. Cải tiến và Core Implementation

| Vấn đề / biểu hiện | Giải pháp và Core Implementation | Kết quả kiểm chứng |
|---|---|---|
| Không đo được trước/sau một cách tái lập | **C1–C3:** [baseline.js](https://github.com/ho1ow/4-9/blob/main/bench/k6/baseline.js) (open model, nhiều kịch bản), [suite.py](https://github.com/ho1ow/4-9/blob/main/bench/functional/suite.py), notebook Kaggle, [run_all_results.sh](https://github.com/ho1ow/4-9/blob/main/bench/scripts/run_all_results.sh) | Có cặp V0/Phase 2 cùng commit, cùng seed |
| Một app, DB lộ cổng, không giới hạn tài nguyên | **C4:** [compose.phase2.yaml](https://github.com/ho1ow/4-9/blob/main/compose.phase2.yaml): 14 service, `mem_limit`, `restart: unless-stopped`, PostgreSQL đã chỉnh tham số, không mở cổng; Flyway | Heap JVM 5 GB → 1,2 GB |
| Flash sale: 500 người mua tranh nhau một dòng | **C5:** so 3 phương án; chọn **hàng đợi Redis Streams** ([RedisDutchPurchaseQueue](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/infrastructure/redis/RedisDutchPurchaseQueue.kt)): xử lý lần lượt, nhớ "đã bán" trong bộ nhớ, Redis bật AOF | Xem 5.2 |
| Redis chết làm request lỗi theo | **C6:** circuit breaker Resilience4j quanh mọi lời gọi Redis, fallback xuống DB ([ResilientCall](https://github.com/ho1ow/4-9/blob/main/src/main/kotlin/example/kronyka/infrastructure/resilience/ResilientCall.kt)) | Tắt Redis: 0% lỗi |
| Không có giám sát | **C7:** Prometheus (app, postgres/redis exporter, `pg_stat_statements`), [16 rule](https://github.com/ho1ow/4-9/blob/main/monitoring/prometheus/rules/kronyka.rules.yml), Grafana, Loki | Alert bật đúng khi thử tắt thành phần |
| App chết là sập; deploy gây gián đoạn; mất DB không phục hồi được | **C8:** [availability.sh](https://github.com/ho1ow/4-9/blob/main/bench/scripts/availability.sh), [rolling-restart.sh](https://github.com/ho1ow/4-9/blob/main/ops/rolling-restart.sh), backup + [restore](https://github.com/ho1ow/4-9/blob/main/ops/restore-backup.sh), [failover runbook](https://github.com/ho1ow/4-9/blob/main/ops/failover-to-replica.sh); CI GitHub Actions | Xem 5.2 |
| Không có bản sao dữ liệu | **C10:** streaming replica (hot standby), [bằng chứng](https://github.com/ho1ow/4-9/blob/main/docs/phase2/C10_EVIDENCE.md) | Độ trễ đồng bộ 0 byte; thấy dữ liệu trên replica sau 92 ms |

### 5.2. Kết quả và trade-off

| Bài đo | V0 | Phase 2 | Nguồn |
|---|---:|---:|---|
| Flash Dutch 500 người mua: p95 người mua | 848 ms | 717 ms | K |
| Flash Dutch: câu `UPDATE auction` mỗi lượt bán | khoảng vài trăm | **1** (mua thẳng 10–53, cổng Redis 21–109) | VM |
| Flash Dutch, cấu hình cuối: p95 người mua | 142 ms | **114 ms** (riêng hàng đợi: 211 ms) | VM |
| Tắt `app2` / Redis / replica / restart primary | Không có dự phòng | **0% lỗi** cả 4 trường hợp | VM |
| Mất PostgreSQL primary | Sập | Ghi lại được sau **31 s**; đọc vẫn chạy; ghi trả 503 | VM |
| Deploy phiên bản mới | Gián đoạn | **0/1.036** request lỗi | VM |
| Backup → khôi phục | Không có | Thành công trong 1 s | VM |

<img src="docs/phase2/charts/05_dutch_updates.png" alt="Flash Dutch: số câu UPDATE" width="480">

**Trade-off:**
- Hàng đợi thêm lượt gọi Redis, và yêu cầu Redis lưu đĩa (AOF, `noeviction`). Đổi lại DB gần như không chịu tải trong flash sale.
- Cổng Redis `SET NX` **bị loại** vì timeout khi CPU bão hoà, làm circuit mở và đẩy request xuống DB.
- Hai instance trên cùng một máy chủ yếu tăng **tính sẵn sàng**, không tăng thông lượng.
- Failover vẫn thủ công; PostgreSQL primary vẫn là điểm lỗi đơn.

---

## 6. Tổng kết Phase 2

- **A:** bảo đảm tính đúng khi xử lý đồng thời (C1–C4, có race test trên PostgreSQL thật), tăng hiệu năng đọc (index, keyset, cache), settle an toàn trên nhiều instance.
- **B:** sửa các lỗ hổng xử lý được trong code (V0–V30); thêm gateway, WAF và bulkhead để luồng đọc không bị đăng nhập dồn dập hay tấn công kéo sập.
- **C:** có bộ đo tái lập, giám sát, hàng đợi cho flash sale, dự phòng và quy trình vận hành.
- Giữ nguyên 12 API nghiệp vụ.
