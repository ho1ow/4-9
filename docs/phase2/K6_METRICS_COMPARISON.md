# k6 Phase 1 / Phase 2 comparison

Each cell is the median of available per-run values. Latencies are in ms. N/A means the metric was not exported. Counts may include setup traffic. Checks and HTTP failures are separate metrics.

## Overall results

| Scenario | Phase | Runs | Requests | RPS | Avg | Median | P95 | P99 | Checks passed | HTTP failed |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| commit_300 | P1 | 3 | 9203 | 251.07 | 9.95 | 5.99 | 10.66 | 126.95 | 100.00% | 0.00% |
| commit_300 | P2 | 3 | 9204 | 242.27 | 11.25 | 6.74 | 14.67 | 201.44 | 100.00% | 0.00% |
| dutch_flash | P1 | 3 | 13471 | 183.63 | 83.93 | 9.89 | 594.48 | 1182.93 | 100.00% | 3.70% |
| dutch_flash | P2 | 3 | 13504 | 168.85 | 25.62 | 1.33 | 206.71 | 378.84 | 100.00% | 3.70% |
| login_20 | P1 | 3 | 803 | 21.83 | 114.20 | 99.28 | 222.78 | 244.33 | 100.00% | 0.00% |
| login_20 | P2 | 3 | 802 | 21.07 | 117.24 | 97.44 | 214.91 | 231.38 | 100.00% | 0.00% |
| login_40 | P1 | 3 | 1403 | 34.59 | 2170.86 | 2190.71 | 4355.96 | 5865.79 | 94.50% | 4.70% |
| login_40 | P2 | 3 | 1403 | 35.93 | 902.95 | 1060.53 | 1108.03 | 1118.97 | 73.69% | 22.52% |
| read300_alone | P1 | 3 | 9043 | 288.34 | 9.10 | 9.15 | 15.49 | 32.95 | 100.00% | 0.00% |
| read300_alone | P2 | 3 | 9042 | 286.08 | 2.50 | 1.26 | 3.23 | 10.43 | 100.00% | 0.00% |
| read300_login40 | P1 | 3 | 9488 | 238.44 | 2700.18 | 3077.70 | 3225.48 | 3308.81 | 56.69% | 42.39% |
| read300_login40 | P2 | 3 | 10404 | 266.33 | 128.16 | 1.72 | 1091.25 | 1128.77 | 96.07% | 3.85% |
| read_1000 | P1 | 3 | 19673 | 572.16 | 2501.10 | 3009.90 | 3075.13 | 3161.20 | 56.38% | 43.53% |
| read_1000 | P2 | 3 | 30043 | 949.22 | 2.15 | 0.92 | 4.33 | 19.71 | 100.00% | 0.00% |
| read_200 | P1 | 3 | 6043 | 192.45 | 8.27 | 7.99 | 11.59 | 21.23 | 100.00% | 0.00% |
| read_200 | P2 | 3 | 6043 | 190.87 | 3.34 | 1.56 | 7.83 | 11.55 | 100.00% | 0.00% |
| read_400 | P1 | 3 | 12043 | 381.72 | 79.15 | 33.91 | 307.61 | 564.81 | 100.00% | 0.00% |
| read_400 | P2 | 3 | 12043 | 380.61 | 2.33 | 1.25 | 3.41 | 11.53 | 100.00% | 0.00% |
| read_600 | P1 | 3 | 15069 | 437.21 | 2175.06 | 2991.28 | 3050.02 | 3082.01 | 77.89% | 22.05% |
| read_600 | P2 | 3 | 18043 | 569.32 | 2.00 | 1.05 | 3.00 | 13.41 | 100.00% | 0.00% |

## Endpoint latency

