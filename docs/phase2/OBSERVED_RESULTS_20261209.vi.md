# Kết quả Phase 2 đã thu thập — 09/12/2026

> Đây là bản tổng hợp một phần từ bằng chứng local WSL và hai gói kết quả Kaggle đã lưu trong `bench/results/kaggle_c1_c3_20261207/`. Đây chưa phải báo cáo cuối cùng của Phase 2. Chỗ nào thiếu bằng chứng sẽ ghi rõ là chưa xác minh; không xem số bị thiếu là số 0.

## 1. Metadata lượt đo local WSL C4-C8

| Thông tin | Giá trị quan sát được | Ý nghĩa / giới hạn |
|---|---|---|
| Commit được ghi trong artifact | `80664a6a659309c8b49b4de4f452f274622bb641` | Có trong `git-commit.txt` của bundle C4/C7 và metadata C5 |
| Hệ điều hành | WSL2, Linux kernel `6.6.87.2-microsoft-standard-WSL2`, x86_64 | Đây là phép đo local trên WSL, không phải máy Kaggle |
| CPU | AMD Ryzen 7 6800HS Creator Edition; WSL thấy 4 logical CPU | Chưa có bằng chứng về giới hạn CPU cụ thể của từng container |
| RAM WSL nhìn thấy | 8.329.089.024 byte, khoảng 7,76 GiB | Metadata C5 |
| Java trên host | OpenJDK 25.0.1, bản Homebrew | Thấp hơn yêu cầu Temurin 25.0.5.1 của môi trường Kaggle chuẩn; không dùng kết quả này thay cho phép đo chính thức |
| PostgreSQL client | `psql` 16.15 | PostgreSQL trong Compose là image 18 Alpine. Đây là phiên bản client, không phải phiên bản server |
| k6 | Chạy bằng Docker, image `grafana/k6:latest` | Metadata không lưu phiên bản k6. Log lượt 1 có digest `sha256:3d8e5c7f1d53ec59408c2ffbd9943602a0985ffcbd4a2430ec00f3ffca89796e` |
| Số phiên đã seed | Không được ghi lại | `seed_count` trong metadata là `null`; không thể khẳng định ba lượt C5 cùng dùng bộ dữ liệu cố định 50.000 phiên |
| URL tạo dữ liệu C5 | `http://localhost:8888/api` | Gọi thẳng vào app để tạo fixture |
| URL đo tải C5 | `http://localhost:8000/api` | Đi qua gateway |
| Số lần lặp C5 | 3 lần mỗi mode | Có ba JSON raw cho từng mode |
| Toggle Dutch đã kiểm tra | Direct: gate=false, queue=false; Gate: true/false; Queue: false/true | Script so sánh đã kiểm tra giá trị thực tế ở cả hai app trước lúc chạy |
| Toggle Phase 2 còn lại | Không có trong metadata C5 | Giá trị là `null`; artifact C5 không chứng minh các cải tiến khác đang bật hay tắt |

### Nhận xét về độ tin cậy

Các lượt C5 dùng cùng host WSL, cùng URL đo và cùng số lần lặp; điều đó giúp so sánh sơ bộ ba cách mua Dutch. Tuy nhiên, metadata thiếu số lượng dữ liệu và các toggle khác, Java host thấp hơn bản Java Kaggle, còn phiên bản k6 không được ghi trong metadata. Vì vậy nên dùng chúng để quan sát xu hướng giữa các mode, chưa dùng để tuyên bố hiệu năng Phase 2 chính thức.

## 2. Benchmark Kaggle C1-C3

Hai ZIP Kaggle hiện đã được giải nén vào [`bench/results/kaggle_c1_c3_20261207/`](../../bench/results/kaggle_c1_c3_20261207/). Bộ `bench-results/results` chứa metadata và 30 raw JSON cho mỗi pha (10 scenario × 3 lượt); bộ `notebook-output/kronyka-phase2-results` chứa app log và các snapshot `pg_stat_statements`. Đây là **lượt chạy lại số 2** của C1–C3. Các con số dưới đây lấy từ summary đi cùng raw JSON trong ZIP.

Summary rời đã gửi trước đó được xem là **lượt chạy số 1**; ZIP là **lượt chạy lại số 2**. Các con số khác nhau giữa hai lần là biến thiên giữa các lần chạy, không phải dữ liệu cần gộp. Ví dụ read 1.000: lượt 1 là 675→951 req/s, lượt 2 là 553→947; Login 40 Phase 2 failed lần lượt 20,96% và 27,23%. Lượt 2 được chọn làm kết quả chính cho C1–C3 vì raw JSON và metadata đầy đủ, đồng bộ cùng commit/seed/toggle.

