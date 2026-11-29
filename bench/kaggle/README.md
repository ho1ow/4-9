# Kaggle runner (owner: C, task C2)

Official before/after numbers are measured on Kaggle (4 vCPU, 30 GB RAM), without Docker.

1. `!bash bench/kaggle/setup_kaggle.sh` (records `lscpu`, AVX-512 flags and the Java version).
2. `./gradlew bootJar -x test`
3. Baseline: start `build/libs/*.jar` with all `KRONYKA_FEATURE_*=false` (Phase 1 behaviour),
   run `python3 -I bench/seed/seed.py 50000 http://localhost:8080` then
   `REPEAT=3 TAG=phase1 BASE_URL=http://localhost:8080/api bench/scripts/run_baseline.sh`.
4. After: restart with the toggles under test set to `true` and run with `TAG=phase2`.
5. Keep `bench/results/*.json` and `summary_*.md` as notebook output.

Status: the script is written but has not been executed on Kaggle yet.
