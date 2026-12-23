# BÁO CÁO TỔNG KẾT TASK C
## Đo lường hiệu năng, khả năng chịu lỗi và mức độ sẵn sàng của Phase 2

**Ngày cập nhật:** 10/12/2026  
**Phạm vi:** Task C1–C10  
**Mục đích:** Trình bày mục tiêu của từng nhiệm vụ, công nghệ được sử dụng, cách dự án triển khai, kết quả đo lường và mức độ đáp ứng các tiêu chí.

---

## 1. Tổng quan

Task C tập trung kiểm chứng các cải tiến của Phase 2 thông qua đo lường hiệu năng và thử nghiệm vận hành. Phạm vi công việc gồm ba nhóm chính:

- **Đo lường và so sánh hiệu năng:** xây dựng quy trình benchmark có thể lặp lại, thiết lập môi trường đo thống nhất và so sánh Phase 1 với Phase 2.
- **Khả năng chịu lỗi và duy trì dịch vụ:** kiểm tra hành vi của hệ thống khi Redis, ứng dụng hoặc cơ sở dữ liệu gặp sự cố.
- **Giám sát và tính sẵn sàng:** thu thập metric, thiết lập cảnh báo, kiểm tra dashboard và xác nhận cơ chế PostgreSQL read replica.

Kết quả benchmark chính được lấy từ Kaggle rerun2. Hai pha sử dụng cùng commit, cùng bộ dữ liệu 50.000 auction, cùng môi trường 4 CPU và ba lượt đo cho mỗi kịch bản. Ở tải đọc 1.000 req/s, throughput tăng từ 572 lên 949 req/s, trong khi tỷ lệ failed giảm từ 43,53% xuống 0%. Ở tải đọc 600 req/s, throughput tăng từ 437 lên 569 req/s và failed giảm từ 22,05% xuống 0%.

Tuy nhiên, Phase 2 cũng thể hiện một số đánh đổi. Trong kịch bản Login 40, tỷ lệ HTTP 503 riêng tăng từ 5,50% lên 26,31%, dù độ trễ giảm đáng kể. Các kiểm thử bổ sung trên WSL xác nhận cơ chế giám sát backlog của C7 có thể phát cảnh báo và tự giải quyết sau khi backlog được xử lý. C10 cũng ghi nhận hoạt động streaming replication, định tuyến đọc dự phòng và metric replica chuyển trạng thái `1 → 0 → 1`. Đối với C6, circuit breaker đã mở và fallback được kích hoạt khi Redis dừng, nhưng chưa xác nhận được cả hai ứng dụng phục hồi hoàn toàn về trạng thái `closed`.

**Nhận định chung:** Dự án đã triển khai và thu thập được bằng chứng cho phần lớn phạm vi Task C. Tuy vậy, chưa đủ cơ sở để kết luận toàn bộ tiêu chí nghiệm thu đã đạt. Những điểm còn tồn tại gồm quá trình phục hồi C6 chưa hoàn chỉnh, một số ngưỡng hiệu năng C5 chưa đáp ứng, thiếu ảnh dashboard Grafana và thiếu kết quả Functional Suite gắn chắc chắn với commit của Kaggle rerun2.

## 2. Công cụ và phương pháp đo lường

Các công cụ trong Task C đảm nhiệm những vai trò khác nhau, từ tạo tải, triển khai môi trường đến thu thập và phân tích dữ liệu.

| Công cụ/thành phần | Vai trò trong Task C | Giá trị đối với việc đánh giá dự án |
|---|---|---|
| **Kaggle Notebook** | Dựng môi trường benchmark, chạy hai cấu hình và lưu metadata, log cùng kết quả đo. | Giúp thực hiện phép so sánh Phase 1 và Phase 2 trong cùng điều kiện tài nguyên. |
| **k6** | Tạo tải theo các kịch bản đọc, đăng nhập, tải hỗn hợp và giao dịch đấu giá; ghi nhận throughput, latency, failed và dropped. | Đánh giá khả năng xử lý tải và phản hồi của hệ thống. |
| **Docker Compose** | Khởi chạy ứng dụng và các dịch vụ phụ thuộc theo cấu hình thống nhất. Stack Phase 2 gồm hai app, PostgreSQL primary/replica, Redis, gateway/WAF và monitoring. | Kiểm tra khả năng tích hợp, khởi động và vận hành đồng bộ các thành phần. |
| **Prometheus** | Thu thập metric từ ứng dụng và exporter; đánh giá recording rules và alert rules. | Cung cấp dữ liệu định lượng để theo dõi trạng thái và phát hiện bất thường. |
| **Grafana** | Trực quan hóa metric và trạng thái vận hành trên dashboard. | Hỗ trợ người vận hành theo dõi xu hướng và phát hiện vấn đề; hiện chưa có ảnh dashboard mới trong artifact. |
| **`pg_stat_statements`** | Thống kê số lần gọi và thời gian thực thi câu lệnh SQL tại PostgreSQL. | Hỗ trợ nhận diện truy vấn có chi phí cao và so sánh mức độ sử dụng database. |
| **Functional Suite** | Chạy các trường hợp kiểm thử chức năng, bảo mật và xử lý đồng thời. | Kiểm tra tính đúng đắn của API và nghiệp vụ, bổ sung cho phép đo tải của k6. |

Trong báo cáo, `p95` và `p99` là độ trễ tính bằng mili giây, tương ứng với mức mà 95% và 99% request hoàn tất không vượt quá. `Failed` là tỷ lệ request được k6 phân loại là thất bại. Với kịch bản Dutch flash, HTTP 409 của người mua không thắng có thể được tính vào failed theo cách cấu hình mặc định, dù đây là kết quả nghiệp vụ dự kiến. Giá trị `n/a` thể hiện artifact không cung cấp metric tương ứng, không đồng nghĩa với giá trị bằng 0.

## 3. Thiết lập baseline và điều kiện so sánh