### Môi trường Kaggle ghi nhận được

| Thuộc tính | Giá trị trong output | Nhận xét |
|---|---|---|
| CPU / bộ nhớ nhìn thấy | Intel Xeon @ 2.20 GHz, 4 CPU logic; RAM tổng 33.658.159.104 byte (~31,35 GiB) | Từ metadata; không ghi giới hạn CPU/RAM riêng của tiến trình/containers |
| Hệ điều hành | Linux `6.18.55+`, x86_64 | Cả hai pha dùng cùng môi trường |
| Java / runtime | Temurin OpenJDK 25.0.5.1; k6 native 2.4.0 | Được ghi trong metadata của cả hai pha |
| PostgreSQL / Redis | PostgreSQL client 18.7; Redis server 7.0.15 | Metadata ghi phiên bản client PostgreSQL; app log nhận diện PostgreSQL server 18.7 |
| Spring Boot / app | Spring Boot 4.1.1; app version 0.0.3 | JAR `Kronyka-0.0.3.jar`; profile `prod` |
| Git commit | `80664a6a659309c8b49b4de4f452f274622bb641` | Cùng commit ở Phase 1 và Phase 2 |
| Thời gian chạy (UTC) | Phase 1: 15:35:50–15:56:13; Phase 2: 16:08:57–16:29:31, ngày 09/12/2026 | Khoảng chạy của toàn matrix theo metadata |
| Seed và URL | 50.000; setup và benchmark cùng `http://127.0.0.1:8080/api` | Metadata xác nhận seed count và URL |
| Feature toggles | Phase 1: tất cả false. Phase 2: KEYSET, CACHE, OUTBOX, SETTLE_SKIP_LOCKED, BULKHEAD, CIRCUIT_BREAKER true; DUTCH_GATE, READ_REPLICA false; DUTCH_QUEUE true | Cấu hình thực tế được ghi trong metadata; read replica không được bật |
| Lặp và raw output | `repeat_count=3`; 30 JSON mỗi pha | 10 scenario × 3 lượt được lưu. Metadata không nêu riêng bước warm-up, nên chưa có bằng chứng lưu trữ để xác minh việc warm-up bị loại |

### So sánh kết quả tải Kaggle

Latency tính bằng mili giây. `p95/p99` ở scenario mixed được ghi riêng theo endpoint. `Dropped = n/a` nghĩa là summary không có metric đó; không nên đổi thành 0 khi chưa kiểm tra raw JSON.

| Scenario | Throughput req/s Phase 1 → Phase 2 | Failed % Phase 1 → Phase 2 | Dropped Phase 1 → Phase 2 | p95/p99 Phase 1 → Phase 2 (ms) | Diễn giải |
|---|---:|---:|---:|---|---|
| Read 200 | 193 → 190 | 0% → 0% | n/a → n/a | read 13/21 → 9/12 | Gần tương đương; Phase 2 nhanh hơn nhẹ |
| Read 400 | 356 → 379 | 0,61% → 0% | 668 → n/a | read 1.918/2.762 → 4/12 | Throughput và latency Phase 2 tốt hơn; baseline đã quá tải theo latency |
| Read 600 | 434 → 568 | 23,65% → 0% | 3.176 → n/a | read 3.059/3.097 → 5/16 | Phase 2 tiến gần tải mục tiêu và loại bỏ failed trong summary; p95 giảm mạnh |
| Read 1.000 | 553 → 947 | 45,48% → 0% | 10.969 → n/a | read 3.107/3.181 → 9/33 | Throughput tăng khoảng 71%; failed giảm về 0% theo summary; p95/p99 giảm từ vài giây xuống mili giây |
| Read 300 riêng | 288 → 285 | 0% → 0% | n/a → n/a | read 22/47 → 4/12 | Throughput tương tự; latency thấp hơn |
| Login 20 | 21 → 21 | 0% → 0% | n/a → n/a | login 112/126 → 119/128 | Gần như không đổi |
| Login 40 | 34 → 36 | 6,56% → 27,23% | n/a → n/a | login 4.874/6.122 → 1.122/1.137 | Latency cải thiện nhưng failed tăng mạnh; vẫn là vấn đề cần xử lý/giải thích |
| Read 300 + login 40 | 236 → 263 | 47,48% → 4,48% | 938 → n/a | read 3.258/3.367 → 38/101; login 3.333/3.401 → 1.180/1.236 | Workload hỗn hợp cải thiện mạnh, nhưng Phase 2 vẫn có 4,48% failed |
| Dutch flash | 180 → 165 | 3,71% → 3,70% | 69 → 13 | read 71/490 → 10/544; buy 848/933 → 717/777 | Đọc p95 tốt hơn, p99 cao hơn; throughput giảm, dropped thấp hơn. Cần phân biệt conflict 409 dự kiến với lỗi thật |
| Vickrey commit 300 | 249 → 239 | 0% → 0% | n/a → n/a | commit 17/26 → 16/22 | Latency nhỉnh hơn nhưng throughput thấp hơn khoảng 4% |

