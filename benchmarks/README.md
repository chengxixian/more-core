# DSL Load Test Benchmark

Reproduces the Chapter 5 experimental workload from *Barrachina Dasi* using staggered offline bots performing random walks across concentric Worker boundaries while Workers record tick latency (`dsl-metrics-worker-<id>.csv`).

## Quick Start

```bash
cd benchmarks
npm install
DSL_HOST=127.0.0.1 DSL_PORT=25565 DSL_BOTS=20 DSL_DURATION_SEC=180 DSL_MC_VERSION=1.21.1 npm run bench
```

Configure `auto_tp = true` and `tp_range = 1920` in `config/dsl-server.toml` on all nodes to benchmark truncated-normal spatial dispersion across all concentric rings.