| Scenario | Endpoint | Phase | Avg | Median | P95 | P99 |
|---|---|---|---:|---:|---:|---:|
| commit_300 | Vickrey commit | P1 | 6.65 | 5.97 | 8.52 | 23.04 |
| commit_300 | Vickrey commit | P2 | 7.56 | 6.71 | 12.68 | 18.81 |
| dutch_flash | Auction list | P1 | 54.27 | 10.33 | 358.84 | 956.62 |
| dutch_flash | Auction list | P2 | 5.90 | 1.27 | 8.92 | 152.94 |
| dutch_flash | Auction detail | P1 | 49.41 | 2.14 | 418.48 | 974.12 |
| dutch_flash | Auction detail | P2 | 5.89 | 1.97 | 3.76 | 160.86 |
| dutch_flash | Dutch price | P1 | 47.48 | 1.88 | 391.84 | 1017.96 |
| dutch_flash | Dutch price | P2 | 7.70 | 1.23 | 3.88 | 261.93 |
| dutch_flash | Dutch buy | P1 | 670.67 | 633.42 | 1479.57 | 1917.71 |
| dutch_flash | Dutch buy | P2 | 205.15 | 171.24 | 441.06 | 625.37 |
| login_20 | Login | P1 | 98.75 | 97.78 | 105.96 | 115.04 |
| login_20 | Login | P2 | 97.26 | 95.71 | 109.19 | 115.64 |
| login_40 | Login | P1 | 2508.80 | 2470.25 | 4403.49 | 5869.61 |
| login_40 | Login | P2 | 1024.64 | 1070.38 | 1109.19 | 1119.98 |
| read300_alone | Auction list | P1 | 11.14 | 10.13 | 17.36 | 32.00 |
| read300_alone | Auction list | P2 | 1.70 | 1.24 | 7.56 | 10.07 |
| read300_alone | Auction detail | P1 | 2.44 | 2.17 | 3.91 | 8.18 |
| read300_alone | Auction detail | P2 | 1.89 | 1.97 | 2.95 | 3.94 |
| read300_alone | Dutch price | P1 | 2.21 | 1.93 | 3.74 | 7.38 |
| read300_alone | Dutch price | P2 | 1.51 | 1.19 | 2.55 | 3.66 |
| read300_login40 | Auction list | P1 | 2763.42 | 3085.25 | 3217.07 | 3296.09 |
| read300_login40 | Auction list | P2 | 4.88 | 1.30 | 23.89 | 58.03 |
| read300_login40 | Auction detail | P1 | 2724.64 | 3062.70 | 3181.62 | 3244.92 |
| read300_login40 | Auction detail | P2 | 4.92 | 2.01 | 16.23 | 56.29 |
| read300_login40 | Dutch price | P1 | 2719.60 | 3061.81 | 3173.67 | 3239.79 |
| read300_login40 | Dutch price | P2 | 3.76 | 1.69 | 11.99 | 37.25 |
| read300_login40 | Login | P1 | 2826.39 | 3114.18 | 3290.13 | 3363.14 |
| read300_login40 | Login | P2 | 1045.80 | 1086.69 | 1145.85 | 1187.16 |
| read_1000 | Auction list | P1 | 2524.94 | 3012.10 | 3079.01 | 3164.77 |
| read_1000 | Auction list | P2 | 1.89 | 0.91 | 4.49 | 18.32 |
| read_1000 | Auction detail | P1 | 2466.88 | 3007.05 | 3065.04 | 3154.01 |
| read_1000 | Auction detail | P2 | 2.22 | 1.54 | 4.25 | 17.37 |
| read_1000 | Dutch price | P1 | 2460.69 | 3006.29 | 3049.94 | 3145.81 |
| read_1000 | Dutch price | P2 | 1.61 | 0.85 | 2.81 | 16.19 |
| read_200 | Auction list | P1 | 9.14 | 8.63 | 11.86 | 18.06 |
| read_200 | Auction list | P2 | 2.10 | 1.50 | 8.22 | 10.28 |
| read_200 | Auction detail | P1 | 2.50 | 2.37 | 3.39 | 5.15 |
| read_200 | Auction detail | P2 | 2.36 | 2.41 | 3.73 | 4.61 |
| read_200 | Dutch price | P1 | 2.21 | 2.09 | 3.03 | 3.95 |
| read_200 | Dutch price | P2 | 1.96 | 1.71 | 3.37 | 3.85 |
| read_400 | Auction list | P1 | 86.92 | 40.20 | 313.44 | 573.69 |
| read_400 | Auction list | P2 | 1.70 | 1.23 | 3.24 | 11.33 |
| read_400 | Auction detail | P1 | 60.40 | 12.07 | 283.29 | 521.97 |
| read_400 | Auction detail | P2 | 2.01 | 2.01 | 3.43 | 5.66 |
| read_400 | Dutch price | P1 | 60.80 | 9.26 | 285.96 | 531.45 |
| read_400 | Dutch price | P2 | 1.51 | 1.18 | 2.84 | 3.88 |
| read_600 | Auction list | P1 | 2190.78 | 3002.74 | 3055.51 | 3087.93 |
| read_600 | Auction list | P2 | 1.59 | 1.04 | 2.84 | 13.51 |
| read_600 | Auction detail | P1 | 2156.54 | 2972.02 | 3026.68 | 3061.56 |
| read_600 | Auction detail | P2 | 1.76 | 1.69 | 3.10 | 7.38 |
| read_600 | Dutch price | P1 | 2159.47 | 2982.12 | 3025.77 | 3059.51 |
| read_600 | Dutch price | P2 | 1.29 | 0.96 | 2.55 | 4.85 |