Để đánh giá tác động của các cải tiến, dự án sử dụng cấu hình Phase 1 với toàn bộ feature toggle tắt làm baseline, sau đó so sánh với cấu hình Phase 2 bật các toggle tương ứng. Cách thiết lập này giúp hạn chế sai lệch do khác biệt về mã nguồn, dữ liệu hoặc tài nguyên chạy.

| Thuộc tính | Phase 1 baseline | Phase 2 |
|---|---|---|
| Run ID | `20261209T174959Z_06cc2cc8` | Cùng run ID |
| Git commit | `a0a3be5d13e6c770b0387d86e9c2b6e60a74d9af` | Cùng commit |
| Thời gian UTC | 09/12/2026 17:55:21–18:15:34 | 09/12/2026 18:17:16–18:37:36 |
| Dữ liệu | 50.000 auction: 25.000 Dutch và 25.000 Vickrey | Cùng số lượng và cấu trúc dữ liệu |
| Số lượt đo | 3 lượt × 10 scenario = 30 raw JSON | 3 lượt × 10 scenario = 30 raw JSON |
| Môi trường | Kaggle Linux x86_64, Intel Xeon 2,20 GHz, 4 CPU logic | Cùng môi trường |
| Giới hạn container | CPU cgroup tương đương 4 CPU; memory limit 30 GiB | Cùng giới hạn |
| Runtime | Temurin 25.0.5.1, k6 2.4.0, PostgreSQL 18.7, Redis 7.0.15 | Cùng phiên bản |
| Feature toggle | Tất cả `KRONYKA_FEATURE_*` tắt | Bật KEYSET, CACHE, OUTBOX, SETTLE_SKIP_LOCKED, BULKHEAD, CIRCUIT_BREAKER, DUTCH_QUEUE; tắt DUTCH_GATE và READ_REPLICA |

Như vậy, phép đo Kaggle phản ánh sự khác biệt giữa cấu hình toggle tắt và gói cải tiến Phase 2 trên cùng một phiên bản mã nguồn và bộ dữ liệu. Do nhiều toggle được bật đồng thời, kết quả cho phép đánh giá hiệu quả tổng thể của gói cải tiến nhưng chưa thể xác định riêng mức đóng góp của từng toggle.

Read replica không được bật trong benchmark Kaggle. Vì vậy, hiệu quả C10 được đánh giá thông qua các kiểm thử Compose local riêng, không gộp vào bảng so sánh hiệu năng dưới đây.

## 4. Kết quả benchmark Phase 1 và Phase 2

Các giá trị trong bảng là median của ba lượt đo cho mỗi scenario. Throughput được tính bằng request/giây; latency là p95/p99, đơn vị mili giây.

| Kịch bản | Tải mục tiêu | Throughput P1 → P2 | Failed P1 → P2 | Dropped P1 → P2 | p95/p99 P1 → P2 | Nhận xét |
|---|---:|---:|---:|---:|---:|---|
| Read 200 | 200 req/s | 192 → 191 | 0% → 0% | n/a → n/a | 11/16 → 7/10 ms | Throughput gần như không đổi, latency giảm nhẹ. |
| Read 400 | 400 req/s | 382 → 381 | 0% → 0% | n/a → n/a | 308/565 → 3/11 ms | Throughput tương đương, latency giảm rõ rệt. |
| Read 600 | 600 req/s | 437 → 569 | 22,05% → 0% | 2.976 → n/a | 3.050/3.082 → 3/12 ms | Phase 2 xử lý được tải cao hơn, đồng thời giảm mạnh latency và failed. |
| Read 1.000 | 1.000 req/s | 572 → 949 | 43,53% → 0% | 10.370 → n/a | 3.075/3.162 → 4/17 ms | Throughput tăng mạnh; tuy nhiên vẫn thấp hơn tải mục tiêu 1.000 req/s. |
| Login 20 | 20 req/s | 22 → 21 | 0% → 0% | n/a → n/a | 106/115 → 109/116 ms | Hiệu năng gần tương đương giữa hai pha. |
| Login 40 | 40 req/s | 35 → 36 | 4,70% → 22,52%* | n/a → n/a | 4.403/5.870 → 1.109/1.120 ms | Latency giảm nhưng tỷ lệ HTTP 503 tăng; cần xem xét đánh đổi về khả năng tiếp nhận đăng nhập. |
| Read 300 + login 40 | 300 + 40 req/s | 238 → 266 | 42,39% → 3,85% | 915 → n/a | Read 3.208/3.286 → 22/57 ms | Luồng đọc được bảo vệ tốt hơn; đăng nhập vẫn còn lỗi 503. |
| Dutch flash | 500 buyer + 300 read/s | 184 → 169 | 3,70% → 3,70% | 34 → n/a | Read 371/997 → 8/166; buy 1.480/1.918 → 441/625 ms | Latency đọc và mua giảm, nhưng throughput giảm nhẹ. |
| Vickrey commit | 300 req/s | 251 → 242 | 0% → 0% | n/a → n/a | 9/23 → 13/19 ms | Hai pha có kết quả gần nhau; p99 Phase 2 tốt hơn nhẹ. |

\* Tỷ lệ `http_req_failed` trong summary Login 40 được tính trên toàn bộ request của lượt k6, bao gồm cả fixture/setup. Bộ đếm HTTP 503 riêng của scenario cho thấy Phase 1 có 66/1.201 request lỗi (5,50%), trong khi Phase 2 có 316/1.201 request lỗi (26,31%). Các lỗi đăng nhập trong scenario này đều là HTTP 503, không ghi nhận HTTP 429 hoặc status khác. Ở workload hỗn hợp, số HTTP 503 của Login giảm từ 518/1.200 (43,17%) xuống 401/1.200 (33,42%), dù tỷ lệ failed chung của toàn bộ request giảm còn 3,85%.

### 4.1. Đánh giá kết quả hiệu năng

