# M2 阶段 6 性能与一致性验证

2026-12-17 在 Windows、JDK 21、PostgreSQL 16.16 上测量。使用 DataTrust 默认抽样库 `movie_dw_sample.public`。本机 SQLite 来源文件的 SHA-256 与 runbook 不同，已核对 10 张表的行数及查询结果。结论只覆盖本机样本。

## 比较引擎

每组预热 2 次，记录 7 次。只计时 `engine.compare`，每轮都核对比较结论和差异数量。[原始数据](comparison.csv)包含 100、1,000、10,000 行共 18 组。下表为 10,000 行的毫秒数，验收标准为各组中位数低于 1,000 ms。

| 场景 | 中位数 | 最大值 |
|---|---:|---:|
| 乱序 | 34.121 | 38.286 |
| 重复行 | 21.421 | 26.780 |
| 全部值变化 | 36.247 | 37.946 |
| 容差内变化 | 31.243 | 39.715 |
| 无指定键，全部值变化 | 93.682 | 110.675 |
| 无指定键，容差内变化 | 88.674 | 103.507 |

两列输入为 id 和 value，右侧按固定种子 42 打乱。无指定键时仍保留 id 列。全部值变化时每行增加 0.5，CSV 中的 `pass=false` 表示正确检出差异。容差场景每行增加 0.0000001。

在 1,000 行无指定键且全部值变化时，中位数由 129.796 ms 降至 11.714 ms。[优化前数据](baseline.csv)使用 be001d1 的比较器和本阶段基准测试，设置 `-Dbenchmark.maxUnkeyed=1000`，未测旧版无键万行耗时。

大组先抽样选列，再用文本分桶或数值二分缩小候选范围，最后仍按原规则逐格判断并允许重新配对。混合类型、低区分度或大量重叠候选仍可能触发大范围扫描。

## PostgreSQL 与 Python Bench

每组先执行一次正确性检查，再预热一次，计时 7 次 Java 执行器调用，含结果读取。对照[优化前](postgres-before.csv)和[优化后](postgres.csv)的各轮数据，最慢的 B09 中位数从 193.083 ms 降到 141.974 ms，降幅 26.5%。

两人合作次数不会超过任一人的参演次数。B09 先在严格来源条件下统计参演次数，再按最低合作次数过滤。[执行计划](B09-plan.txt)显示 42,894 条关系中有 21,930 条进入配对，自连接输出从 187,703 条降到 65,024 条，哈希聚合临时磁盘用量从 7,264 kB 降到 672 kB。执行计划单次耗时与 Java 端计时分开统计。

[交叉验证](crosscheck.csv)覆盖 11 条查询及 B14.series，共 336 行。Python Bench（上游 f36682f）和 Java 各自通过 golden 校验。B14 两组先将 Python 明细按 DataTrust 契约汇总，再按列逐行比较。双方原始哈希使用不同编码，12 组均不同。统一用 Bench 的 result_hash 计算后，12 组哈希和行比较全部一致。

## 复现

在项目根目录使用 PowerShell，准备好 JDK 21、Maven、Docker、已装载样本的默认容器和上游 Python 虚拟环境。按本机位置调整上游路径。

```powershell
mvn -B -f backend/pom.xml "-Dtest=ComparisonBenchmarkIT" test
$env:POSTGRES_PASSWORD = docker exec datatrust-postgres printenv POSTGRES_PASSWORD
mvn -B -f backend/pom.xml "-Dtest=*Test,*Tests,PostgresSampleIT" "-Dpostgres.benchmark=true" "-Dpostgres.explain=true" test
if ($LASTEXITCODE -ne 0) { throw 'Java tests failed' }
$warehouse = 'D:/amazon-movies-warehouse/amazon-movie-warehouse'
& "$warehouse/.venv/Scripts/python.exe" -B -X utf8 scripts/crosscheck_postgres.py "$warehouse"
python -X utf8 scripts/validate_pack.py
```

本次 Maven 使用已缓存依赖和本地空 settings 离线执行。后端 192 项测试通过，失败、错误、跳过均为 0。比较基准单独运行通过。新数据写入 `backend/target/m2-benchmark`，计划见 `backend/target/surefire-reports/TEST-*PostgresSampleIT.xml`。仅在 Java 测试成功后运行 Python，以免读取旧导出。
