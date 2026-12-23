# Báo cáo tổng kết Task C — Đo lường, Redis và khả năng sẵn sàng

**Ngày cập nhật:** 10/12/2026  
**Phạm vi:** Task C1–C10 trong [đặc tả Task C](../../phase2-task-C.md), [kế hoạch thực thi](TASK_C_EXECUTION_PLAN.md) và [kế hoạch baseline Phase 2](../../phase2-baseline-and-plan.md).  
**Mục đích:** giải thích từng đầu việc C, vai trò của công cụ, cách dự án đã áp dụng, kết quả đo được và những giới hạn còn lại.

## 1. Tóm tắt điều hành

Task C tập trung vào việc chứng minh Phase 2 bằng phép đo có thể lặp lại và kiểm tra vận hành thực tế. Công việc gồm ba nhóm: (1) chuẩn bị, chạy và so sánh benchmark; (2) bảo vệ hệ thống khi Redis, app hoặc database gặp sự cố; (3) thu thập metric, dashboard và bằng chứng cho read replica.

Kaggle rerun2 là cặp so sánh chính: Phase 1 và Phase 2 cùng commit, cùng 50.000 auction, cùng môi trường 4 CPU và 3 lượt đo cho mỗi scenario. Kết quả nổi bật là tải đọc 1.000 req/s tăng từ 572 lên 949 req/s, còn failed giảm từ 43,53% xuống 0%; ở tải đọc 600 req/s, throughput tăng từ 437 lên 569 req/s và failed giảm từ 22,05% xuống 0%. Ngược lại, Login 40 có tỷ lệ HTTP 503 đo riêng tăng từ 5,50% lên 26,31%. Đây là trade-off cần trình bày cùng cải thiện latency, không thể chỉ nhìn vào `http_req_failed` tổng.

Các phép kiểm tra local WSL bổ sung xác nhận C7 có thể đưa backlog lên metric và alert chuyển `pending → firing → resolved`; C10 xác nhận streaming replication, truyền marker, fallback đọc và metric replica chuyển `1 → 0 → 1`. C6 đã chứng minh circuit mở và fallback counter tăng khi Redis dừng, nhưng chưa quan sát được cả hai app trở về state `0` sau phục hồi.

**Đánh giá chung:** Task C đã tạo được bằng chứng thực nghiệm phong phú, nhưng chưa đủ căn cứ để đánh dấu hoàn tất toàn bộ acceptance. Còn thiếu C6 recovery hoàn chỉnh; một số tiêu chí C5 không đạt; ảnh dashboard chưa được cung cấp; Functional Suite có kết quả cũ 90/90 direct và 89/90 qua gateway nhưng chưa có kết quả được gắn chắc chắn với commit Kaggle rerun2.

## 2. Cách đọc báo cáo và vai trò công cụ

| Công cụ / thành phần | Dùng để làm gì trong Task C |
|---|---|
| **Kaggle notebook** | Cung cấp một máy benchmark thống nhất để chạy baseline và Phase 2, lưu môi trường, raw output và metadata. |
| **k6** | Sinh tải theo các kịch bản có tốc độ mục tiêu; xuất request rate, latency, failed, dropped và kết quả nghiệp vụ như mua thành công/conflict. |
| **Docker Compose** | Khởi động ứng dụng và các thành phần phụ thuộc theo một cấu hình có thể tái lập. Compose Phase 2 gồm app x2, PostgreSQL, replica, Redis, gateway/WAF và monitoring. |
| **Prometheus** | Thu thập metric định kỳ từ ứng dụng và exporter, đánh giá recording rules và alert rules. |
| **Grafana** | Hiển thị metric theo thời gian trên dashboard để đọc trạng thái và xu hướng vận hành. Chưa có ảnh dashboard mới được lưu cùng artifact bổ sung. |
| **`pg_stat_statements`** | Đếm số lần gọi và thời gian thực thi SQL ở PostgreSQL; hữu ích để xác định query tốn thời gian nếu snapshot được reset và gắn với đúng khoảng benchmark. |
| **Functional Suite** | Gửi các case chức năng, bảo mật và đồng thời; xác nhận API đúng hợp đồng, ngoài phép đo tải. |