**Luồng đọc cải thiện rõ nhất.** Ở tải 600 req/s, throughput tăng từ 437 lên 569 req/s, tương đương khoảng 30%; p95 giảm từ 3.050 ms xuống 3 ms. Ở tải 1.000 req/s, throughput tăng khoảng 66%, tỷ lệ failed chung giảm từ 43,53% xuống 0%. Dù vậy, throughput thực nhận 949 req/s vẫn chưa đạt tải mục tiêu.

**Đăng nhập có sự đánh đổi giữa độ trễ và khả năng tiếp nhận tải.** Ở Login 40, p95 giảm từ 4.403 ms xuống 1.109 ms, nhưng số HTTP 503 riêng tăng. Kết quả phù hợp với cơ chế bulkhead giới hạn số request được tiếp nhận để tránh hàng đợi kéo dài và bảo vệ tài nguyên. Tuy nhiên, 503 vẫn là request bị từ chối, không thể xem là thành công nghiệp vụ.

**Dutch flash-sale đã giảm độ trễ nhưng chưa đạt mục tiêu của luồng mua.** Trong benchmark Kaggle, buy p95 của Phase 2 là 441 ms. Các kiểm thử local của C5 cũng ghi nhận buy p95 cao hơn đáng kể so với ngưỡng dưới 20 ms. Do đó, cơ chế xử lý tranh chấp đã có cải thiện nhưng hiệu năng mua hàng vẫn cần tối ưu.

**Vickrey commit chưa cho thấy thay đổi lớn.** Throughput và latency giữa hai pha tương đối gần nhau. Trong phạm vi phép đo này, đây không phải luồng thể hiện mức cải thiện nổi bật.


### 4.2. Những thay đổi Phase 2 giúp giải thích kết quả

Các số liệu dưới đây phù hợp với tác động của những cải tiến được bật trong Phase 2. Vì nhiều toggle được bật cùng lúc, đây là lời giải thích dựa trên mã nguồn và metric quan sát được, không phải phép đo cô lập để khẳng định một thay đổi duy nhất gây ra toàn bộ mức tăng.

| Thay đổi Phase 2 | Tác động dự kiến lên hệ thống | Số đo phù hợp với tác động đó |
|---|---|---|
| **Index cho danh sách và keyset pagination** (`KEYSET`) | Index theo `created_at, id` hỗ trợ sắp xếp/truy vấn danh sách. Keyset dùng cursor để lấy trang tiếp theo mà không phải bỏ qua các dòng trước đó. | Benchmark k6 gọi `page=0..9` và không truyền cursor, nên kết quả này không đo trực tiếp lợi ích của keyset. p95 vẫn giảm từ khoảng 3 giây xuống 3–4 ms; không thể quy mức giảm này cho keyset. |
| **Cache Caffeine cho danh sách và chi tiết** (`CACHE`) | Tái sử dụng kết quả đọc nóng trong thời gian ngắn; cache list 1 giây giúp tránh lặp cả query trang và `COUNT(*)`; cache detail 5 giây giảm truy vấn lặp theo auction. | `SELECT COUNT(*) FROM auction` giảm từ 143.937 xuống 8.863 calls (giảm khoảng 94%); mean giảm 17,81 xuống 10,38 ms. Cùng thời điểm, PostgreSQL CPU peak giảm 312,3% xuống 86,9%. |
| **Bulkhead cho đăng nhập** (`BULKHEAD`) | Giới hạn số phép BCrypt chạy đồng thời và chặn hàng đợi phình dài; khi vượt sức chứa, trả HTTP 503 để giữ tài nguyên cho các request khác. | Login 40 p95 giảm 4.403 xuống 1.109 ms nhưng HTTP 503 riêng tăng 5,50% lên 26,31%. Ở workload đọc + login, read p95 giảm 3.208 xuống 22 ms và failed chung giảm 42,39% xuống 3,85%. |
| **Redis Streams queue cho Dutch** (`DUTCH_QUEUE`; gate tắt trong Kaggle) | Xếp các lệnh mua vào hàng đợi để xử lý tuần tự hơn, giảm cạnh tranh đồng thời trên database. PostgreSQL vẫn quyết định người thắng bằng cập nhật có điều kiện. | Kaggle Dutch buy p95 giảm 1.480 xuống 441 ms và read p95 giảm 371 xuống 8 ms; throughput giảm 184 xuống 169 req/s. Mục tiêu buy p95 dưới 20 ms vẫn chưa đạt. |
| **Giảm áp lực tài nguyên tổng thể** | Ít query lặp và ít request tranh chấp giúp ứng dụng/database dành ít thời gian hơn cho các đường đọc nóng. | Read 1.000: PostgreSQL CPU peak median theo lượt giảm khoảng 277% xuống 47%; cgroup memory peak khoảng 8,14 xuống 5,54 GiB. |

**Điểm cần phân biệt:** k6 gửi các trang `page=0..9` mà không truyền cursor, vì vậy toggle KEYSET không được sử dụng trực tiếp trong workload đọc này. Index có thể hỗ trợ sắp xếp/truy vấn, còn mức giảm số lần `COUNT(*)` phù hợp với tác động của cache list 1 giây. Read replica (`READ_REPLICA`) cũng bị tắt trong benchmark Kaggle nên không giải thích mức cải thiện ở bảng trên. `OUTBOX`, `SETTLE_SKIP_LOCKED` và `CIRCUIT_BREAKER` hỗ trợ đồng bộ sự kiện, settlement và phục hồi khi Redis lỗi; chúng không phải căn cứ trực tiếp để quy throughput đọc Kaggle tăng. C5 local là phép so sánh riêng: queue có buy p95 432 ms, tốt hơn gate và direct trong lượt đo đó, nhưng vẫn cao hơn nhiều so với ngưỡng 20 ms.

## 5. Mức sử dụng tài nguyên và truy vấn PostgreSQL

Bên cạnh throughput và latency, dự án thu thập CPU và bộ nhớ để quan sát mức tiêu thụ tài nguyên trong quá trình benchmark. CPU được biểu diễn theo phần trăm của một core; máy có 4 CPU logic. RSS là lượng bộ nhớ thường trú của process. Các giá trị CPU peak là mẫu cao nhất được ghi nhận, không phải mức sử dụng trung bình kéo dài.