### Chi tiết p95/p99 theo endpoint

Mỗi ô ghi `Phase 1 → Phase 2` theo đơn vị ms. `N/A` nghĩa là endpoint không xuất hiện trong scenario đó.

| Scenario | read | list | detail | price | login | buy | commit |
|---|---|---|---|---|---|---|---|
| Read 200 | 13/21 → 9/12 | 14/23 → 10/13 | 5/7 → 5/6 | 4/5 → 4/7 | N/A | N/A | N/A |
| Read 400 | 1.918/2.762 → 4/12 | 1.973/2.574 → 4/12 | 1.817/2.898 → 4/6 | 1.841/2.530 → 3/5 | N/A | N/A | N/A |
| Read 600 | 3.059/3.097 → 5/16 | 3.063/3.109 → 4/17 | 3.038/3.074 → 5/11 | 3.039/3.076 → 4/9 | N/A | N/A | N/A |
| Read 1.000 | 3.107/3.181 → 9/33 | 3.110/3.179 → 10/34 | 3.096/3.191 → 7/34 | 3.094/3.189 → 6/21 | N/A | N/A | N/A |
| Read 300 riêng | 22/47 → 4/12 | 26/51 → 9/12 | 8/16 → 4/6 | 7/15 → 4/5 | N/A | N/A | N/A |
| Login 20 | N/A | N/A | N/A | N/A | 112/126 → 119/128 | N/A | N/A |
| Login 40 | N/A | N/A | N/A | N/A | 4.874/6.122 → 1.122/1.137 | N/A | N/A |
| Read 300 + login 40 | 3.258/3.367 → 38/101 | 3.269/3.384 → 39/112 | 3.227/3.321 → 39/90 | 3.223/3.309 → 31/76 | 3.333/3.401 → 1.180/1.236 | N/A | N/A |
| Dutch flash | 71/490 → 10/544 | 83/487 → 11/549 | 32/499 → 5/536 | 38/488 → 4/490 | N/A | 848/933 → 717/777 | N/A |
| Vickrey commit 300 | N/A | N/A | N/A | N/A | N/A | N/A | 17/26 → 16/22 |

### Nhận xét về kết quả Kaggle

- **Tải đọc cao:** Ở read 1.000, Phase 2 tăng throughput từ 553 lên 947 req/s, failed giảm từ 45,48% còn 0% theo summary; read p95/p99 từ 3.107/3.181 ms xuống 9/33 ms. Raw JSON hiện có, cùng commit, seed và toggle được ghi, làm kết quả này có cơ sở tốt hơn nhận định ban đầu.
- **Đọc đồng thời đăng nhập:** Phase 1 có read p95 3.258 ms và failed 47,48%; Phase 2 giảm còn 38 ms và 4,48%. Log Phase 1 cho thấy Hikari hết kết nối: 10 active, 0 idle, 1.044 đang chờ; timeout sau 3.017 ms.
- **Login 40 req/s:** Phase 2 hạ p95/p99 từ 4.874/6.122 ms xuống 1.122/1.137 ms nhưng failed tăng 6,56% → 27,23%. JSON không xuất status-code breakdown, nên chưa thể quy lỗi cho bulkhead hay lỗi ngoài dự kiến; cần xử lý/giải thích điểm này.
- **Dutch flash:** read p95 giảm 71 → 10 ms nhưng p99 tăng 490 → 544 ms; throughput giảm 180 → 165 req/s, dropped giảm 69 → 13. Buy p95 giảm 848 → 717 ms nhưng vẫn cao; cần tách 409 dự kiến khỏi lỗi thật.
- **Commit:** hiệu năng gần như ngang nhau; không có bằng chứng từ bảng này rằng commit path nhanh hơn ở Phase 2.
- Trong app log đầy đủ của ZIP, Phase 1 có 29 dòng `ERROR`, 100.726 dòng `WARN` và 52 lần timeout Hikari; Phase 2 có 0 `ERROR`, 4 `WARN` (3 dòng phát sinh lúc đóng Redis khi shutdown). Số mới thay thế thống kê từ log rời nhỏ hơn đã xem trước đó.

