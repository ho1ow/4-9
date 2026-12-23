| Scenario | Runs | req/s | Failed % | Dropped | Endpoint p95 / p99 (ms) | Login 200 / 429 / 503 / other | Buy 200 / 409 / other |
|---|---:|---:|---:|---:|---|---|---|
| p2_commit_1000 | 2 | 883 | 0.00 | n/a | commit 4 / 9 | n/a | n/a |
| p2_detail5000_1000 | 1 | 989 | 0.00 | 102 | detail_hot 242 / 281 | n/a | n/a |
| p2_dutch_flash | 2 | 65 | 33.20 | n/a | buy 114 / 120 | n/a | 1 / 499 / n/a |
| p2_login_20 | 2 | 23 | 0.00 | n/a | login 72 / 74 | 600 / 0 / 0 / 0 | n/a |
| p2_login_40 | 2 | 41 | 0.00 | n/a | login 73 / 80 | 1200 / 0 / 0 / 0 | n/a |
| p2_price_1000 | 1 | 993 | 0.00 | n/a | price_poll 1 / 1 | n/a | n/a |
| p2_read300_login40 | 2 | 304 | 0.00 | n/a | read 3 / 6; list 3 / 5; detail 4 / 8; price 3 / 6; login 81 / 96 | 1200 / 0 / 0 / 0 | n/a |
| p2_read_1000 | 2 | 974 | 0.00 | n/a | read 2 / 3; list 1 / 3; detail 2 / 3; price 2 / 2 | n/a | n/a |
| p2_read_200 | 2 | 196 | 0.00 | n/a | read 3 / 3; list 3 / 3; detail 3 / 3; price 2 / 2 | n/a | n/a |
| p2_read_400 | 2 | 390 | 0.00 | n/a | read 2 / 3; list 1 / 3; detail 2 / 3; price 2 / 2 | n/a | n/a |
| p2_read_600 | 2 | 584 | 0.00 | n/a | read 2 / 3; list 1 / 3; detail 2 / 2; price 2 / 2 | n/a | n/a |
| p2_reveal_burst | 2 | 48 | 0.00 | n/a | reveal 338 / 347 | n/a | reveal 499 / n/a |
Wrote /home/chau/4-9/bench/results/summary_p2_.md
| Scenario | Runs | req/s | Failed % | Dropped | Endpoint p95 / p99 (ms) | Login 200 / 429 / 503 / other | Buy 200 / 409 / other |
|---|---:|---:|---:|---:|---|---|---|
| p1_commit_1000 | 2 | 884 | 0.00 | n/a | commit 4 / 6 | n/a | n/a |
| p1_detail5000_1000 | 1 | 992 | 0.00 | n/a | detail_hot 6 / 13 | n/a | n/a |
| p1_dutch_flash | 2 | 64 | 33.20 | n/a | buy 142 / 151 | n/a | 1 / 499 / n/a |
| p1_login_20 | 2 | 23 | 0.00 | n/a | login 73 / 75 | 601 / 0 / 0 / 0 | n/a |
| p1_login_40 | 2 | 41 | 0.00 | n/a | login 74 / 81 | 1200 / 0 / 0 / 0 | n/a |
| p1_price_1000 | 1 | 992 | 0.00 | n/a | price_poll 1 / 2 | n/a | n/a |
| p1_read300_login40 | 2 | 303 | 0.00 | n/a | read 7 / 10; list 8 / 10; detail 6 / 9; price 5 / 8; login 84 / 98 | 1200 / 0 / 0 / 0 | n/a |
| p1_read_1000 | 2 | 972 | 0.00 | n/a | read 7 / 15; list 8 / 16; detail 4 / 10; price 3 / 8 | n/a | n/a |
| p1_read_200 | 2 | 196 | 0.00 | n/a | read 4 / 5; list 4 / 5; detail 3 / 3; price 2 / 2 | n/a | n/a |
| p1_read_400 | 2 | 390 | 0.00 | n/a | read 4 / 5; list 4 / 5; detail 2 / 3; price 2 / 2 | n/a | n/a |
| p1_read_600 | 2 | 584 | 0.00 | n/a | read 4 / 6; list 4 / 6; detail 2 / 3; price 2 / 3 | n/a | n/a |
| p1_reveal_burst | 2 | 48 | 0.00 | n/a | reveal 289 / 297 | n/a | reveal 499 / n/a |
Wrote /home/chau/4-9/bench/results/summary_p1_.md
| Scenario | Runs | req/s | Failed % | Dropped | Endpoint p95 / p99 (ms) | Login 200 / 429 / 503 / other | Buy 200 / 409 / other |
|---|---:|---:|---:|---:|---|---|---|
| p2gw_read_1000 | 1 | 973 | 0.00 | n/a | read 6 / 17; list 6 / 18; detail 8 / 17; price 3 / 9 | n/a | n/a |
Wrote /home/chau/4-9/bench/results/summary_p2gw_.md
| Scenario | Runs | req/s | Failed % | Dropped | Endpoint p95 / p99 (ms) | Login 200 / 429 / 503 / other | Buy 200 / 409 / other |
|---|---:|---:|---:|---:|---|---|---|
| p2waf_read_800 | 1 | 779 | 0.00 | n/a | read 42 / 94; list 41 / 92; detail 42 / 99; price 42 / 94 | n/a | n/a |
Wrote /home/chau/4-9/bench/results/summary_p2waf_.md
