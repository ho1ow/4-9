# Phần C: Đo lường, Redis & sẵn sàng

Chủ: **C**. Nhánh làm việc: `ops/<mã việc>`. Bản tham chiếu: nhánh `phase2/demo` (commit `efccd81`, `19dac3f`).

Viết tắt đường dẫn: `K/` = `src/main/kotlin/example/kronyka/`.

C sở hữu:
- `compose*.yaml`, `bench/`, `monitoring/`;
- `K/infrastructure/redis/`, `K/infrastructure/resilience/`, `K/infrastructure/observability/`, `K/infrastructure/config/FeatureFlags.kt`;
- các file dùng chung `application.yaml` và `build.gradle.kts`: C review mọi PR đụng vào hai file này.

---

## C1. Bộ đo (chặn mọi phép đo "sau")

**File:**

| File | Thao tác |
|---|---|
| `bench/k6/baseline.js` | Open model (`constant-arrival-rate`). Các kịch bản: `read` (70% list / 20% chi tiết / 10% giá), `login`, `mixed_auth`, `dutch_flash` (500 người mua cùng 1 phiên + đọc 300 req/s), `commit`. Phần setup đi thẳng vào app (`SETUP_BASE_URL`), đăng ký theo lô 10 và tự retry khi gặp 429/503 |
| `bench/seed/seed.py` | Seed N phiên qua API (nửa Vickrey, nửa Dutch) |
| `bench/scripts/run_k6.sh` | Runs native k6 when installed, otherwise uses Docker; writes JSON and logs under `results/` |
| `bench/scripts/run_baseline.sh` | Defaults to `REPEAT=3`; discards a 30-second warm-up, runs the matrix, summarizes results, and writes metadata |
| `bench/scripts/summarize.py`, `write_metadata.py` | Computes medians by `<label>_rN`; writes a summary and secret-free run metadata |
| `bench/functional/suite.py` | 90 case chức năng/bảo mật/race; biến `SETUP_URL` để tạo user không qua gateway |

**Output cần đạt:**
- Cả bộ chạy bằng 1 lệnh: `REPEAT=3 TAG=<tag> BASE_URL=… bench/scripts/run_baseline.sh`.
- Ra file `bench/results/summary_<tag>.md` gồm req/s, % lỗi, số request bị bỏ, p95/p99 theo từng endpoint, kết quả mua 200/409.

## C2. Notebook Kaggle (chưa chạy thử trên Kaggle)

**File:** `bench/kaggle/setup_kaggle.sh`, `bench/kaggle/README.md`. Script cài PostgreSQL 18 (PGDG), Redis, Nginx, Temurin 25, k6; ghi `lscpu.txt`, `avx512.txt`, `java-version.txt`.

**Output cần đạt:**
- Notebook `bench/kaggle/phase2_benchmark.ipynb` runs the workflow end to end. The notebook exists but has not been run on Kaggle.
- `java -version` từ 25.0.5.1 trở lên.
- Lưu `results/*.json` và `summary_phase1.md` / `summary_phase2.md` làm output của notebook.

## C3. Baseline chính thức

**Thao tác:** trên Kaggle, chạy code gốc (`main@12b4314`) hoặc code mới với mọi `KRONYKA_FEATURE_*=false`, `REPEAT=3 TAG=phase1`.

**Output cần đạt:** `summary_phase1.md`. Mốc tham khảo khi đo ở máy local:

| Kịch bản | Kết quả local |
|---|---|
| Đọc 400 req/s | p95 10 ms |
| Đọc 600 req/s | p95 3,6 s |
| Đăng nhập | trần khoảng 20 req/s |
| Đọc 300 + đăng nhập 40 req/s | đọc p95 31,5 s |
| Flash Dutch | đọc p95 4,7 s |

## C4. Compose Pha 2

**File:**

| File | Thao tác |
|---|---|
| `compose.phase2.yaml` | Shared app environment for `app` and `app2`; private primary PostgreSQL with `pg_stat_statements`; replica, Redis, gateway, WAF, exporters, Prometheus, Grafana, backup, and centralized logs |
| `compose.yaml` | Bắt buộc `JWT_SECRET` (B2); giữ hành vi Pha 1 để làm baseline |
| `monitoring/postgres/init/01-pg-stat-statements.sql`, `02-replication.sh` | Tạo extension; tạo user `replicator` và dòng `pg_hba` |

**Output cần đạt:**
- The merged Compose configuration starts successfully; every configured service is healthy or running according to its healthcheck. Do not rely on the old 11-container count.
- Log của `app` và `app2` không có `ERROR`.

## C5. Cổng Redis cho Dutch (toggle `dutch-gate`)

**File:**

| File | Thao tác |
|---|---|
| `K/domain/port/DutchPurchaseGate.kt` | Port gồm `active`, `tryAcquire`, `release`, `markSold`; `OpenDutchPurchaseGate` (luôn cho qua = Pha 1) |
| `K/infrastructure/redis/RedisDutchPurchaseGate.kt` | `SET kronyka:dutch:{id}:sold <buyer> NX EX 3600`; tập "đã bán" bằng Caffeine trong từng instance; Redis lỗi → cho qua (DB quyết định); bean `DutchGateConfig` |
| `K/infrastructure/redis/RedisKeys.kt` | Một chỗ duy nhất định nghĩa tên key |
| (A9 gọi cổng trong `AuctionCommandService.buyDutch`) | |

