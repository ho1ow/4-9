#!/usr/bin/env bash
# C2: Kaggle (Ubuntu, 4 vCPU, no Docker) environment for the official measurements.
# Run in a notebook cell: !bash bench/kaggle/setup_kaggle.sh   (needs internet enabled)
# NOT verified on Kaggle yet: run once and fix package names if the image changed.
set -euxo pipefail
lscpu | tee /kaggle/working/lscpu.txt
grep -o 'avx512[a-z_]*' /proc/cpuinfo | sort -u | tee /kaggle/working/avx512.txt || true   # V0 context
export DEBIAN_FRONTEND=noninteractive
apt-get update -qq
apt-get install -y -qq curl gnupg lsb-release ca-certificates nginx redis-server
# PostgreSQL 18 (PGDG)
install -d /usr/share/postgresql-common/pgdg
curl -fsSL https://www.postgresql.org/media/keys/ACCC4CF8.asc -o /usr/share/postgresql-common/pgdg/apt.postgresql.org.asc
echo "deb [signed-by=/usr/share/postgresql-common/pgdg/apt.postgresql.org.asc] https://apt.postgresql.org/pub/repos/apt $(lsb_release -cs)-pgdg main" > /etc/apt/sources.list.d/pgdg.list
# Temurin 25
curl -fsSL https://packages.adoptium.net/artifactory/api/gpg/key/public | gpg --dearmor -o /usr/share/keyrings/adoptium.gpg
echo "deb [signed-by=/usr/share/keyrings/adoptium.gpg] https://packages.adoptium.net/artifactory/deb $(lsb_release -cs) main" > /etc/apt/sources.list.d/adoptium.list
# k6
curl -fsSL https://dl.k6.io/key.gpg | gpg --dearmor -o /usr/share/keyrings/k6.gpg
echo "deb [signed-by=/usr/share/keyrings/k6.gpg] https://dl.k6.io/deb stable main" > /etc/apt/sources.list.d/k6.list
apt-get update -qq
apt-get install -y -qq postgresql-18 postgresql-contrib temurin-25-jdk k6
java -version 2>&1 | tee /kaggle/working/java-version.txt   # must be >= 25.0.5.1 (Java4Shell fix)

# PostgreSQL primary (+ pg_stat_statements). The read replica is optional on Kaggle (same 4 vCPU).
PGBIN=/usr/lib/postgresql/18/bin
service postgresql start
su postgres -c "psql -c \"CREATE ROLE kronyka LOGIN PASSWORD 'kronyka_secret'\"" || true
su postgres -c "createdb -O kronyka kronyka" || true
redis-server --daemonize yes --save '' --appendonly no
echo "Environment ready. Next: ./gradlew bootJar -x test; export JWT_SECRET=...; start the jar with the toggles under test; run bench/scripts/run_baseline.sh"