| Chỉ số tài nguyên peak | Phase 1 | Phase 2 | Nhận xét |
|---|---:|---:|---|
| App CPU | 393,4% | 378,4% | Giảm nhẹ; cả hai pha vẫn có thời điểm sử dụng gần hết 4 core. |
| App RSS | 2,19 GB | 0,66 GB | Giảm đáng kể trong lần benchmark này. |
| PostgreSQL CPU tổng | 312,3% | 86,9% | Peak giảm rõ rệt. |
| PostgreSQL RSS tổng | 0,68 GB | 0,71 GB | Gần tương đương; chưa có bằng chứng bộ nhớ DB giảm. |
| Cgroup memory peak | 9,06 GB | 7,12 GB | Giảm khoảng 21%. |

Riêng tại scenario Read 1.000, median peak của ba lượt đo ghi nhận app CPU giảm khoảng 313% xuống 258%, app RSS giảm từ 1,85 xuống 0,61 GiB. PostgreSQL CPU giảm từ khoảng 277% xuống 47%, trong khi PostgreSQL RSS thay đổi từ 0,61 lên 0,64 GiB. Memory cgroup giảm từ khoảng 8,14 xuống 5,54 GiB. Đây là số liệu peak lấy mẫu mỗi giây trong các lượt benchmark, không đại diện cho mọi loại workload.

Dữ liệu `pg_stat_statements` sau khi reset snapshot cho truy vấn `SELECT COUNT(*) FROM auction` cho thấy:

| Chỉ số | Phase 1 | Phase 2 |
|---|---:|---:|
| Số lần gọi (calls) | 143.937 | 8.863 |
| Tổng thời gian thực thi | 2.563.783 ms | 92.004 ms |
| Thời gian trung bình mỗi lần gọi | 17,81 ms | 10,38 ms |

Số lần gọi truy vấn giảm mạnh, đồng thời thời gian thực thi trung bình cũng thấp hơn. Kết quả này phù hợp với nhận định rằng các tối ưu query path và cache trong Phase 2 đã giảm số lần truy cập database. Tuy nhiên, do nhiều toggle được bật cùng lúc, chưa thể quy toàn bộ mức cải thiện cho một thay đổi riêng lẻ.

## 6. Phân tích việc triển khai và kết quả từng nhiệm vụ C1–C10

### C1 — Xây dựng bộ công cụ benchmark có thể lặp lại

**Mục tiêu:** C1 chuẩn hóa quy trình tạo tải, chuẩn bị dữ liệu, chạy kiểm thử và tổng hợp kết quả. Yêu cầu quan trọng là mỗi số liệu phải có thể truy ngược về kịch bản, cấu hình, commit, môi trường và dữ liệu đầu vào.

**Công cụ và cách áp dụng:** Dự án sử dụng k6 để tạo tải theo các scenario đã định nghĩa trong `bench/k6/baseline.js`, bao gồm đọc dữ liệu, đăng nhập, workload hỗn hợp, Dutch flash và Vickrey commit. Các script `run_k6.sh`, `run_baseline.sh`, `summarize.py` và `write_metadata.py` đảm nhiệm việc thực thi, tổng hợp kết quả và lưu thông tin của từng lần chạy. Quy trình có warm-up riêng và ba lượt đo cho mỗi scenario nhằm hạn chế ảnh hưởng của lần chạy đầu.

**Kết quả:** Kaggle rerun2 lưu được 30 file JSON cho mỗi pha, tương ứng ba lượt đo trên mười scenario. Metadata ghi nhận run ID, commit, toggle, seed và thông tin môi trường. Dữ liệu về HTTP status, CPU và RAM cũng được thu thập. Functional Suite ở lần chạy cũ đạt 90/90 khi gọi trực tiếp và 89/90 khi đi qua gateway.

**Đánh giá:** Bộ công cụ benchmark và khả năng truy vết kết quả đã được triển khai, có artifact minh chứng. Tuy nhiên, Functional Suite chưa được gắn chắc chắn với commit Kaggle rerun2; cần lưu kết quả JSON của lần chạy cuối và phân tích thêm case gateway 429 để hoàn thiện bằng chứng C1.

### C2 — Chuẩn hóa môi trường benchmark trên Kaggle

**Mục tiêu:** C2 tạo môi trường chạy thống nhất để hạn chế sai lệch khi so sánh baseline và Phase 2. Việc ghi nhận cấu hình máy, runtime và phiên bản công cụ giúp xác định điều kiện thực hiện của từng phép đo.

**Công cụ và cách áp dụng:** Dự án sử dụng Kaggle Notebook để cài đặt và kiểm tra các thành phần cần thiết, build ứng dụng, khởi chạy lần lượt hai cấu hình, seed dữ liệu và thu thập kết quả. Notebook đồng thời lưu thông tin CPU, Java, phiên bản công cụ, raw k6 output, metadata, log, CPU/RAM và snapshot truy vấn PostgreSQL.

**Kết quả:** Lần chạy rerun2 sử dụng Kaggle Linux, Intel Xeon 2,20 GHz với 4 CPU logic, cgroup memory limit 30 GiB, Temurin 25.0.5.1, k6 2.4.0, PostgreSQL 18.7 và Redis 7.0.15. Thông tin `lscpu` không liệt kê AVX-512.

**Đánh giá:** Notebook đã thực hiện được một lượt benchmark có đầy đủ dữ liệu cho cả Phase 1 và Phase 2. Môi trường được ghi nhận rõ ràng và có thể dùng để đối chiếu kết quả. Tuy nhiên, đây là bằng chứng của session rerun2 cụ thể, không phải cam kết rằng mọi session Kaggle đều có cấu hình phần cứng giống hệt.

### C3 — Thiết lập baseline và so sánh trước/sau cải tiến