### Đọc thận trọng `pg_stat_statements`

| Quan sát | Giá trị | Vì sao chưa dùng làm so sánh trước/sau |
|---|---|---|
| Hai file Phase 1 | `phase1_pg_stat_statements.txt` và `phase1_after_benchmark_pg_stat_statements.txt` có cùng SHA-256 | Nội dung byte-for-byte giống nhau; đây không phải hai snapshot độc lập trước và sau benchmark |
| Hai file Phase 2 | `phase2_pg_stat_statements.txt` và `phase2_after_benchmark_pg_stat_statements.txt` cũng cùng SHA-256 | Cũng là hai bản sao nội dung, không thể dùng để tính mức thay đổi trước/sau |
| `SELECT COUNT(*) FROM auction`, hàng Phase 1 | 172.921 calls; total 1.347.336,28 ms; mean 7,79 ms | Đây là số tích lũy ở snapshot, không có khoảng đo đi kèm |
| Cùng query trong file Phase 2 | Có hàng 172.921 calls / 1.347.336,28 ms / 7,79 ms và thêm một hàng 8.842 calls / 93.335,97 ms / 10,56 ms | Output không gồm `dbid`/`userid`; hai hàng cùng query id không thể gán chắc chắn cho riêng Phase 1 hay Phase 2 |
| INSERT auction mỗi loại | Có các hàng 25.003 calls cho Dutch và 25.003 calls cho Vickrey | Không dùng để suy ra seed; metadata Kaggle xác nhận riêng `seed_count=50000` |

Để dùng query stats làm bằng chứng C3/C9, cần reset `pg_stat_statements` trước mỗi pha, chụp snapshot ngay sau mỗi benchmark, và lưu kèm cột database/user hoặc lọc đúng database. Hiện các file hỗ trợ quan sát query nặng, nhưng chưa đủ để kết luận Phase 2 làm query đó nhanh/chậm hơn.

### Artifact Kaggle được cung cấp

Các artifact đã được lưu tại [`bench/results/kaggle_c1_c3_20261207/`](../../bench/results/kaggle_c1_c3_20261207/): summary, metadata, 60 raw JSON và log k6; ngoài ra có app log, `lscpu` và bốn file query stats trong nhánh `notebook-output`. Thư mục này bị ignore bởi `bench/results/.gitignore`, nên hiện chỉ có trên workspace máy này, chưa được đưa vào git.

Raw JSON cho phép kiểm tra lại metric và tags. Riêng `login_40` có `http_req_failed` khoảng 25,4–28,2% theo từng lượt Phase 2 (summary ghi 27,23%); export không có breakdown HTTP status, nên chưa biết đây là 503 bulkhead hay mã lỗi khác. `http_req_failed` khác metric `checks`, không được coi hai tỷ lệ là tương đương.

## 3. Compose, monitoring và Functional Suite — C4/C7

Artifact nằm trong thư mục [`bench/results/c4_c7_20261209T092336Z/`](../../bench/results/c4_c7_20261209T092336Z/).