Trong các bảng benchmark, `p95/p99` là độ trễ mili giây: 95% hoặc 99% request hoàn tất không vượt quá giá trị đó. `Failed` là tỷ lệ request mà k6 xếp vào failed; với Dutch flash, HTTP 409 của người thua có thể được tính là failed theo mặc định dù đó là kết quả nghiệp vụ dự kiến. `n/a` nghĩa là artifact không cung cấp metric, không có nghĩa metric bằng 0.

## 3. Môi trường và tính so sánh của baseline

| Thuộc tính | Phase 1 baseline | Phase 2 |
|---|---|---|
| Run ID | `20261209T174959Z_06cc2cc8` | Cùng run ID |
| Git commit | `a0a3be5d13e6c770b0387d86e9c2b6e60a74d9af` | Cùng commit |
| Thời gian UTC | 09/12/2026 17:55:21–18:15:34 | 09/12/2026 18:17:16–18:37:36 |
| Dataset | 50.000 auction: 25.000 Dutch + 25.000 Vickrey | Cùng dataset shape/count |
| Lượt đo | 3 lượt × 10 scenario = 30 raw JSON | 3 lượt × 10 scenario = 30 raw JSON |
| Máy chạy | Kaggle Linux x86_64, Intel Xeon 2,20 GHz, 4 CPU logic | Cùng môi trường |
| Giới hạn container | CPU cgroup tương đương 4 CPU; memory limit 30 GiB | Cùng giới hạn |
| Runtime | Temurin 25.0.5.1, k6 2.4.0, PostgreSQL 18.7, Redis 7.0.15 | Cùng phiên bản |
| Toggle | Tất cả `KRONYKA_FEATURE_*` tắt | KEYSET, CACHE, OUTBOX, SETTLE_SKIP_LOCKED, BULKHEAD, CIRCUIT_BREAKER, DUTCH_QUEUE bật; DUTCH_GATE và READ_REPLICA tắt |

Cặp benchmark này so sánh cấu hình toggle tắt với cấu hình Phase 2 trên cùng build và dữ liệu. Nó không phải so sánh hai commit khác nhau. Read replica bị tắt trong benchmark Kaggle; vì vậy hiệu quả C10 không nằm trong bảng before/after Kaggle mà được kiểm tra riêng trên Compose local.

## 4. Bảng so sánh hiệu năng Kaggle

Các giá trị là summary median của ba lượt mỗi scenario. Latency là p95/p99 mili giây.

| Scenario | Tải mục tiêu | req/s P1 → P2 | Failed % P1 → P2 | Dropped P1 → P2 | p95/p99 chính P1 → P2 | Nhận định |
|---|---:|---:|---:|---:|---|---|
| Read 200 | 200 req/s | 192 → 191 | 0% → 0% | n/a → n/a | 11/16 → 7/10 ms | Gần tương đương; Phase 2 giảm nhẹ latency. |
| Read 400 | 400 req/s | 382 → 381 | 0% → 0% | n/a → n/a | 308/565 → 3/11 ms | Throughput tương đương, latency giảm rõ. |
| Read 600 | 600 req/s | 437 → 569 | 22,05% → 0% | 2.976 → n/a | 3.050/3.082 → 3/12 ms | Phase 2 đạt gần tải yêu cầu với latency và failed thấp hơn nhiều. |
| Read 1.000 | 1.000 req/s | 572 → 949 | 43,53% → 0% | 10.370 → n/a | 3.075/3.162 → 4/17 ms | Cải thiện lớn về throughput, latency và failed. Phase 2 vẫn chưa đạt đủ 1.000 req/s thực nhận. |
| Login 20 | 20 req/s | 22 → 21 | 0% → 0% | n/a → n/a | 106/115 → 109/116 ms | Hiệu năng gần như không đổi. |
| Login 40 | 40 req/s | 35 → 36 | 4,70% → 22,52%* | n/a → n/a | 4.403/5.870 → 1.109/1.120 ms | Latency giảm mạnh nhưng tỷ lệ HTTP 503 riêng tăng; đây là trade-off đáng chú ý của bulkhead. |
| Read 300 + login 40 | 300 + 40 req/s | 238 → 266 | 42,39% → 3,85% | 915 → n/a | Read 3.208/3.286 → 22/57 ms | Luồng đọc được bảo vệ tốt hơn khi đăng nhập đồng thời. Login vẫn có 503 đáng kể. |
| Dutch flash | 500 buyer + 300 read/s | 184 → 169 | 3,70% → 3,70% | 34 → n/a | Read 371/997 → 8/166; buy 1.480/1.918 → 441/625 ms | Read và buy latency cải thiện, throughput giảm; Phase 2 không xuất dropped metric. |
| Vickrey commit | 300 req/s | 251 → 242 | 0% → 0% | n/a → n/a | 9/23 → 13/19 ms | Gần tương đương; Phase 2 p99 tốt hơn một chút nhưng p95/throughput kém nhẹ. |