**Mục tiêu:** C3 thiết lập mốc hiệu năng của Phase 1 để xác định hệ thống trước cải tiến có thể xử lý tải đến mức nào, đồng thời làm cơ sở đánh giá tác động của Phase 2.

**Công cụ và cách áp dụng:** Dự án sử dụng cơ chế feature toggle để tạo hai cấu hình trên cùng commit. Phase 1 tắt toàn bộ toggle, còn Phase 2 bật các toggle thuộc gói cải tiến. Hai pha sử dụng cùng run ID, cùng bộ dữ liệu 50.000 auction và ba lượt đo cho mỗi scenario.

**Kết quả:** Ở tải đọc 600 req/s, Phase 1 ghi nhận 22,05% failed và p95 là 3.050 ms. Ở tải đọc 1.000 req/s, failed tăng lên 43,53% và p95 là 3.075 ms. Log ứng dụng Phase 1 ghi nhận 16 lần Hikari timeout trong rerun2. Các snapshot CPU/RAM và truy vấn được thu thập riêng sau bước seed.

**Đánh giá:** Baseline và phép so sánh before/after có nguồn gốc dữ liệu rõ ràng. Kết quả cho thấy gói cải tiến Phase 2 nâng đáng kể khả năng xử lý tải đọc. Tuy nhiên, vì nhiều toggle được bật đồng thời, phép đo chỉ chứng minh hiệu quả tổng thể của cấu hình Phase 2, chưa cô lập được tác động của từng tính năng.

### C4 — Triển khai stack Phase 2 bằng Docker Compose

**Mục tiêu:** C4 kiểm tra khả năng khởi động và kết nối của toàn bộ các dịch vụ trước khi tiến hành benchmark hoặc thử nghiệm lỗi. Đây là bước xác nhận nền tảng triển khai đã sẵn sàng cho các kiểm thử tiếp theo.

**Công cụ và cách áp dụng:** Docker Compose được dùng để tổ chức các dịch vụ trong cùng một stack, gồm hai instance ứng dụng, PostgreSQL primary, PostgreSQL replica, Redis, gateway/WAF, Prometheus, Grafana, exporter và các dịch vụ vận hành liên quan. Cấu hình Compose giúp các thành phần được khởi động theo một mô hình nhất quán.

**Kết quả:** Bundle C4/C7 ghi nhận 14 service đang hoạt động; app, app2 và gateway ở trạng thái healthy. Bốn Prometheus target ở trạng thái up và `pg_stat_statements` đã có mặt. Gateway công khai trả HTTP 404 đối với đường dẫn metrics. Trong lần kiểm tra bổ sung, `promtool` xác nhận 16 rules hợp lệ.

**Đánh giá:** Bằng chứng cho thấy stack có thể khởi động và các thành phần giám sát cơ bản hoạt động. Kết quả này xác nhận trạng thái tại thời điểm kiểm thử; cần tránh diễn giải thành bảo đảm rằng stack luôn duy trì trạng thái tương tự trong mọi thời điểm vận hành.

### C5 — Đánh giá các phương án xử lý Dutch flash-sale

**Mục tiêu:** C5 giảm tranh chấp khi nhiều người mua cùng gửi yêu cầu mua một Dutch auction. Nhiệm vụ so sánh các cách điều phối request nhưng vẫn giữ PostgreSQL là nơi quyết định kết quả giao dịch cuối cùng.

**Công nghệ và cách áp dụng:**
- **Direct:** request đi thẳng vào luồng xử lý và database. Đây là phương án đối chứng để quan sát mức độ tranh chấp khi không có lớp điều phối bổ sung.
- **Redis gate:** sử dụng lệnh Redis `SET NX` để chỉ cho một request giành được quyền đi tiếp tại một thời điểm, qua đó hạn chế nhiều request cùng xử lý một cơ hội mua.
- **Redis Streams queue:** đưa lệnh mua vào hàng đợi Redis Streams để xử lý theo thứ tự, giúp điều phối các yêu cầu cạnh tranh.

Trong cấu hình Compose hiện tại, queue được bật mặc định và gate đang tắt.

**Kết quả đo local WSL:**

| Phương án | Throughput | Failed* | Read p95/p99 | Buy p95/p99 | Kết quả mua 200/409/khác | Dropped |
|---|---:|---:|---:|---:|---|---:|
| Direct | 153 req/s | 3,70% | 58/588 ms | 928/1.105 ms | 1/499/26 trong summary; lượt đầu có dấu hiệu bất thường | 724 |
| Redis gate | 155 req/s | 3,71% | 18/684 ms | 665/876 ms | 1/499/n/a | 154 median summary |
| Redis Streams queue | 155 req/s | 3,71% | 7/192 ms | 432/518 ms | 1/499/n/a | 59 median summary |

\* Failed có thể bao gồm HTTP 409 của các request không thắng. Các phép đo được thực hiện trên WSL, sử dụng Java 25.0.1. Metadata chưa có seed count và các toggle ngoài Dutch mode; do đó không gộp trực tiếp kết quả này với benchmark Kaggle.

**Đánh giá:** Redis gate và Redis Streams queue đều ghi nhận một người thắng và 499 request conflict, phù hợp với quy tắc của Dutch auction trong các lượt đo được báo cáo. Queue có latency tốt nhất trong ba phương án, đặc biệt ở luồng đọc. Tuy nhiên, buy p95 vẫn là 432 ms, cao hơn ngưỡng mục tiêu dưới 20 ms. Ngoài ra, gate-rejected counter và số lượng cập nhật DB chưa được lưu. Vì vậy, C5 đã có kết quả so sánh thực nghiệm nhưng chưa đáp ứng đầy đủ tiêu chí latency và chẩn đoán.

### C6 — Redis fallback và circuit breaker

**Mục tiêu:** C6 hạn chế sự cố Redis lan sang toàn hệ thống. Khi Redis lỗi hoặc phản hồi chậm, circuit breaker cần ngừng gửi thêm request đến dịch vụ đang gặp sự cố và cho phép ứng dụng sử dụng cơ chế fallback phù hợp.