| Kiểm tra | Kết quả đã ghi | Có thể kết luận gì |
|---|---|---|
| Danh sách Compose | Có 14 service; snapshot cho thấy tất cả đang `Up`, các service có healthcheck được báo healthy | Đây là trạng thái tại thời điểm chụp, không đảm bảo stack hiện tại vẫn còn như vậy |
| Sức khỏe app | `app`, `app2` healthy; gateway healthy | Có bằng chứng app và gateway đã khởi động thành công trong lượt đó |
| Cổng PostgreSQL primary | `5432/tcp: null` | Không thấy host port được publish trong cấu hình Compose đã chụp |
| Extension PostgreSQL | Có `pg_stat_statements` | Extension hoạt động; nhưng file snapshot không có thống kê top query hữu ích để so sánh trước/sau |
| Prometheus targets | 4/4 `up`: app, app2, PostgreSQL exporter, Redis exporter | Thu thập metric từ bốn target đang hoạt động tại thời điểm chụp |
| Prometheus rules | `promtool` thành công; có 16 rule; tất cả rule liệt kê có `health=ok` | Cấu hình rule được nạp và không báo lỗi cú pháp/health |
| Metrics nội bộ | Hai app được Prometheus scrape thành công | Bằng chứng từ `prometheus-targets.json` |
| Metrics đi qua public gateway | HTTP 404 | Đường công khai không trả nội dung metrics trong lần kiểm tra |
| Outbox gauge | `kronyka_outbox_pending 0.0` | Metric có đăng ký, nhưng chỉ có một mẫu bằng 0; chưa chứng minh nó tăng rồi giảm khi relay xử lý outbox |
| Functional Suite gọi trực tiếp | **90/90 PASS** | Bộ suite qua app trực tiếp đạt trong lượt này |
| Functional Suite qua gateway | **89/90 PASS** | Một case mong HTTP 400 nhưng nhận 429 `Too many requests`; có thể bị rate limit của gateway tác động. Cần chạy riêng case này trước khi xem là lỗi nghiệp vụ của app |

### Diễn giải

Các bằng chứng C4/C7 khá tốt cho việc khởi động stack, kiểm tra sức khỏe và cấu hình Prometheus. Tuy nhiên, `pg_stat_statements` mới được xác nhận là có mặt; chưa có dữ liệu truy vấn đủ dùng để chứng minh cải thiện hiệu năng. Tương tự, outbox metric đã xuất hiện nhưng giá trị `0.0` đơn lẻ chưa xác nhận metric thay đổi đúng trong chu trình pending → relay.

Suite qua app trực tiếp đạt toàn bộ 90 case. Lượt qua gateway thiếu một case vì nhận 429; đây là mã giới hạn tần suất, khác với mã 400 mà case đang kiểm tra. Kết quả gateway vì vậy cần chạy lại có kiểm soát, không nên gộp lỗi 429 thành kết luận rằng app xử lý sai nghiệp vụ.

## 4. So sánh tải Dutch flash local — C5

Latency tính bằng mili giây. Các số ở cột latency và throughput là median của ba lượt theo summary hiện có. Cột trạng thái mua ghi từng lượt để không che mất run bất thường.

**Lưu ý về `http_req_failed`:** k6 tính các HTTP 409 của 499 người thua vào nhóm request thất bại theo ngưỡng mặc định. Vì vậy 3,7% ở gate/queue phần lớn phản ánh các conflict đúng theo nghiệp vụ, không có nghĩa là 3,7% request lỗi ngoài dự kiến. Hãy đọc thêm các bộ đếm `buy_200`, `buy_409`, `buy_other` trong raw JSON.

| Mode | Throughput median (req/s) | `http_req_failed` median | Đọc p95 / p99 (ms) | Mua p95 / p99 (ms) | Kết quả mua theo lượt: 200 / 409 / other | Dropped iterations được ghi | Đánh giá sơ bộ |
|---|---:|---:|---:|---:|---|---|---|
| Direct | 153 | 3,70% | 58 / 588 | 928 / 1.105 | r1: 1 / 473 / 26; r2: 1 / 499 / metric `buy_other` không xuất hiện; r3: 1 / 499 / metric không xuất hiện | r1: 724; r2/r3: metric không xuất hiện | r1 có 26 phản hồi ngoài 200/409 và lỗi đọc cao hơn; median read p95 là 58 ms, chưa đạt mục tiêu dưới 50 ms |
| Redis gate | 155 | 3,71% | 18 / 684 | 665 / 876 | Cả ba lượt: 1 / 499 / metric `buy_other` không xuất hiện | r1: 241; r2: 67; r3: metric không xuất hiện | Đạt đúng số lượng 1/499 trong cả ba lượt; read p95 đạt mục tiêu; p95 mua còn cao hơn mục tiêu 20 ms |
| Redis Streams queue | 155 | 3,71% | 7 / 192 | 432 / 518 | Cả ba lượt: 1 / 499 / metric `buy_other` không xuất hiện | r1: 76; r2: 42; r3: metric không xuất hiện | Có latency đọc và mua thấp nhất trong ba mode ở phép đo này; p95 mua vẫn cao hơn nhiều so với 20 ms |

Raw evidence:

- Direct: `bench/results/c5_direct_r1.json` đến `c5_direct_r3.json`, [`summary_c5_direct.md`](../../bench/results/summary_c5_direct.md), [`c5_direct_metadata.json`](../../bench/results/c5_direct_metadata.json).
- Gate: `bench/results/c5_gate_r1.json` đến `c5_gate_r3.json`, [`summary_c5_gate.md`](../../bench/results/summary_c5_gate.md), [`c5_gate_metadata.json`](../../bench/results/c5_gate_metadata.json).
- Queue: `bench/results/c5_queue_r1.json` đến `c5_queue_r3.json`, [`summary_c5_queue.md`](../../bench/results/summary_c5_queue.md), [`c5_queue_metadata.json`](../../bench/results/c5_queue_metadata.json).

### Phân tích C5

1. **Tính đúng đắn khi tranh mua:** gate và queue đều ghi nhận một người mua thành công và 499 người nhận 409 trong cả ba lần. Direct đạt kết quả đó ở lượt 2 và 3; lượt 1 chỉ có 473 conflict và 26 phản hồi khác. Như vậy direct có một lượt không ổn định trong bộ đo này.
2. **Ảnh hưởng lên tải đọc:** read p95 của gate là 18 ms và queue là 7 ms, thấp hơn mốc 50 ms; direct là 58 ms, cao hơn mốc. Trong các run quan sát được, queue cho khả năng giữ latency đọc tốt nhất.
3. **Độ trễ mua của queue:** queue có buy p95 432 ms. Nếu tiêu chí yêu cầu p95 của người thua dưới 20 ms, queue chưa đạt. Có thể thấy queue giảm áp lực đọc/đua cập nhật DB nhưng vẫn khiến request mua chờ hàng đợi xử lý tuần tự.
4. **Chọn mode:** nếu chỉ dựa trên read p95 và các status 1/499 thì queue đang có kết quả sơ bộ tốt nhất. Nhưng do chưa đạt mục tiêu buy p95 dưới 20 ms và chưa có số liệu cập nhật DB/counter gate, chưa đủ căn cứ để tuyên bố C5 hoàn tất hoặc chốt mode cuối cùng.
5. **Metric bị lược khỏi JSON:** `buy_other` và `dropped_iterations` không xuất hiện ở một số lượt. Không nên điền số 0 thay cho metric thiếu nếu chưa xác nhận cách k6 xuất metric. Summary hiện tại lấy median trên các giá trị có xuất hiện; vì thế summary Direct ghi `1 / 499 / 26` dù `26` chỉ có ở lượt 1, không phải giá trị median hợp lệ của ba lượt. Cần xem từng JSON hoặc sửa quy tắc tổng hợp trước khi dùng summary trong báo cáo cuối.
6. **Chưa thu được:** counter gate-rejected trong thời điểm đo và số lần cập nhật database. Hai thông số này là bằng chứng quan trọng để giải thích tại sao gate/queue giảm tải DB.

## 5. Kiểm tra fault và phục hồi local — C8

Artifact gồm `phase2_avail_*.json`, log k6, file `*_events.csv`, file `*_probe.csv` và [`availability_phase2.md`](../../bench/results/availability_phase2.md). k6 được cấu hình 200 req/s; throughput quan sát được khoảng 191–192 req/s. Cả bốn lượt đều ghi 0,00% request lỗi theo k6. Metric dropped iterations không có trong JSON nên được xem là **chưa có số đo**, không tự hiểu là bằng 0.

| Fault | Khoảng fault UTC | Thời lượng fault | Throughput thực tế (req/s) | Request lỗi | Read p95 / p99 (ms) | Probe lỗi trong fault window | Probe 200 đầu tiên sau restore |
|---|---|---:|---:|---|---|---:|---:|
| Dừng app2 | 13:18:15.812–13:18:31.791 | 15,979 giây | 191,48 | 0,00% | 10 / 33 | 0/57 | 0,10 giây |
| Dừng Redis | 13:19:04.023–13:19:20.213 | 16,190 giây | 192,05 | 0,00% | 10 / 30 | 0/55 | 0,01 giây |
| Dừng replica | 13:19:52.070–13:20:08.051 | 15,981 giây | 192,38 | 0,00% | 7 / 26 | 0/56 | 0,26 giây |
| Restart primary | 13:20:40.036–13:20:41.110 | 1,074 giây | 191,56 | 0,00% | 5 / 11 | 0/3 | 0,13 giây |

### Diễn giải C8

Ở workload đọc đã chạy, không ghi nhận request lỗi khi dừng app2, Redis, replica hoặc restart primary. Probe 4 Hz cũng không thấy lỗi trong các cửa sổ fault đã lưu. Đây là bằng chứng tích cực cho tính liên tục của **đường đọc** trong những lượt thử này.