\* Summary `http_req_failed` tính trên toàn bộ request của lượt k6, bao gồm fixture/setup. Bộ đếm riêng của Login 40 cho thấy Phase 1 có 66/1.201 = 5,50% HTTP 503 và Phase 2 có 316/1.201 = 26,31%. Tất cả lỗi Login đo tải ở scenario này là 503; không có 429 hoặc status khác. Với workload hỗn hợp, Login 503 giảm 518/1.200 = 43,17% xuống 401/1.200 = 33,42%, dù failed chung của mọi request giảm còn 3,85%.

### Diễn giải kết quả tải

- **Đọc là nhóm cải thiện rõ nhất.** Ở mức 600 req/s, Phase 2 tăng throughput khoảng 30% và p95 giảm từ khoảng 3,05 giây xuống 3 ms. Ở mức 1.000 req/s, throughput tăng khoảng 66%; failed chung về 0%, nhưng throughput thực nhận 949 req/s vẫn thấp hơn tốc độ yêu cầu.
- **Đăng nhập thể hiện đánh đổi của giới hạn tải.** Phase 2 phản hồi Login 40 nhanh hơn nhiều và bảo vệ các request đọc trong workload hỗn hợp, nhưng từ chối nhiều request đăng nhập hơn bằng HTTP 503. Đây có thể là load shedding có chủ đích từ bulkhead; báo cáo không xem 503 là thành công nghiệp vụ.
- **Dutch flash vẫn cần tối ưu theo tiêu chí độ trễ người thua.** Kaggle cho thấy buy p95 Phase 2 là 441 ms. Các phép thử local C5 còn cho p95 mua cao hơn nhiều ngưỡng 20 ms.
- **Vickrey commit không phải điểm nghẽn nổi bật trong phép đo này.** Throughput thay đổi nhẹ và latency ở mức vài chục ms.

## 5. CPU, bộ nhớ và truy vấn PostgreSQL

CPU trong summary tài nguyên được tính theo phần trăm của một core; hệ thống có 4 CPU logic. RSS là bộ nhớ thường trú của process. CPU peak là mẫu cao nhất, không phải mức trung bình kéo dài.

| Tài nguyên peak trong toàn pha | Phase 1 | Phase 2 | Thay đổi quan sát |
|---|---:|---:|---|
| App CPU | 393,4% | 378,4% | Giảm nhẹ; cả hai vẫn có thời điểm gần dùng đủ 4 core. |
| App RSS | 2,19 GB | 0,66 GB | Giảm đáng kể trong lần chạy này. |
| PostgreSQL CPU tổng | 312,3% | 86,9% | Peak giảm rõ; mức tải được phân phối/giảm bởi các tối ưu đọc và cache. |
| PostgreSQL RSS tổng | 0,68 GB | 0,71 GB | Gần tương đương; không có bằng chứng RAM DB giảm. |
| Cgroup memory peak | 9,06 GB | 7,12 GB | Peak giảm khoảng 21%. |