**Công nghệ và cách áp dụng:** Dự án sử dụng `ResilientCall` để bao quanh các lệnh Redis. Circuit breaker được cấu hình với cửa sổ 20 call, tối thiểu 5 call trước khi đánh giá, ngưỡng lỗi 50%, ngưỡng slow-call 200 ms và thời gian mở 5 giây. Hai metric chính là `kronyka_circuit_state` (0: closed, 1: half-open, 2: open) và `kronyka_redis_fallback_total`, dùng để theo dõi trạng thái breaker và số lần fallback.

**Kết quả:** Khi Redis dừng, circuit `redis-dutch-gate` chuyển sang state 2 trên cả hai ứng dụng. Fallback counter tăng từ 171 lên 175 ở app và từ 158 lên 341 ở app2 giữa hai snapshot. Workload Dutch ghi nhận 1 request HTTP 200 và 499 request HTTP 409; summary có 3,73% failed và 112 dropped. Sau khi Redis được khôi phục, workload tiếp theo ghi nhận 1 request HTTP 200, 499 request HTTP 409, 3,84% failed và 507 dropped. Trong 100 mẫu hồi phục, app chuyển từ state 2 sang state 1, nhưng app2 vẫn ở state 2; fallback counter tại snapshot cuối không tăng thêm.

**Đánh giá:** Dự án đã chứng minh được circuit breaker mở khi Redis gặp sự cố và cơ chế fallback được kích hoạt. Tuy nhiên, chưa có bằng chứng cả hai ứng dụng đều trở về state 0 sau khi Redis phục hồi. Vì vậy, C6 chưa hoàn tất tiêu chí recovery. Tỷ lệ failed của workload Dutch cũng cần được đọc cùng số lượng HTTP 409, tránh xem toàn bộ failed là lỗi ngoài dự kiến.

### C7 — Giám sát bằng Prometheus, cảnh báo và dashboard Grafana

**Mục tiêu:** C7 cung cấp khả năng quan sát hoạt động của hệ thống. Thông qua metric và cảnh báo, người vận hành có thể theo dõi tải, độ trễ, kết nối database, cache, circuit breaker, replica và các dấu hiệu bất thường.

**Công nghệ và cách áp dụng:** Micrometer được sử dụng để xuất metric từ ứng dụng. Prometheus thu thập dữ liệu từ app, PostgreSQL exporter và Redis exporter, đồng thời đánh giá recording rules và alert rules. Grafana sử dụng các metric này để hiển thị những thông tin như RPS, latency, DB pool, cache, circuit, replica, settlement và trạng thái cảnh báo.

**Kết quả:** Bundle C4/C7 ghi nhận bốn scrape target ở trạng thái up. `promtool` kiểm tra thành công 16 rules. Trong một kiểm thử bổ sung, dự án tạo 5.000 hàng outbox tổng hợp và giữ khóa 1.400 hàng ở trạng thái pending. Gauge trên cả hai ứng dụng ghi nhận 1.400; alert `KronykaOutboxBacklog` chuyển từ pending sang firing. Sau khi mở khóa, gauge giảm về 0 và truy vấn `ALERTS` không còn bản ghi cảnh báo. Toàn bộ 5.000 hàng thử nghiệm đã được xóa.

**Đánh giá:** C7 đã xác nhận được chu trình thu thập metric và chuyển trạng thái cảnh báo `pending → firing → resolved` thông qua Prometheus API. Tuy nhiên, đây là kiểm thử monitoring bằng dữ liệu tổng hợp, chưa chứng minh sự kiện backlog được tạo từ endpoint nghiệp vụ thực tế. Ngoài ra, artifact hiện chưa có ảnh dashboard Grafana mới để làm bằng chứng trực quan.

### C8 — Kiểm thử fault injection và khả năng duy trì dịch vụ

**Mục tiêu:** C8 đánh giá phản ứng của hệ thống khi một thành phần gặp sự cố trong lúc vẫn có tải truy cập. Qua đó, dự án kiểm tra khả năng tiếp tục phục vụ và thời gian cần thiết để probe thành công trở lại sau khi khôi phục thành phần.

**Công cụ và cách áp dụng:** Script kiểm thử gửi tải đọc 200 req/s qua gateway, sau đó lần lượt dừng app2, Redis, replica hoặc restart PostgreSQL primary. Probe được thực hiện liên tục để ghi nhận lỗi trong thời gian fault và thời điểm request đầu tiên thành công sau khi khôi phục.

**Kết quả:**

| Tình huống lỗi | Throughput quan sát | Failed k6 | Read p95/p99 | Probe lỗi trong fault | Probe đầu tiên thành công sau restore |
|---|---:|---:|---:|---:|---:|
| Dừng app2 | 191,48 req/s | 0,00% | 10/33 ms | 0/57 | 0,10 s |
| Dừng Redis | 192,05 req/s | 0,00% | 10/30 ms | 0/55 | 0,01 s |
| Dừng replica | 192,38 req/s | 0,00% | 7/26 ms | 0/56 | 0,26 s |
| Restart primary | 191,56 req/s | 0,00% | 5/11 ms | 0/3 | 0,13 s |

**Đánh giá:** Trong các lượt kiểm thử được ghi nhận, tải đọc không có request failed trong fault window. Kết quả cho thấy hệ thống duy trì được luồng đọc trong những tình huống dừng app2, Redis và replica. Tuy nhiên, trường hợp restart primary chỉ có ba probe trong cửa sổ ngắn 1,074 giây. Vì vậy, chưa thể dùng kết quả này để khẳng định khả năng sẵn sàng của thao tác ghi hoặc khả năng phục hồi trong mọi thời điểm. Các chuyển trạng thái alert tương ứng với từng fault cũng chưa được lưu đầy đủ.

### C9 — Tổng hợp kết quả before/after và đánh giá trade-off

