# Performance baseline

Run `scripts/release/build-images.sh <native-arch>`, then `scripts/perf/run.sh`
on an otherwise idle development host. The script creates and removes its own
Docker network, database, Redis and server-web container. It accepts no remote
target and does not load the public Demo.

The fixed dataset has 1000 published 1KiB articles and 10 categories. Four
closed-loop workers rotate equally through page 1, page 10 (10 items each),
and categories. Warmup lasts 10 seconds; measurement lasts 30 seconds. Every
response must be HTTP 200 with code 0 and the expected dataset size. Latency
includes HTTP and full JSON consumption; failed requests remain in the latency
sample and error rate. This measures the public read path, not write capacity,
authentication, a distributed deployment or sustainable peak throughput.

Resource limits: server-web 2 CPUs / 768MiB with a 384MiB Java heap, PostgreSQL
1 CPU / 256MiB, Redis 0.5 CPU / 128MiB. The load generator runs on the host.
`build/reports/performance/` records RPS, p50/p95/p99, errors, dataset/method,
host CPU/memory, image identity, container limits and server startup logs.

Measured once on 2026-12-31 at 08:11 UTC in a coordinated quiet window on a
shared Debian VM: 8 virtual CPUs (Intel Xeon Skylake), 15.6GiB RAM, Docker 26.1.5,
Node 22.24.0 and Java 25 in the server image. Resident host services remained
running. The source was the release candidate based on `6858e7a0` with the
uncommitted B01-B08 release changes; this was not a published release or tag.
The tested `archforge-server-web:0.1.0-amd64` image was
`sha256:08892704c7b2d074a382dd9588460112dbc7496f0ae996e3e8a94a92a2ff4657`.

| Requests | Measured seconds | RPS | p50 | p95 | p99 | Errors |
|---|---|---|---|---|---|---|
| 11,491 | 30.0063 | 382.95 | 7.65ms | 33.53ms | 43.77ms | 0 (0%) |

The run used exactly the dataset, path rotation and limits above. Raw JSON,
host/container metadata and startup logs are retained in the approved change
archive's verification directory. This is one development baseline; it does not
establish sustainable peak capacity or performance on another host.