Ở scenario read 1.000, median peak theo ba lượt: app CPU khoảng 313%→258%, app RSS khoảng 1,85→0,61 GiB; PostgreSQL CPU khoảng 277%→47%, PostgreSQL RSS khoảng 0,61→0,64 GiB; memory cgroup khoảng 8,14→5,54 GiB. Đây là peak được lấy mẫu mỗi giây trong các lần đo, không phải benchmark memory/CPU tổng quát cho mọi workload.

Snapshot `pg_stat_statements` sau seed reset cho `SELECT COUNT(*) FROM auction` ghi nhận 143.937 calls, tổng 2.563.783 ms, trung bình 17,81 ms ở Phase 1; Phase 2 ghi 8.863 calls, tổng 92.004 ms, trung bình 10,38 ms. Số lần gọi giảm mạnh cùng với latency trung bình thấp hơn, phù hợp với việc query path/cache của Phase 2 giảm số lần chạm DB. Không nên quy toàn bộ mức giảm cho một thay đổi riêng lẻ vì cấu hình Phase 2 bật nhiều toggle cùng lúc.

## 6. Đánh giá từng nhiệm vụ C1–C10

### C1 — Bộ công cụ benchmark có thể lặp lại

**C1 làm gì:** chuẩn hóa kịch bản tải, seed dữ liệu, Functional Suite, runner k6, bộ tổng hợp và metadata. Mục đích là để một kết quả có thể truy ngược về raw JSON, cấu hình, commit và môi trường.

**Dự án áp dụng:** `bench/k6/baseline.js` có các scenario đọc, login, mixed, Dutch flash và commit; `run_k6.sh`, `run_baseline.sh`, `summarize.py`, `write_metadata.py` lưu JSON/log/summary. Runner dùng warm-up riêng và ba lần đo.

**Kết quả:** Kaggle rerun2 có 30 JSON mỗi pha, ba lượt trên mười scenario, metadata có run ID, commit, toggle, seed và môi trường; status Login và CPU/RAM cũng được thu thập. Functional Suite direct cũ đạt 90/90 và gateway 89/90 nhưng chưa gắn được với commit Kaggle rerun2.

**Đánh giá:** phần tái lập benchmark đã được áp dụng và có artifact. Để chốt trọn C1 cần lưu Functional Suite JSON cùng provenance final commit và triage case gateway 429. Các giá trị dropped bị thiếu phải giữ là `n/a`, không thay bằng 0.

### C2 — Notebook Kaggle và môi trường đo chuẩn

**C2 làm gì:** tự động dựng môi trường benchmark trên Kaggle để baseline và Phase 2 chạy trên cùng CPU, runtime, PostgreSQL/Redis và công cụ tải.

**Dự án áp dụng:** notebook cài/kiểm tra môi trường, build và chạy hai cấu hình, seed dataset, thu lscpu/Java/version, raw k6, metadata, log, CPU/RAM và query snapshots.

**Kết quả:** rerun2 ghi nhận Linux Kaggle, Xeon 2,20 GHz, 4 CPU, cgroup memory limit 30 GiB, Temurin 25.0.5.1, k6 2.4.0, PostgreSQL 18.7 và Redis 7.0.15. AVX-512 không được liệt kê trong `lscpu`.

**Đánh giá:** notebook đã có một lần chạy đủ dữ liệu cho cả hai pha; artifact lần chạy này được dùng trong báo cáo. Đây là bằng chứng của lần chạy cụ thể, không phải bảo đảm mọi session Kaggle đều giống hệt.

### C3 — Baseline chính thức và so sánh before/after

**C3 làm gì:** tạo mốc Phase 1 có thể so sánh với Phase 2 bằng cùng dữ liệu và môi trường. Baseline cho biết hệ thống cũ chịu tải đến đâu và nghẽn ở đâu.