**Mục tiêu:** C9 chuyển dữ liệu kỹ thuật thành kết luận có thể kiểm chứng. Báo cáo cần chỉ ra mức thay đổi trước và sau cải tiến, giải thích những đánh đổi, đồng thời dẫn chiếu được tới dữ liệu gốc và các phần chưa đạt.

**Công cụ và cách áp dụng:** Dự án tổng hợp kết quả từ Kaggle benchmark, CPU/RAM, `pg_stat_statements`, các phép đo Dutch, fault injection, Redis circuit breaker và PostgreSQL replica. Các số liệu được trình bày theo từng nhóm để phân biệt hiệu năng, tài nguyên, khả năng chịu lỗi và trạng thái giám sát.

**Kết quả:** Báo cáo đã có bảng so sánh Phase 1 và Phase 2, số liệu tài nguyên, truy vấn database, kết quả kiểm thử C5, C6, C8 và C10. Những đánh đổi chính gồm HTTP 503 tăng ở Login 40, latency mua Dutch chưa đạt mục tiêu và recovery của C6 chưa hoàn tất.

**Đánh giá:** Phần tổng hợp đã phản ánh được kết quả và giới hạn của Phase 2, không chỉ tập trung vào các chỉ số cải thiện. Tuy nhiên, để hoàn thiện hồ sơ C9, cần bổ sung provenance của Functional Suite theo đúng commit rerun2, ảnh Grafana, kết quả recovery C6 và liên kết đầy đủ tới artifact. Các artifact trong `bench/results/` hiện bị Git ignore theo cấu hình repository nên cần được đưa vào gói bằng chứng khi bàn giao.

### C10 — PostgreSQL streaming read replica

**Mục tiêu:** C10 chuyển một số giao dịch chỉ đọc sang read replica nhằm giảm tải cho PostgreSQL primary. Khi replica không khả dụng, ứng dụng cần chuyển hướng truy vấn đọc về primary để duy trì khả năng phục vụ.

**Công nghệ và cách áp dụng:** Docker Compose khởi chạy PostgreSQL hot standby và thiết lập streaming replication bằng `pg_basebackup`. Ở tầng ứng dụng, datasource routing chuyển các transaction chỉ đọc sang replica. Health check theo dõi trạng thái replica và kích hoạt fallback về primary khi replica ngừng hoạt động. Các luồng mua, ghi, xác thực và đọc giá Dutch vẫn được quy định sử dụng primary.

**Kết quả:** Primary ghi nhận replica ở trạng thái `streaming`, chế độ `async`, replication lag bằng 0 byte. Marker `c10-20261209T202835Z` được ghi trên primary và đọc thành công từ replica. List API trả về 30/30 HTTP 200 khi replica hoạt động và tiếp tục trả 30/30 HTTP 200 khi replica dừng. Log ghi nhận thông báo `Read replica is now DOWN (reads go to primary)`. Metric `kronyka_replica_up` được lấy trực tiếp và qua Prometheus chuyển từ 1 xuống 0 trên cả hai ứng dụng khi replica dừng, sau đó trở lại 1 khi replica phục hồi. Primary đồng thời xác nhận trạng thái streaming và lag 0.

**Đánh giá:** C10 có bằng chứng runtime cho hoạt động streaming replication, truyền dữ liệu, định tuyến đọc dự phòng và cập nhật metric khi replica phục hồi. Tuy nhiên, alert `ReadReplicaDown` ở cả hai trạng thái firing/resolved và kết quả routing riêng cho từng nhóm endpoint nhạy cảm chưa được lưu thành bằng chứng độc lập.

## 7. Tổng hợp mức độ hoàn thành Task C

Bảng dưới đây tóm tắt kết quả chính của từng nhiệm vụ. Phần mô tả chi tiết và số liệu tương ứng được trình bày tại Mục 6.

| Task | Kết quả triển khai và kiểm chứng | Hiệu quả ghi nhận | Trạng thái |
|---|---|---|---|
| **C1** | Có runner, scenario, warm-up, metadata, raw JSON và summary. | Truy vết được 30 lượt đo mỗi pha. | Có bằng chứng chính; Functional Suite gắn với commit cuối còn thiếu. |
| **C2** | Notebook Kaggle dựng môi trường và thu thập artifact. | Hai pha được đo trong môi trường thống nhất ở rerun2. | Đã chạy trong rerun2. |
| **C3** | Baseline toggle-off và Phase 2 toggle-on, cùng commit và 50.000 auction. | Có cơ sở so sánh before/after; tải đọc cải thiện rõ. | Đã có cặp đo; chưa cô lập tác động từng toggle. |
| **C4** | Compose khởi chạy stack; kiểm tra health, Prometheus target và rules. | 14 service hoạt động, bốn target up, 16 rules hợp lệ. | Có bằng chứng đạt tại lần kiểm tra. |
| **C5** | Đã đo Direct, Redis gate và Redis Streams queue. | Queue có latency tốt nhất; gate/queue ghi nhận 1 winner và 499 conflict. | Chưa đạt buy p95 dưới 20 ms; còn thiếu một số counter và DB volume. |
| **C6** | Đã thử Redis outage, circuit state và fallback counter. | Circuit mở và fallback được kích hoạt. | Chưa hoàn tất recovery; app2 vẫn ở state open trong mẫu cuối. |
| **C7** | Đã kiểm tra metric backlog và alert với 5.000 hàng tổng hợp. | Alert chuyển `pending → firing → resolved`. | Metric/alert đã kiểm tra; thiếu ảnh dashboard và kiểm thử bằng event nghiệp vụ thật. |
| **C8** | Đã thử bốn tình huống fault dưới tải đọc. | Các lượt được ghi nhận có 0% k6 failed. | Có kết quả; restart primary có ít probe, alert transition chưa đầy đủ. |
| **C9** | Đã tổng hợp benchmark, tài nguyên, query, fault và trade-off. | Có đánh giá before/after và các giới hạn chính. | Còn thiếu provenance Functional Suite, ảnh dashboard và gói artifact hoàn chỉnh. |
| **C10** | Đã kiểm tra streaming, marker, routing fallback và metric. | List API đạt 30/30 HTTP 200 khi replica up/down; metric chuyển `1 → 0 → 1`. | Đã xác nhận hành vi chính; thiếu bằng chứng alert và routing chi tiết theo endpoint. |