Riêng primary chỉ có ba probe trong cửa sổ restart 1,074 giây. Mẫu nhỏ như vậy không đủ để kết luận hệ thống không gián đoạn trong mọi thời điểm, nhất là với thao tác ghi. Kết quả này cũng không chứng minh circuit breaker đã chuyển trạng thái; muốn xác nhận C6 cần lưu time series circuit state và fallback counter khi Redis tắt rồi bật lại.

## 6. Bổ sung kết quả C6, C7 và C10 — kiểm tra local WSL ngày 10/12/2026

Các kết quả dưới đây được bổ sung từ terminal người dùng gửi. Artifact local nằm trong `bench/results/`; một số kết quả C7 chỉ là kiểm tra thử trực tiếp trên bảng outbox, không phải phép thử nghiệp vụ đầu-cuối.

### C6 — Redis fallback và circuit breaker

| Bằng chứng | Kết quả | Diễn giải |
|---|---|---|
| Workload khi Redis dừng | 1 lượt, 155 req/s, failed 3,73%, dropped 112; buy: 1 thành công, 499 conflict, không có `buy_other` trong summary | Kết quả đúng số lượng mua kỳ vọng; `http_req_failed` có thể tính cả 409 nên 3,73% không tự nó chứng minh lỗi fallback. |
| Circuit state | Truy vấn Prometheus ghi nhận `redis-dutch-gate` ở state `2` trên cả `app` và `app2`; các 180 mẫu trong `c6_circuit_samples.txt` đều là `2` | File ban đầu có 180 mẫu state `2`. File recovery có 100 mẫu; `app` chuyển từ `2` sang `1` (half-open), nhưng `app2` vẫn ở `2` trong toàn bộ mẫu. |
| Fallback counter | `redis-dutch-gate`: app 171→175; app2 158→341 giữa hai truy vấn đã gửi | Counter tăng, rõ nhất trên app2; xác nhận fallback đã được gọi khi Redis không sẵn sàng. |
| Redis hồi phục | `redis-cli ping` trả `PONG` sau khi start | Redis trả `PONG`; lượt tải sau hồi phục đạt 150 req/s, buy 1/499/n/a. Truy vấn cuối cho thấy app ở `1`, app2 ở `2`; fallback counter giữ nguyên app 175/app2 341. |
| Artifact | `c6_circuit_samples.txt`, `c6_redis_down_r1.json`, `c6_redis_down_r1.log`, `c6_redis_down_metadata.json`, `summary_c6_redis_down.md`, `c6_circuit_recovery_samples.txt`, `c6_redis_recovered_r1.json`, `c6_redis_recovered_metadata.json`, `summary_c6_redis_recovered.md` | Metadata ghi commit `a0a3be5d13e6c770b0387d86e9c2b6e60a74d9af`; đây là một lượt local WSL, không phải lượt Kaggle. |

**Đánh giá C6: đã xác nhận circuit mở, fallback counter tăng, và app đã vào half-open sau khi Redis hồi phục. Chưa hoàn tất recovery: app2 vẫn open và chưa ghi nhận state `0` trên cả hai instance. Cần tạo tiếp traffic gate sau thời gian chờ để breaker thử lại và lưu mẫu đến khi cả hai về `0`. Lượt tải sau hồi phục vẫn có failed 3,84% và 507 dropped; k6 `http_req_failed` có thể tính cả 409 dự kiến.**

### C7 — Outbox, Prometheus rules và alert

- Đã chèn 5.000 hàng tổng hợp; khi bắt đầu giữ khóa còn 1.400 hàng pending (các hàng khác đã được relay xử lý).
- Gauge `kronyka_outbox_pending` giữ ở 1.400 trên cả hai app trong mẫu từ 20:50:15Z đến 20:53:12Z. Alert `KronykaOutboxBacklog` xuất hiện ở `pending`, rồi `firing` từ 20:52:10Z.
- Sau khi hết khóa, gauge trở về 0 trên cả hai app và truy vấn `ALERTS` không còn kết quả. Đã xóa 5.000 hàng theo UUID thử nghiệm.
- `promtool check rules` thành công: 16 rules found.

