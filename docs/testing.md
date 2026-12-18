# 测试策略

> Owner：M2（主责）｜ 全员执行 ｜ 更新：2026-12-11

## 1. 测试金字塔

| 层 | 范围 | 工具 | 目标 |
|---|---|---|---|
| 单元 | 归一化、哈希、比较、规则、状态机 | JUnit 5 | 快、无外部依赖 |
| 集成 | Repository、Flyway、JMS、执行器 | Testcontainers | 真数据库、真消息 |
| 端到端 | 导入套件 → 运行 → 报告 → Gate | SpringBootTest + REST | 主链路可演示 |
| 契约 | 与 Python bench 交叉验证 | 脚本 + golden | 口径一致 |

**比例建议**：单元 60%，集成 30%，E2E 10%。不追求覆盖率数字，追求关键路径覆盖。

## 2. 必测清单

### compare

- NULL vs 0、NULL vs 空串。
- `NaN`、`Infinity`、`-0.0`。
- 浮点容差边界（`1e-6`）。
- 行序不同、重复行、空结果、列顺序不同。
- 1 万行性能（本地 < 1s）。

### assertion

- 复合主键：`entity_genre(entity_id, genre_id, source)`。
- 单列主键：`entity_product(asin)`。
- 外键孤儿、空值率边界、值域边界。
- 规则参数缺失/非法时的错误。

### executor

每个引擎至少覆盖：

- 正常结果、空结果、NULL。
- 超时、行数截断。
- 非法查询（写操作）被拒绝。
- 连接失败的错误信息。

### suite / issue / gate

- 状态机合法/非法流转。
- 重复消息幂等。
- Gate 的 PASS/WARN/BLOCK 分支。
- 问题单去重与导出。

## 3. Testcontainers

| 容器 | 用途 | 测试 |
|---|---|---|
| `postgres:16-alpine` | 元数据库 + 目标库 | Repository、Flyway、PG executor |
| `neo4j:5.26-community` | 图目标库 | Cypher executor、图归一化 |

- 使用 `@Testcontainers(disabledWithoutDocker = true)`，无 Docker 时跳过。
- 容器复用：本地可开 `testcontainers.reuse.enable=true`。
- 不在测试中连接开发者本机数据库。

## 4. Fixture 策略

- Hive 默认 live（单机 Spark 3.5.1，`--profile hive`）；CI 与离线演示用 `fixtures/recorded/` 回放。
- `recorded/` 来自真实执行，带 `recordedAt`、`engineVersion`、`queryHash`；`dev/` 只给开发用，不能进验收运行。
- 报告中标注 `LIVE` / `RECORDED`；Gate 把“仅 RECORDED 覆盖”记为 `WARN`，`SYNTHETIC` 直接拒绝。
- 缺 fixture → `SKIPPED`，不是 `ERROR`。

## 5. 与 bench 交叉验证

M2 已完成 PostgreSQL 的 12 组验证。[实测数据与复现步骤](evidence/m2-stage6/README.md)保留双方原始哈希，下面的哈希比较使用同一列投影和同一编码。

```text
同一 golden + 同一查询 + 同一引擎
  Python bench 跑一次 → hash_py
  Java executor 跑一次 → hash_jd
  hash_py == hash_jd ? 记录一致 : 记录差异并定位
```

- 差异不是失败，是治理证据。
- 至少覆盖 B01、B02、B09 三条。
- 结果写入最终报告“验证”章节。

## 6. CI 门禁

```yaml
backend: mvn -B -f backend/pom.xml verify
frontend: npm install && npm run build
compose: docker compose -f docker/docker-compose.yml config --quiet
```

- PR 必须全绿才能合并。
- 测试失败优先修复，不允许长期 `@Disabled`。
- 偶发失败（flaky）必须建问题单，不能重跑掩盖。

## 7. 本地命令

```bash
# 全部后端测试
mvn -f backend/pom.xml test

# 只跑某个测试
mvn -f backend/pom.xml test -Dtest=CompareTest

# 跳过 Testcontainers（无 Docker）
mvn -f backend/pom.xml test -Dtest='!*ApplicationTests'

# 前端构建
cd frontend && npm run build
```

## 8. 不做的测试

- 不追求 100% 覆盖率。
- 不对 Hive 做现场性能断言。
- 不做大规模压力测试（3 周内收益低）。
- 不测试第三方库本身。