## 8. Kết luận và công việc cần hoàn thiện

Kết quả benchmark cho thấy Phase 2 cải thiện đáng kể khả năng xử lý các luồng đọc trong môi trường Kaggle đã kiểm thử. Ở mức tải 600–1.000 req/s, throughput tăng, latency giảm mạnh và tỷ lệ failed được ghi nhận giảm về 0%. Các mẫu CPU và memory cgroup peak cũng thấp hơn. Dữ liệu `pg_stat_statements` cho thấy số lần gọi `SELECT COUNT(*) FROM auction` giảm từ 143.937 xuống 8.863, đồng thời thời gian thực thi trung bình giảm từ 17,81 ms xuống 10,38 ms. Những kết quả này cho thấy gói cải tiến đã giảm đáng kể áp lực lên database trong workload được đo.

Bên cạnh cải thiện hiệu năng, các kiểm thử vận hành đã xác nhận một số cơ chế quan trọng. C7 thu thập được metric backlog và kích hoạt cảnh báo theo đúng chu trình. C8 ghi nhận các luồng đọc tiếp tục hoạt động trong những fault scenario đã thử. C10 xác nhận streaming replication và khả năng chuyển hướng truy vấn đọc về primary khi replica dừng.

Tuy nhiên, kết quả cũng cho thấy những giới hạn cần được nhìn nhận rõ. Bulkhead làm giảm độ trễ đăng nhập nhưng tăng tỷ lệ HTTP 503 ở tải Login 40. Dutch gate và queue duy trì kết quả một người thắng trong các lượt đo, nhưng latency mua vẫn cao hơn mục tiêu dưới 20 ms. Circuit breaker C6 đã mở và kích hoạt fallback, song chưa có bằng chứng cả hai ứng dụng trở về trạng thái closed sau khi Redis phục hồi. Một số bằng chứng giám sát và kiểm thử vẫn chưa được lưu đầy đủ.

**Kết luận tổng thể:** Dự án đã triển khai và kiểm chứng được phần lớn phạm vi Task C, đồng thời ghi nhận những cải thiện rõ rệt về hiệu năng đọc và khả năng quan sát vận hành. Tuy nhiên, chưa nên kết luận toàn bộ tiêu chí acceptance đã hoàn thành. Trước khi chốt hồ sơ, cần ưu tiên các công việc sau:

1. **Hoàn tất C6:** chạy lại kịch bản Redis recovery và xác nhận cả app, app2 đều chuyển về state `0` sau khi dịch vụ phục hồi.
2. **Làm rõ C5:** tiếp tục tối ưu latency của luồng mua Dutch; bổ sung gate-rejected counter và số lượng cập nhật DB để giải thích đầy đủ kết quả.
3. **Hoàn thiện bằng chứng C7:** lưu ảnh dashboard Grafana và bổ sung kiểm thử backlog phát sinh từ luồng nghiệp vụ nếu acceptance yêu cầu.
4. **Bổ sung bằng chứng C8/C10:** lưu đầy đủ alert transition cho các fault và trạng thái replica; kiểm tra routing theo từng nhóm endpoint.
5. **Chốt hồ sơ C1/C9:** chạy hoặc xác nhận Functional Suite trên đúng commit/cấu hình cuối, lưu kết quả và đưa các artifact trong `bench/results/` vào gói bàn giao.

## 9. Danh mục bằng chứng

- **Kaggle rerun2:** metadata và summary của [Phase 1](../../bench/results/kaggle_c1_c3_rerun2/phase1/phase1_metadata.json), [Phase 1 summary](../../bench/results/kaggle_c1_c3_rerun2/phase1/summary_phase1.md), [Phase 2 metadata](../../bench/results/kaggle_c1_c3_rerun2/phase2/phase2_metadata.json) và [Phase 2 summary](../../bench/results/kaggle_c1_c3_rerun2/phase2/summary_phase2.md).
- **Tài nguyên:** [CPU/RAM summary Phase 1](../../bench/results/kaggle_c1_c3_rerun2/phase1/phase1_resource_summary.json) và [CPU/RAM summary Phase 2](../../bench/results/kaggle_c1_c3_rerun2/phase2/phase2_resource_summary.json).
- **C5:** [Direct](../../bench/results/summary_c5_direct.md), [Redis gate](../../bench/results/summary_c5_gate.md) và [Redis Streams queue](../../bench/results/summary_c5_queue.md).
- **C6:** `bench/results/c6_circuit_samples.txt`, `c6_circuit_recovery_samples.txt`, `c6_redis_down_r1.json`, `c6_redis_recovered_r1.json`, `summary_c6_redis_down.md` và `summary_c6_redis_recovered.md`.
- **C7:** `bench/results/c7_outbox_lock.txt`, `c7_outbox_alert_samples.txt`; kết quả `promtool check rules` xác nhận 16 rules hợp lệ.
- **C8:** [Availability summary](../../bench/results/availability_phase2.md) cùng các file JSON, log, event và probe tương ứng trong `bench/results/`.
- **C10:** `bench/results/c10_pg_stat_replication.txt`, `c10_list_status_replica_up.txt`, `c10_list_status_replica_down_rerun.txt`, `c10_fallback_app_rerun.log`, `c10_replica_metric_down_samples.txt` và `c10_replica_metric_recovery_samples.txt`.

**Lưu ý bàn giao:** Các artifact trong `bench/results/` hiện là dữ liệu local và bị Git ignore theo cấu hình repository. Cần đưa các file bằng chứng cần thiết vào gói bàn giao nếu báo cáo được thẩm định trên máy khác.
