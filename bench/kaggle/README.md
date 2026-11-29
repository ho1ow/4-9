# Kaggle runner (owner: C, task C2)

Official before/after numbers are measured on Kaggle (4 vCPU, 30 GB RAM), without Docker.

TODO(C2): notebook `kronyka-bench.ipynb` that
1. installs PostgreSQL 18, Redis, Nginx, Temurin 25 and k6;
2. records `lscpu` and AVX-512 flags (`grep -o 'avx512[a-z_]*' /proc/cpuinfo | sort -u`) for every run;
3. builds the app (`./gradlew bootJar -x test`), starts it with the toggles under test;
4. runs `bench/seed/seed.py 50000` then `bench/scripts/run_baseline.sh`;
5. saves `bench/results/*.json` as notebook output.
