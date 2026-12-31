// One fixed closed-loop read workload; only a private loopback endpoint is accepted.
import { performance } from 'node:perf_hooks';
import { writeFile } from 'node:fs/promises';

const base = new URL(process.env.PERF_BASE_URL ?? 'http://127.0.0.1:8081');
if (!['127.0.0.1', 'localhost', '[::1]'].includes(base.hostname)) {
  throw new Error('Performance baseline requires an isolated loopback endpoint');
}
const concurrency = 4;
const warmupSeconds = 10;
const durationSeconds = 30;
const paths = ['/web/articles?currentPage=1&pageSize=10', '/web/articles?currentPage=10&pageSize=10', '/web/categories'];
let errors = 0;
const latency = [];
const failures = [];

async function workload(seconds, record) {
  const started = performance.now();
  const deadline = started + seconds * 1000;
  await Promise.all(Array.from({ length: concurrency }, async (_, worker) => {
    let iteration = worker;
    while (performance.now() < deadline) {
      const path = paths[iteration++ % paths.length];
      const before = performance.now();
      let failure;
      try {
        const response = await fetch(new URL(path, base), { signal: AbortSignal.timeout(5000) });
        const payload = await response.json();
        if (response.status !== 200 || payload.code !== 0) throw new Error(`HTTP ${response.status}, code ${payload.code}`);
        const data = payload.data;
        if (path.includes('/articles') ? data.total !== 1000 || data.list.length !== 10 : data.length !== 10) {
          throw new Error('Dataset response differs from fixed 1000 articles / 10 categories');
        }
      } catch (error) {
        failure = String(error);
      }
      if (record) {
        latency.push(performance.now() - before);
        if (failure) {
          errors++;
          if (failures.length < 10 && !failures.includes(failure)) failures.push(failure);
        }
      }
    }
  }));
  return (performance.now() - started) / 1000;
}

await workload(warmupSeconds, false);
const elapsedSeconds = await workload(durationSeconds, true);
latency.sort((left, right) => left - right);
const percentile = value => latency[Math.max(0, Math.ceil(latency.length * value) - 1)] ?? 0;
const result = {
  timestamp: new Date().toISOString(), method: 'closed-loop public CMS reads, equal path rotation',
  concurrency, warmupSeconds, durationSeconds, elapsedSeconds, requests: latency.length,
  rps: latency.length / elapsedSeconds, p50Ms: percentile(0.50), p95Ms: percentile(0.95), p99Ms: percentile(0.99),
  errors, errorRate: errors / latency.length, failures, paths,
  dataset: { articles: 1000, categories: 10, contentBytesPerArticle: 1024 },
};
await writeFile(process.env.PERF_OUTPUT ?? 'baseline.json', JSON.stringify(result, null, 2) + '\n');
process.stdout.write(JSON.stringify(result, null, 2) + '\n');
if (errors > 0) process.exitCode = 1;