**Đánh giá C7: kiểm tra metric backlog và vòng đời alert pending → firing → resolved đã đạt.** Chưa có ảnh dashboard được cung cấp/lưu; nếu checklist yêu cầu ảnh, cần chụp panel Grafana làm bằng chứng bổ sung. Bài kiểm tra này dùng hàng tổng hợp trực tiếp trong DB nên xác nhận monitoring/alert, không xác nhận event được tạo bởi nghiệp vụ ứng dụng.

### C10 — Streaming replica, marker và fallback

| Kiểm tra | Kết quả | Diễn giải |
|---|---|---|
| `pg_stat_replication` | `walreceiver`, `streaming`, `async`, lag 0 bytes | Primary xác nhận replica đang stream tại thời điểm đo. |
| Marker replication | `c10-20261209T202835Z` xuất hiện trên replica | Ghi primary/đọc replica thành công; chứng minh replication truyền dữ liệu. |
| List API khi replica đang chạy | 30/30 HTTP 200 | Endpoint đọc thành công trong trạng thái bình thường. Giá trị `xact_commit` chụp sau lượt gọi là 445.118 ở primary và 142.137 ở replica; do chỉ có số sau, không dùng riêng các tổng này để khẳng định định tuyến. |
| Dừng replica | 30/30 HTTP 200; log app ghi `Read replica is now DOWN (reads go to primary)` | Bằng chứng trực tiếp cho fallback đọc sang primary trong lượt thử. |
| Metric `kronyka_replica_up` | Lượt query sớm sau 3 giây trả `1`; đợi và lấy mẫu trực tiếp/Prometheus cho thấy `0` trên cả hai app trong 6 mẫu lúc replica dừng, rồi `1` trên cả hai sau khi replica phục hồi | Query đầu xảy ra trước khi health check/scrape kịp cập nhật; chuỗi mẫu sau đó xác nhận metric 0→1. |
| Khôi phục | Replica nhận kết nối; primary lại báo `streaming`, lag 0 bytes | Replica đã hoạt động lại. |

**Đánh giá C10: đã xác nhận streaming, lag 0, marker replication, list-read fallback (30/30 HTTP 200) và metric `replica_up` 1→0→1 trên hai app.** Chưa có bằng chứng alert `ReadReplicaDown` thực sự firing; các mẫu gauge xác nhận metric, không tự chứng minh alert notification.

### Những việc chạy thêm để chốt bằng chứng

- **C6:** tiếp tục gọi Dutch gate sau khi Redis hồi phục cho tới khi circuit của cả `app` và `app2` về state `0`; state hiện tại lần cuối là app `1`, app2 `2`.
- **C7:** lưu ảnh dashboard Grafana thể hiện backlog và alert; metric/alert đã được xác nhận qua truy vấn Prometheus.
- **C10:** nếu acceptance yêu cầu alert chứ không chỉ metric, kiểm tra `ReadReplicaDown` chuyển firing/resolved; metric và routing fallback đã được xác nhận.

## 7. Kết luận cập nhật

Các phép chạy bổ sung đã hoàn thành phần lớn bằng chứng vận hành: C7 xác nhận gauge backlog tăng, alert chuyển pending→firing rồi hết active sau khi backlog được giải phóng; C10 xác nhận replica streaming, truyền marker, list-read fallback và metric `replica_up` chuyển 1→0→1. C6 đã xác nhận circuit mở và fallback tăng khi Redis dừng, nhưng sau khi khôi phục chỉ thấy app ở half-open (`1`) và app2 còn open (`2`); cần tiếp tục thử cho đến khi cả hai về closed (`0`).

Task C vì vậy vẫn còn C6 recovery; ảnh dashboard nếu hồ sơ yêu cầu; cùng các mục benchmark/report khác đã liệt kê ở phần trước. Kết quả C7 dùng hàng outbox tổng hợp để kiểm tra monitoring, không thay cho kiểm tra tạo event qua luồng nghiệp vụ.

## 8. Danh mục artifact

- Bundle C4/C7: [`bench/results/c4_c7_20261209T092336Z/`](../../bench/results/c4_c7_20261209T092336Z/).
- Summary C5: [`summary_c5_direct.md`](../../bench/results/summary_c5_direct.md), [`summary_c5_gate.md`](../../bench/results/summary_c5_gate.md), [`summary_c5_queue.md`](../../bench/results/summary_c5_queue.md).
- Summary C8: [`availability_phase2.md`](../../bench/results/availability_phase2.md).
- Bản tổng hợp tiếng Anh cùng số liệu: [`OBSERVED_RESULTS_20261209.md`](OBSERVED_RESULTS_20261209.md).