**Output cần đạt:**
- k6 `dutch_flash`: đúng `buy_200 = 1`, `buy_409 = 499`.
- Đọc p95 trong lúc flash sale: từ 4,7 s xuống **dưới 50 ms**.
- `kronyka_dutch_gate_rejected_total` khoảng 499.
- `AuctionCommandServiceTest` xanh.
- Redis Streams queue is implemented and is the current Compose default (queue on, gate off). Compare `direct`, `gate`, and `queue` with `bench/scripts/run_dutch_comparison.sh`; record results before choosing the accepted default.

## C6. Circuit breaker (toggle `circuit-breaker`)

**File:** `K/infrastructure/resilience/ResilientCall.kt`.
- `FallbackOnErrorCall` (khi toggle tắt).
- `CircuitBreakerCall` dùng Resilience4j: cửa sổ 20 lần gọi, tối thiểu 5 lần trước khi đánh giá, ngưỡng lỗi 50%, mở trong 5 s, gọi chậm trên 200 ms tính là lỗi.
- Gauge `kronyka_circuit_state`, counter `kronyka_redis_fallback_total`.
- Mọi lời gọi Redis (cổng, publish, cache) **bắt buộc** đi qua `ResilientCall`.
- Redis Streams initialization tolerates an existing consumer group; other initialization/consumer errors are reported through `ResilientCall`. Listener containers rely on Spring Data Redis reconnection and still require runtime outage verification.

**Output cần đạt:**
- Case `kill_redis` của `availability.sh`: tỉ lệ lỗi ≈ 0.
- Panel trạng thái circuit chuyển 0 → 2 (mở) → 0 (đóng) khi Redis chết rồi sống lại.

## C7. Observability

**File:**

| File | Thao tác |
|---|---|
| `build.gradle.kts`, `gradle/libs.versions.toml` | `micrometer-registry-prometheus`, Redis starter, Caffeine, Resilience4j |
| `application.yaml` | Mở `health,info,prometheus`; bật histogram cho `http.server.requests`; `management.health.redis.enabled=false` (Redis là tuỳ chọn) |
| `K/infrastructure/security/SecurityConfig.kt` | `permitAll` cho `/actuator/prometheus` (B review; gateway đã chặn đường này từ bên ngoài) |
| `K/infrastructure/observability/MetricNames.kt` | Tên metric dùng chung |
| `monitoring/prometheus/prometheus.yml` | Thu metric từ `app`, `app2`, `postgres-exporter`, `redis-exporter` |
| `monitoring/prometheus/rules/kronyka.rules.yml` | **Recording rules** (`kronyka:http_requests:rate1m`, `kronyka:http_latency_p95_seconds:1m`, `kronyka:http_5xx_ratio:1m`, `kronyka:cache_hit_ratio:1m`, `kronyka:hikari_pending:max`) và **alert** (InstanceDown, PostgresDown, RedisDown, ReadReplicaDown, RedisCircuitOpen, High5xxRate > 1%, ReadLatencyHigh p95 > 200 ms, DbPoolSaturated, LoginShedding, ReplicationLagHigh > 16 MB). Kiểm tra bằng `promtool check rules` |
| `monitoring/grafana/dashboards/kronyka.json` | Dashboard panels for RPS, latency, Hikari, CPU, PostgreSQL, Redis, cache hit, load shedding, circuit, replica/lag, and settlements |

**Output cần đạt:**
- Prometheus `/api/v1/targets`: cả 4 job đều `up`; `/api/v1/rules`: 15 rule, không rule nào `health=err`.
- Trong bài C8, các alert tương ứng chuyển `pending → firing → resolved` (ảnh chụp cho báo cáo).
- `kronyka_outbox_pending` is registered by `OutboxRelay` when the outbox feature is enabled; verify it at runtime and keep this specification aligned.
- Ảnh chụp dashboard trước/sau cho báo cáo.

## C8. Bài test sẵn sàng

**File:** `bench/scripts/availability.sh`. Đọc 200 req/s qua gateway trong 40 s; ở giây thứ 10 lần lượt `docker kill` `app2`, `redis`, `postgres-replica`, rồi `docker restart` primary; giây thứ 25 bật lại.

**Output cần đạt:** bảng theo từng lỗi giả lập, gồm tỉ lệ lỗi, p95 và thời gian phục hồi. Mục tiêu:
- tắt `app2`, Redis hoặc replica: lỗi gần 0%;
- restart primary: có lỗi trong vài giây, sau đó tự phục hồi (Hikari tự kết nối lại).

## C9. Báo cáo trước/sau

**Thao tác:** chạy `suite.py` và k6 sau mỗi lần merge; tổng hợp các `summary_*.md` thành bảng trước/sau; ghi đánh đổi của từng cải tiến và các pattern đã cân nhắc nhưng không chọn.

**Output cần đạt:** README/báo cáo Pha 2, gồm:
- bảng số đo;
- CPU app và DB lúc bão hoà;
- giải thích vì sao từng cải tiến có tác dụng (kèm bằng chứng từ `pg_stat_statements` và Grafana).

## C10. Read replica

**File:**

| File | Thao tác |
|---|---|
| `compose.phase2.yaml` | Service `postgres-replica` (entrypoint riêng, volume `pgdata-replica`) |
| `monitoring/postgres/replica/entrypoint.sh` | Lần đầu chạy `pg_basebackup -R -C -S replica1` rồi chạy hot standby (`gosu postgres`) |

**Output cần đạt:**
- Trên primary, `select application_name, state from pg_stat_replication` trả `walreceiver | streaming`.
- Case `kill_replica` của `availability.sh` không làm tăng tỉ lệ lỗi (A10 tự về primary).