**Dự án áp dụng:** dùng cùng commit với mọi feature toggle tắt làm Phase 1; Phase 2 bật các toggle của gói cải tiến. Hai pha cùng 50.000 auction và run ID, mỗi scenario chạy ba lần.

**Kết quả:** baseline cho thấy tải đọc 600 req/s có 22,05% failed, p95 3.050 ms; tải đọc 1.000 có 43,53% failed, p95 3.075 ms. App log Phase 1 ghi 16 lần Hikari timeout trong rerun2; query và CPU/RAM snapshot được tách sau seed.

**Đánh giá:** baseline và cặp before/after có provenance tốt. Tuy nhiên Phase 2 bật nhiều cải tiến đồng thời, nên so sánh này chứng minh hiệu quả của gói cấu hình tổng thể, không cô lập được đóng góp nhân quả của từng toggle.

### C4 — Stack Compose Phase 2

**C4 làm gì:** xác nhận toàn bộ dịch vụ có thể khởi động và kết nối đúng trước khi đo hoặc thử fault.

**Dự án áp dụng:** Compose ghép app và app2, PostgreSQL primary, Redis, PostgreSQL replica, gateway/WAF, Prometheus, Grafana, exporters và dịch vụ vận hành khác.

**Kết quả:** bundle C4/C7 ghi nhận 14 service đang hoạt động, app/app2 và gateway healthy, bốn target Prometheus up, `pg_stat_statements` có mặt; public gateway trả 404 cho đường metrics. `promtool` báo 16 rules hợp lệ ở lần kiểm tra bổ sung.

**Đánh giá:** bằng chứng khởi động và giám sát cơ bản đạt. Cần phân biệt snapshot lúc thử với trạng thái stack ở thời điểm đọc báo cáo.

### C5 — Dutch flash-sale: direct, Redis gate và Redis Streams queue

**C5 làm gì:** giảm tranh chấp khi nhiều người mua cùng một Dutch auction và so sánh ba đường xử lý mà vẫn để PostgreSQL quyết định giao dịch cuối cùng.

**Dự án áp dụng:** direct đi thẳng qua xử lý DB; gate dùng Redis `SET NX` để chỉ cho một request đi tiếp; queue đưa lệnh mua vào Redis Streams để xử lý có trật tự. Compose hiện bật queue mặc định, gate tắt.

| Mode local WSL | req/s | Failed* | Read p95/p99 | Buy p95/p99 | Buy 200/409/other | Dropped | Đánh giá |
|---|---:|---:|---|---|---|---:|---|
| Direct | 153 | 3,70% | 58/588 ms | 928/1.105 ms | 1/499/26 ở summary; run đầu bất thường | 724 | Read p95 cao hơn mục tiêu 50 ms; có response ngoài 200/409. |
| Redis gate | 155 | 3,71% | 18/684 ms | 665/876 ms | 1/499/n/a | 154 median summary | Đúng một winner và 499 conflict; read p95 đạt, buy p95 chưa đạt 20 ms. |
| Redis Streams queue | 155 | 3,71% | 7/192 ms | 432/518 ms | 1/499/n/a | 59 median summary | Latency tốt nhất trong ba mode; buy p95 vẫn cao hơn mục tiêu. |

\* `Failed` có thể bao gồm 409 conflict dự kiến. Các lượt dùng WSL, Java 25.0.1, thiếu seed count và toggle values ngoài Dutch mode trong metadata; không gộp trực tiếp với số Kaggle.

**Đánh giá:** đúng quy tắc một người thắng và 499 conflict được ghi nhận ở gate/queue. Queue cho kết quả latency tốt nhất trong phép đo local, nhưng buy p95 432 ms chưa đạt ngưỡng dưới 20 ms; gate-rejected counter và DB update volume chưa được lưu. C5 vì vậy có kết quả so sánh nhưng chưa đạt toàn bộ acceptance latency/diagnostic.

### C6 — Redis fallback và circuit breaker

**C6 làm gì:** phát hiện Redis lỗi hoặc quá chậm, tạm ngừng gọi Redis và chuyển sang fallback để giảm lỗi lan truyền.

