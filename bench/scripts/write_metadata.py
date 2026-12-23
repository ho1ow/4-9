"""Write reproducibility metadata for one benchmark run without capturing secrets."""

import datetime as dt
import json
import os
import platform
import re
import shutil
import subprocess
import sys
from pathlib import Path


SCRIPT = Path(__file__).resolve()
BENCH_DIR = SCRIPT.parents[1]
REPO_DIR = BENCH_DIR.parent
RESULTS_DIR = BENCH_DIR / "results"
TAG = sys.argv[1] if len(sys.argv) > 1 else os.environ.get("TAG", "run")


def selected_k6_runtime():
    requested = os.environ.get("K6_RUNTIME", "auto")
    if requested != "auto":
        return requested
    return "native" if shutil.which("k6") else "docker"


def command_output(*command):
    try:
        result = subprocess.run(command, check=False, capture_output=True, text=True, timeout=10)
        return (result.stdout + result.stderr).strip() or None
    except (OSError, subprocess.TimeoutExpired):
        return None


def git_commit():
    value = command_output("git", "-C", str(REPO_DIR), "rev-parse", "HEAD")
    return value if value and re.fullmatch(r"[0-9a-f]{40}", value) else None


def cpu_model():
    cpuinfo = Path("/proc/cpuinfo")
    if cpuinfo.exists():
        for line in cpuinfo.read_text(errors="replace").splitlines():
            if line.lower().startswith("model name"):
                return line.split(":", 1)[-1].strip()
    return platform.processor() or None


def memory_total_bytes():
    meminfo = Path("/proc/meminfo")
    if meminfo.exists():
        match = re.search(r"^MemTotal:\s+(\d+)\s+kB", meminfo.read_text(errors="replace"), re.MULTILINE)
        if match:
            return int(match.group(1)) * 1024
    return None


def read_first_available(*paths):
    for path in paths:
        try:
            return Path(path).read_text().strip()
        except OSError:
            continue
    return None


def optional_integer(name):
    value = os.environ.get(name, "")
    return int(value) if value.isdigit() else None


toggle_names = (
    "KEYSET", "CACHE", "OUTBOX", "SETTLE_SKIP_LOCKED", "BULKHEAD",
    "DUTCH_GATE", "DUTCH_QUEUE", "CIRCUIT_BREAKER", "READ_REPLICA",
)
metadata = {
    "tag": TAG,
    "run_id": os.environ.get("BENCH_RUN_ID"),
    "dutch_mode": os.environ.get("MODE"),
    "git_commit": git_commit(),
    "run_started_at_utc": os.environ.get("RUN_STARTED_AT"),
    "run_finished_at_utc": dt.datetime.now(dt.timezone.utc).replace(microsecond=0).isoformat(),
    "repeat_count": int(os.environ.get("REPEAT", "1")),
    "seed_count": int(os.environ["SEED_COUNT"]) if os.environ.get("SEED_COUNT", "").isdigit() else None,
    "base_url": os.environ.get("BASE_URL"),
    "setup_base_url": os.environ.get("SETUP_BASE_URL"),
    "k6_runtime": selected_k6_runtime(),
    # Optional descriptors for single-scenario runs. A matrix has no single
    # executor or target, so leave these unset when they do not apply.
    "scenario": os.environ.get("BENCH_SCENARIO"),
    "executor": os.environ.get("BENCH_EXECUTOR"),
    "duration": os.environ.get("BENCH_DURATION"),
    "target_vus": optional_integer("BENCH_TARGET_VUS"),
    "target_rps": optional_integer("BENCH_TARGET_RPS"),
    "feature_toggles": {
        f"KRONYKA_FEATURE_{name}": os.environ.get(f"KRONYKA_FEATURE_{name}") for name in toggle_names
    },
    "environment": {
        "os": platform.platform(),
        "architecture": platform.machine(),
        "cpu_count": os.cpu_count(),
        "cpu_model": cpu_model(),
        "memory_total_bytes": memory_total_bytes(),
        "cgroup_cpu_max": read_first_available("/sys/fs/cgroup/cpu.max", "/sys/fs/cgroup/cpu/cpu.cfs_quota_us"),
        "cgroup_memory_max_bytes": read_first_available("/sys/fs/cgroup/memory.max", "/sys/fs/cgroup/memory/memory.limit_in_bytes"),
        "java_version": command_output("java", "-version"),
        "k6_version": command_output("k6", "version"),
        "postgres_client_version": command_output("psql", "--version"),
        "redis_server_version": command_output("redis-server", "--version"),
    },
}

RESULTS_DIR.mkdir(parents=True, exist_ok=True)
destination = RESULTS_DIR / f"{TAG}_metadata.json"
destination.write_text(json.dumps(metadata, indent=2, sort_keys=True) + "\n", encoding="utf-8")
print(destination)