## Endpoint P95 change

Positive change means lower P95. Values compare medians of run-level P95s.

| Scenario | Endpoint | P1 P95 (ms) | P2 P95 (ms) | Reduction |
|---|---|---:|---:|---:|
| commit_300 | Vickrey commit | 8.52 | 12.68 | -48.86% |
| dutch_flash | Auction list | 358.84 | 8.92 | 97.51% |
| dutch_flash | Auction detail | 418.48 | 3.76 | 99.10% |
| dutch_flash | Dutch price | 391.84 | 3.88 | 99.01% |
| dutch_flash | Dutch buy | 1479.57 | 441.06 | 70.19% |
| login_20 | Login | 105.96 | 109.19 | -3.05% |
| login_40 | Login | 4403.49 | 1109.19 | 74.81% |
| read300_alone | Auction list | 17.36 | 7.56 | 56.44% |
| read300_alone | Auction detail | 3.91 | 2.95 | 24.50% |
| read300_alone | Dutch price | 3.74 | 2.55 | 31.71% |
| read300_login40 | Auction list | 3217.07 | 23.89 | 99.26% |
| read300_login40 | Auction detail | 3181.62 | 16.23 | 99.49% |
| read300_login40 | Dutch price | 3173.67 | 11.99 | 99.62% |
| read300_login40 | Login | 3290.13 | 1145.85 | 65.17% |
| read_1000 | Auction list | 3079.01 | 4.49 | 99.85% |
| read_1000 | Auction detail | 3065.04 | 4.25 | 99.86% |
| read_1000 | Dutch price | 3049.94 | 2.81 | 99.91% |
| read_200 | Auction list | 11.86 | 8.22 | 30.69% |
| read_200 | Auction detail | 3.39 | 3.73 | -10.10% |
| read_200 | Dutch price | 3.03 | 3.37 | -11.20% |
| read_400 | Auction list | 313.44 | 3.24 | 98.96% |
| read_400 | Auction detail | 283.29 | 3.43 | 98.79% |
| read_400 | Dutch price | 285.96 | 2.84 | 99.01% |
| read_600 | Auction list | 3055.51 | 2.84 | 99.91% |
| read_600 | Auction detail | 3026.68 | 3.10 | 99.90% |
| read_600 | Dutch price | 3025.77 | 2.55 | 99.92% |