**Dự án áp dụng:** `ResilientCall` bao quanh các lệnh Redis; breaker có cửa sổ 20 call, tối thiểu 5 call, ngưỡng lỗi 50%, slow-call threshold 200 ms và thời gian open 5 giây. Metric gồm `kronyka_circuit_state` (0 closed, 1 half-open, 2 open) và `kronyka_redis_fallback_total`.

**Kết quả:** khi Redis dừng, `redis-dutch-gate` đạt state 2 trên cả hai app; fallback counter tăng app 171→175 và app2 158→341 ở hai snapshot. Workload Dutch trả 1×200 và 499×409; summary ghi 3,73% failed, 112 dropped. Sau khôi phục, workload thứ hai cho 1×200/499×409, 3,84% failed, 507 dropped. Trong 100 mẫu hồi phục, app đi từ 2 sang 1 nhưng app2 vẫn 2; counter ở snapshot cuối không tăng thêm.

**Đánh giá:** đã chứng minh circuit mở và fallback được gọi. Chưa chứng minh recovery hoàn tất về state 0 trên cả hai app; C6 còn mở. Failed tổng ở phép thử Dutch không thể hiểu là lỗi không dự kiến nếu chưa tách 409.

### C7 — Prometheus, alert và dashboard

**C7 làm gì:** cung cấp khả năng quan sát để người vận hành biết ứng dụng đang khỏe không, tải/độ trễ ra sao và khi nào một ngưỡng vận hành bị vượt.

**Dự án áp dụng:** Micrometer xuất metrics từ app; Prometheus scrape app, PostgreSQL exporter và Redis exporter; rules tạo recording series và alert; Grafana hiển thị RPS, latency, DB pool, cache, circuit, replica, settlement và alert.

**Kết quả:** bốn scrape target up trong bundle C4/C7; `promtool` thành công với 16 rules. Kiểm tra bổ sung chèn 5.000 hàng outbox tổng hợp; 1.400 pending bị giữ khóa. Gauge trên cả hai app là 1.400; alert `KronykaOutboxBacklog` chuyển pending rồi firing. Sau khi mở khóa, gauge về 0 và truy vấn `ALERTS` rỗng; 5.000 hàng thử được xóa.

**Đánh giá:** chu trình metric backlog và alert pending→firing→resolved đã được xác nhận bằng Prometheus API. Đây là test monitoring dùng dữ liệu tổng hợp, không chứng minh event được sinh qua endpoint nghiệp vụ. Chưa có ảnh dashboard Grafana được lưu trong artifact.

### C8 — Fault injection và khả năng sẵn sàng

**C8 làm gì:** mô phỏng mất một thành phần trong khi có tải để xem hệ thống tiếp tục phục vụ hay phục hồi thế nào.

**Dự án áp dụng:** script gửi tải đọc 200 req/s qua gateway và lần lượt dừng app2, Redis, replica hoặc restart primary PostgreSQL; probe liên tục ghi thời gian lỗi và phục hồi.

| Fault | Throughput quan sát | Failed k6 | Read p95/p99 | Probe lỗi trong fault | Probe đầu tiên thành công sau restore |
|---|---:|---:|---|---:|---:|
| Dừng app2 | 191,48 req/s | 0,00% | 10/33 ms | 0/57 | 0,10 s |
| Dừng Redis | 192,05 req/s | 0,00% | 10/30 ms | 0/55 | 0,01 s |
| Dừng replica | 192,38 req/s | 0,00% | 7/26 ms | 0/56 | 0,26 s |
| Restart primary | 191,56 req/s | 0,00% | 5/11 ms | 0/3 | 0,13 s |

**Đánh giá:** các lượt đọc được ghi nhận không có failed request trong fault window. Tuy nhiên restart primary chỉ có ba probe trong cửa sổ ngắn 1,074 giây; kết quả không chứng minh tính sẵn sàng của thao tác ghi hoặc mọi thời điểm. C8 có bảng kết quả, nhưng alert transition của từng fault chưa được lưu đầy đủ.

### C9 — Báo cáo before/after và giải thích trade-off

**C9 làm gì:** biến output kỹ thuật thành kết luận có thể kiểm chứng: so sánh trước/sau, giải thích giới hạn, dẫn đường tới raw evidence và nêu rõ phần chưa đạt.

**Dự án áp dụng:** báo cáo này kết hợp bảng benchmark Kaggle, CPU/RAM, query stats, Dutch comparison, fault runs, Redis circuit và replica.

**Đánh giá:** tài liệu đã tổng hợp được kết quả chính và trade-off, nhưng một số yêu cầu của C9 vẫn còn: Functional Suite có provenance đúng commit rerun2; ảnh Grafana; các giới hạn C5/C6; và cần bảo đảm các artifact trong `bench/results/` được lưu cùng hồ sơ nộp (thư mục này hiện bị gitignore theo cấu hình repo).

### C10 — PostgreSQL streaming read replica

**C10 làm gì:** chuyển một số giao dịch chỉ đọc sang replica để giảm tải primary, đồng thời quay lại primary nếu replica không khả dụng.

**Dự án áp dụng:** Compose chạy PostgreSQL hot standby bằng `pg_basebackup`; datasource routing gửi transaction read-only sang replica; health check theo dõi replica và fallback sang primary. Các luồng mua, ghi, auth và giá Dutch được quy định dùng primary.

**Kết quả:** primary báo replica `streaming`, `async`, lag 0 bytes; marker `c10-20261209T202835Z` ghi ở primary được đọc từ replica. List API trả 30/30 HTTP 200 khi replica chạy và 30/30 khi replica dừng; log ghi `Read replica is now DOWN (reads go to primary)`. Gauge `kronyka_replica_up` được lấy mẫu trực tiếp và qua Prometheus: 0 trên cả hai app khi down, sau đó 1 trên cả hai khi replica phục hồi; primary lại báo streaming, lag 0.

**Đánh giá:** C10 đã có bằng chứng runtime cho streaming, replication, routing fallback và metric phục hồi. Alert `ReadReplicaDown` firing/resolved và routing của từng loại endpoint nhạy cảm chưa được lưu riêng.

## 7. Bảng trạng thái theo đầu việc

| Task | Đã áp dụng / đã chạy | Hiệu quả ghi nhận | Trạng thái hiện tại |
|---|---|---|---|
| C1 | Runner, scenario, metadata, raw JSON, summary, warm-up | Có thể truy vết 30 lượt mỗi pha | Đã có bằng chứng chính; Functional Suite final commit còn thiếu |
| C2 | Notebook Kaggle chạy và thu môi trường/artifact | Môi trường benchmark nhất quán | Đã chạy trong rerun2 |
| C3 | Baseline toggle-off và Phase 2 toggle-on, 50k seed | Baseline chính thức để so sánh | Đã có cặp đo; nhiều toggle cùng bật nên không cô lập từng cải tiến |
| C4 | Compose, health, Prometheus targets/rules | Stack và bốn target hoạt động | Có bằng chứng đạt cho lần chạy được ghi |
| C5 | Direct/gate/queue, ba lần đo mỗi mode | Queue latency tốt nhất; đúng 1 winner/499 conflicts ở queue/gate | Đo xong; buy p95 chưa đạt <20 ms, một số counter/DB volume thiếu |
| C6 | Redis outage, state và fallback; workload sau phục hồi | Breaker mở, fallback tăng; app tới half-open | Chưa hoàn tất: app2 vẫn open, chưa thấy cả hai về 0 |
| C7 | Gauge backlog và alert thử với 5k hàng tổng hợp | 1.400 pending; pending→firing→resolved | Metric/alert đã kiểm tra; chưa có ảnh dashboard hoặc event nghiệp vụ thật |
| C8 | Bốn fault dưới tải đọc | Các lượt ghi nhận 0% k6 failed | Có kết quả; restart primary có ít probe; alert transitions chưa đủ |
| C9 | Báo cáo này và các báo cáo kết quả trước đó | So sánh và trade-off đã được diễn giải | Còn cần chốt provenance suite, ảnh/dashboard và liên kết artifact nộp |
| C10 | Streaming, marker, list routing fallback, metric | 30/30 HTTP 200 up/down; metric 1→0→1 | Đã xác nhận hành vi chính; alert/endpoint routing chi tiết chưa lưu |

## 8. Kết luận dự án

Phase 2 cải thiện đáng kể khả năng chịu tải của các luồng đọc trên môi trường Kaggle đã đo. Ở mức tải đọc 600–1.000 req/s, latency và failed giảm mạnh; CPU PostgreSQL và memory cgroup peak cũng thấp hơn ở các mẫu benchmark. Dữ liệu `pg_stat_statements` cho thấy query count của `SELECT COUNT(*) FROM auction` giảm từ 143.937 xuống 8.863 trong snapshot benchmark sau reset, phù hợp với việc Phase 2 giảm số lần gọi DB.

Các cải tiến có đánh đổi thực tế. Bulkhead khiến Login 40 trả nhiều 503 hơn để giới hạn hàng đợi và bảo vệ tài nguyên; Dutch gate/queue giữ đúng một người thắng nhưng latency người mua thua vẫn cao hơn mục tiêu 20 ms; circuit breaker đã mở khi Redis lỗi nhưng chưa quan sát đủ chu trình trở về closed trên cả hai app. C7 và C10 có bằng chứng metric/replication tốt, dù ảnh dashboard và một số alert vận hành còn thiếu.

**Kết luận:** dự án đã triển khai và đo được phần lớn phạm vi Task C, nhưng chưa nên tuyên bố mọi acceptance đã đạt. Phần còn rõ nhất là hoàn tất C6 recovery; quyết định cách ghi nhận mục tiêu C5 chưa đạt; lưu ảnh dashboard nếu hồ sơ yêu cầu; và gắn Functional Suite với đúng commit/cấu hình cuối cùng.

## 9. Danh mục bằng chứng

- [Kaggle rerun2 — metadata và summaries](../../bench/results/kaggle_c1_c3_rerun2/phase1/phase1_metadata.json), [Phase 1 summary](../../bench/results/kaggle_c1_c3_rerun2/phase1/summary_phase1.md), [Phase 2 metadata](../../bench/results/kaggle_c1_c3_rerun2/phase2/phase2_metadata.json), [Phase 2 summary](../../bench/results/kaggle_c1_c3_rerun2/phase2/summary_phase2.md).
- [CPU/RAM summary Phase 1](../../bench/results/kaggle_c1_c3_rerun2/phase1/phase1_resource_summary.json), [CPU/RAM summary Phase 2](../../bench/results/kaggle_c1_c3_rerun2/phase2/phase2_resource_summary.json).
- C6: `bench/results/c6_circuit_samples.txt`, `c6_circuit_recovery_samples.txt`, `c6_redis_down_r1.json`, `c6_redis_recovered_r1.json`, `summary_c6_redis_down.md`, `summary_c6_redis_recovered.md`.
- C7: `bench/results/c7_outbox_lock.txt`, `c7_outbox_alert_samples.txt`; `promtool check rules` reported `SUCCESS: 16 rules found`.
- C8: [availability summary](../../bench/results/availability_phase2.md) and the matching JSON/log/event/probe files in `bench/results/`.
- C10: `bench/results/c10_pg_stat_replication.txt`, `c10_list_status_replica_up.txt`, `c10_list_status_replica_down_rerun.txt`, `c10_fallback_app_rerun.log`, `c10_replica_metric_down_samples.txt`, `c10_replica_metric_recovery_samples.txt`.
- C5: [Direct](../../bench/results/summary_c5_direct.md), [Redis gate](../../bench/results/summary_c5_gate.md), [Redis Streams queue](../../bench/results/summary_c5_queue.md).

> Artifact files under `bench/results/` are local and ignored by Git in this workspace. Include them in the delivered evidence bundle if the report will be reviewed on another machine.