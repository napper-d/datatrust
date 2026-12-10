// 演示数据：用于在真实 API 就绪前预览产品形态。
// 口径：DataTrust 是 ETL 多引擎查询实现的验收测试平台。
// 运行绑定契约版本与被测构建；一致性证据与数据可靠性前置检查分层。
// 注意：本文件的行数、差异数字是演示值，与 packs/movie-dw/golden/ 不一致；
// 接真实 API 后以运行结果为准，不要把这里的数字写进报告或答辩材料。

export const dataset = {
  name: 'movie-dw',
  label: 'Movie Data Warehouse',
  cases: 17,
  engines: 3,
  implementations: 33,
  contractVersion: 'movie-dw@1.0',
  sutBuild: 'etl-2026.12.10',
  sutCommit: 'a1b2c3d',
  updatedAt: '2026-12-10 13:45'
};

export const engines = [
  {
    id: 'postgres',
    name: 'PostgreSQL',
    role: '元数据 + 目标库',
    mode: 'LIVE',
    status: 'UP',
    latency: '12 ms',
    version: '16.16',
    color: '#2563eb'
  },
  {
    id: 'hive',
    name: 'Hive / Spark',
    role: '离线数仓',
    mode: 'LIVE',
    status: 'UP',
    latency: '1.4 s',
    version: '3.5.1',
    color: '#d97706'
  },
  {
    id: 'neo4j',
    name: 'Neo4j',
    role: '图目标库',
    mode: 'LIVE',
    status: 'UP',
    latency: '23 ms',
    version: '5.26.35',
    color: '#059669'
  }
];

export const triggerLabels = {
  manual: '人工验收',
  ci: 'CI 触发',
  contract_change: '契约变更'
};

export const initialRuns = [
  {
    id: 'RUN-20261210-0042',
    suite: 'movie-dw / acceptance',
    trigger: 'manual',
    status: 'WARN',
    gate: 'BLOCK',
    cases: 17,
    passed: 15,
    failed: 2,
    duration: '3m 18s',
    startedAt: '2026-12-10 13:42',
    contractVersion: 'movie-dw@1.0',
    sutBuild: 'etl-2026.12.10',
    sutCommit: 'a1b2c3d',
    engines: ['postgres', 'hive', 'neo4j']
  },
  {
    id: 'RUN-20261210-0041',
    suite: 'movie-dw / acceptance',
    trigger: 'ci',
    status: 'PASS',
    gate: 'PASS',
    cases: 17,
    passed: 17,
    failed: 0,
    duration: '3m 02s',
    startedAt: '2026-12-10 11:05',
    contractVersion: 'movie-dw@1.0',
    sutBuild: 'etl-2026.12.10-rc1',
    sutCommit: '9f8e7d6',
    engines: ['postgres', 'hive', 'neo4j']
  },
  {
    id: 'RUN-20261209-0040',
    suite: 'movie-dw / contract-regression',
    trigger: 'contract_change',
    status: 'PASS',
    gate: 'PASS',
    cases: 17,
    passed: 17,
    failed: 0,
    duration: '3m 11s',
    startedAt: '2026-12-09 16:20',
    contractVersion: 'movie-dw@1.0',
    sutBuild: 'etl-2026.12.09',
    sutCommit: '4c5d6e7',
    engines: ['postgres', 'hive', 'neo4j']
  },
  {
    id: 'RUN-20261208-0039',
    suite: 'movie-dw / acceptance',
    trigger: 'ci',
    status: 'WARN',
    gate: 'BLOCK',
    cases: 17,
    passed: 16,
    failed: 1,
    duration: '3m 26s',
    startedAt: '2026-12-08 15:10',
    contractVersion: 'movie-dw@1.0',
    sutBuild: 'etl-2026.12.08',
    sutCommit: '1a2b3c4',
    engines: ['postgres', 'hive', 'neo4j']
  },
  {
    id: 'RUN-20261207-0038',
    suite: 'movie-dw / smoke',
    trigger: 'manual',
    status: 'BLOCK',
    gate: 'BLOCK',
    cases: 6,
    passed: 4,
    failed: 2,
    duration: '1m 08s',
    startedAt: '2026-12-07 18:24',
    contractVersion: 'movie-dw@1.0',
    sutBuild: 'etl-2026.12.07',
    sutCommit: '0f1e2d3',
    engines: ['postgres', 'neo4j']
  },
  {
    id: 'RUN-20261207-0037',
    suite: 'movie-dw / acceptance',
    trigger: 'ci',
    status: 'PASS',
    gate: 'PASS',
    cases: 17,
    passed: 17,
    failed: 0,
    duration: '2m 58s',
    startedAt: '2026-12-07 10:02',
    contractVersion: 'movie-dw@1.0',
    sutBuild: 'etl-2026.12.07',
    sutCommit: '0f1e2d3',
    engines: ['postgres', 'hive', 'neo4j']
  },
  {
    id: 'RUN-20261206-0036',
    suite: 'movie-dw / acceptance',
    trigger: 'manual',
    status: 'PASS',
    gate: 'PASS',
    cases: 17,
    passed: 17,
    failed: 0,
    duration: '3m 05s',
    startedAt: '2026-12-06 17:40',
    contractVersion: 'movie-dw@1.0',
    sutBuild: 'etl-2026.12.06',
    sutCommit: '8d9e0f1',
    engines: ['postgres', 'hive', 'neo4j']
  },
  {
    id: 'RUN-20261205-0035',
    suite: 'movie-dw / acceptance',
    trigger: 'ci',
    status: 'WARN',
    gate: 'BLOCK',
    cases: 17,
    passed: 16,
    failed: 1,
    duration: '3m 22s',
    startedAt: '2026-12-05 14:15',
    contractVersion: 'movie-dw@1.0',
    sutBuild: 'etl-2026.12.05',
    sutCommit: '7c8d9e0',
    engines: ['postgres', 'hive', 'neo4j']
  }
];

export const trend = [
  { run: '0035', rate: 94 },
  { run: '0036', rate: 100 },
  { run: '0037', rate: 100 },
  { run: '0038', rate: 67 },
  { run: '0039', rate: 94 },
  { run: '0040', rate: 100 },
  { run: '0041', rate: 100 },
  { run: '0042', rate: 88 }
];

export const caseCatalog = [
  { id: 'B01', title: '年度电影数', engines: ['postgres', 'hive', 'neo4j'], tables: ['product', 'entity'] },
  { id: 'B02', title: '年度评论量与均分', engines: ['postgres', 'hive', 'neo4j'], tables: ['product', 'review'] },
  { id: 'B03', title: '月度/季度评论量', engines: ['hive'], tables: ['product', 'review'] },
  { id: 'B04', title: '周几评论量', engines: ['hive'], tables: ['product', 'review'] },
  { id: 'B05', title: '片名检索与版本数', engines: ['postgres', 'hive', 'neo4j'], tables: ['product', 'review'] },
  { id: 'B06', title: '导演作品数', engines: ['postgres', 'hive', 'neo4j'], tables: ['entity', 'entity_product'] },
  { id: 'B07', title: '演员参演/主演作品数', engines: ['postgres', 'hive', 'neo4j'], tables: ['entity', 'entity_product'] },
  { id: 'B08', title: '类型电影数', engines: ['postgres', 'hive', 'neo4j'], tables: ['product', 'entity_genre'] },
  { id: 'B09', title: '演员—演员合作 TopN', engines: ['postgres', 'hive', 'neo4j'], tables: ['entity', 'entity_genre'] },
  { id: 'B10', title: '导演—演员合作 TopN', engines: ['neo4j'], tables: ['entity', 'entity_genre'] },
  { id: 'B11', title: '高分电影 TopN', engines: ['postgres', 'hive', 'neo4j'], tables: ['product', 'review'] },
  { id: 'B12', title: '类型 + 年代统计', engines: ['postgres'], tables: ['product', 'entity_genre'] },
  { id: 'B13', title: '非电影数据量', engines: ['postgres'], tables: ['product'] },
  { id: 'B14', title: '哈利波特系列溯源', engines: ['postgres'], tables: ['product'] },
  { id: 'S01', title: '实体全景', engines: ['neo4j'], tables: ['entity', 'entity_genre', 'product'] },
  { id: 'S02', title: '类型内演员组合', engines: ['neo4j'], tables: ['entity', 'entity_genre'] },
  { id: 'S03', title: '正面评价占比', engines: ['neo4j'], tables: ['review', 'product'] }
];

export const runCaseResults = [
  { id: 'B01', postgres: 'PASS', hive: 'PASS', neo4j: 'PASS', rows: 126, ms: 184 },
  { id: 'B02', postgres: 'PASS', hive: 'PASS', neo4j: 'PASS', rows: 98, ms: 231 },
  { id: 'B03', postgres: null, hive: 'FAIL', neo4j: null, rows: 9, ms: 96 },
  { id: 'B04', postgres: null, hive: 'PASS', neo4j: null, rows: 7, ms: 88 },
  { id: 'B05', postgres: 'PASS', hive: 'FAIL', neo4j: 'FAIL', rows: 131, ms: 412 },
  { id: 'B06', postgres: 'PASS', hive: 'PASS', neo4j: 'PASS', rows: 20, ms: 205 },
  { id: 'B07', postgres: 'PASS', hive: 'PASS', neo4j: 'PASS', rows: 20, ms: 312 },
  { id: 'B08', postgres: 'PASS', hive: 'PASS', neo4j: 'PASS', rows: 24, ms: 168 },
  { id: 'B09', postgres: 'PASS', hive: 'PASS', neo4j: 'PASS', rows: 20, ms: 524 },
  { id: 'B10', postgres: null, hive: null, neo4j: 'PASS', rows: 20, ms: 478 },
  { id: 'B11', postgres: 'PASS', hive: 'PASS', neo4j: 'PASS', rows: 20, ms: 266 },
  { id: 'B12', postgres: 'PASS', hive: null, neo4j: null, rows: 87, ms: 193 },
  { id: 'B13', postgres: 'PASS', hive: null, neo4j: null, rows: 6, ms: 141 },
  { id: 'B14', postgres: 'PASS', hive: null, neo4j: null, rows: 1, ms: 377 },
  { id: 'S01', postgres: null, hive: null, neo4j: 'PASS', rows: 1, ms: 122 },
  { id: 'S02', postgres: null, hive: null, neo4j: 'PASS', rows: 20, ms: 611 },
  { id: 'S03', postgres: null, hive: null, neo4j: 'PASS', rows: 20, ms: 445 }
];

export const diff = {
  caseId: 'B05',
  title: '片名检索与版本数',
  keyword: 'Harry',
  runId: 'RUN-20261210-0042',
  contract: {
    version: 'movie-dw@1.0',
    clause: 'B05 · 片名检索与版本数',
    golden: 'golden/B05.json',
    goldenVersion: 'v3 · 2026-12-08 录制'
  },
  impls: {
    postgres: 'packs/movie-dw/queries/postgres/B05.sql',
    hive: 'packs/movie-dw/queries/hive/B05.sql',
    neo4j: 'packs/movie-dw/queries/neo4j/B05.cypher'
  },
  summary: { matched: 118, missing: 4, extra: 2, mismatch: 7, total: 131 },
  rules: [
    '数值容差 1e-3',
    '字符串 trim + lower',
    'NULLS LAST',
    '按契约 order 排序',
    '行数上限 10,000',
    '时间统一 UTC'
  ],
  rows: [
    {
      id: 'EB000L212HC',
      title: 'Harry Potter and the Sorcerer’s Stone',
      year: 2001,
      status: 'MATCH',
      note: '三库结果一致。',
      owner: 'M4',
      issue: null,
      golden: { versions: 12, products: 48, reviews: 18342 },
      postgres: { versions: 12, products: 48, reviews: 18342 },
      hive: { versions: 12, products: 48, reviews: 18342 },
      neo4j: { versions: 12, products: 48, reviews: 18342 }
    },
    {
      id: 'EB000L213HD',
      title: 'Harry Potter and the Chamber of Secrets',
      year: 2002,
      status: 'MISMATCH',
      note: 'Hive 的 version_count 少 1：entity.size 被当成字符串去重。',
      owner: 'M3',
      issue: 'ISS-013',
      golden: { versions: 10, products: 41, reviews: 15208 },
      postgres: { versions: 10, products: 41, reviews: 15208 },
      hive: { versions: 9, products: 41, reviews: 15208 },
      neo4j: { versions: 10, products: 41, reviews: 15208 }
    },
    {
      id: 'EB000L214HE',
      title: 'Harry Potter and the Prisoner of Azkaban',
      year: 2004,
      status: 'MISSING',
      note: 'Neo4j 缺少该实体：MATCH 使用了 entity_id 索引，但该节点未建索引。',
      owner: 'M4',
      issue: 'ISS-014',
      golden: { versions: 9, products: 39, reviews: 14776 },
      postgres: { versions: 9, products: 39, reviews: 14776 },
      hive: { versions: 9, products: 39, reviews: 14776 },
      neo4j: null
    },
    {
      id: 'EB000L215HF',
      title: 'Harry Potter and the Goblet of Fire',
      year: 2005,
      status: 'MATCH',
      note: '三库结果一致。',
      owner: 'M4',
      issue: null,
      golden: { versions: 11, products: 44, reviews: 16011 },
      postgres: { versions: 11, products: 44, reviews: 16011 },
      hive: { versions: 11, products: 44, reviews: 16011 },
      neo4j: { versions: 11, products: 44, reviews: 16011 }
    },
    {
      id: 'EB000L216HG',
      title: 'Harry Potter and the Order of the Phoenix',
      year: 2007,
      status: 'MISMATCH',
      note: 'PostgreSQL review_count 少 1：聚合时把 rating 为空的评论计入 DISTINCT 去重。',
      owner: 'M2',
      issue: 'ISS-011',
      golden: { versions: 8, products: 36, reviews: 13290 },
      postgres: { versions: 8, products: 36, reviews: 13289 },
      hive: { versions: 8, products: 36, reviews: 13290 },
      neo4j: { versions: 8, products: 36, reviews: 13290 }
    },
    {
      id: 'EB000L217HH',
      title: 'Harry Potter and the Half-Blood Prince',
      year: 2009,
      status: 'MISSING',
      note: 'Hive 未包含该实体，需重新录制 2026-12-09 之后的快照。',
      owner: 'M3',
      issue: 'ISS-013',
      golden: { versions: 9, products: 35, reviews: 12874 },
      postgres: { versions: 9, products: 35, reviews: 12874 },
      hive: null,
      neo4j: { versions: 9, products: 35, reviews: 12874 }
    },
    {
      id: 'EB000L218HI',
      title: 'Harry Potter and the Deathly Hallows Part 1',
      year: 2010,
      status: 'MATCH',
      note: '三库结果一致。',
      owner: 'M4',
      issue: null,
      golden: { versions: 7, products: 33, reviews: 11988 },
      postgres: { versions: 7, products: 33, reviews: 11988 },
      hive: { versions: 7, products: 33, reviews: 11988 },
      neo4j: { versions: 7, products: 33, reviews: 11988 }
    },
    {
      id: 'EB000L219HJ',
      title: 'Harry Potter and the Deathly Hallows Part 2',
      year: 2011,
      status: 'MISMATCH',
      note: 'Neo4j version_count 少 1：关系去重键使用了 product_id 而非 entity_id。',
      owner: 'M4',
      issue: 'ISS-014',
      golden: { versions: 8, products: 37, reviews: 13642 },
      postgres: { versions: 8, products: 37, reviews: 13642 },
      hive: { versions: 8, products: 37, reviews: 13642 },
      neo4j: { versions: 7, products: 37, reviews: 13642 }
    },
    {
      id: 'EB000L220HK',
      title: 'Harry Potter and the Cursed Child',
      year: 2016,
      status: 'MATCH',
      note: '三库结果一致。',
      owner: 'M4',
      issue: null,
      golden: { versions: 4, products: 18, reviews: 4201 },
      postgres: { versions: 4, products: 18, reviews: 4201 },
      hive: { versions: 4, products: 18, reviews: 4201 },
      neo4j: { versions: 4, products: 18, reviews: 4201 }
    },
    {
      id: 'EB000L221HL',
      title: 'Harry Potter: A History of Magic',
      year: 2017,
      status: 'EXTRA',
      note: 'Neo4j 多出该行：图模型把纪录片也归入了电影类型，未过滤 v8_class。',
      owner: 'M4',
      issue: 'ISS-014',
      golden: null,
      postgres: null,
      hive: null,
      neo4j: { versions: 3, products: 12, reviews: 2205 }
    }
  ]
};

export const assertions = [
  {
    id: 'Q-01',
    layer: 'CONFORMANCE',
    type: 'QUERY_CONFORMANCE',
    category: '查询一致性',
    name: 'B01 三引擎结果一致',
    target: 'B01 · 年度电影数',
    severity: 'HIGH',
    result: 'PASS',
    observed: '126 行 · 3 引擎',
    threshold: '逐行一致',
    owner: 'M1',
    issue: null,
    detail: '年度电影数在 PostgreSQL、Hive、Neo4j 归一化后完全一致。',
    query: 'compare(B01, postgres, hive, neo4j)'
  },
  {
    id: 'Q-02',
    layer: 'CONFORMANCE',
    type: 'QUERY_CONFORMANCE',
    category: '查询一致性',
    name: 'B02 三引擎结果一致',
    target: 'B02 · 年度评论量与均分',
    severity: 'HIGH',
    result: 'PASS',
    observed: '98 行 · 3 引擎',
    threshold: '逐行一致',
    owner: 'M1',
    issue: null,
    detail: '年度评论量与均分在三库一致，rating 已统一转为 numeric 比较。',
    query: 'compare(B02, postgres, hive, neo4j)'
  },
  {
    id: 'Q-03',
    layer: 'CONFORMANCE',
    type: 'QUERY_CONFORMANCE',
    category: '查询一致性',
    name: 'B05 三引擎结果一致',
    target: 'B05 · 片名检索与版本数',
    severity: 'HIGH',
    result: 'FAIL',
    observed: 'Hive 1 值不一致 · Neo4j 4 缺失 / 1 多出',
    threshold: '逐行一致',
    owner: 'M1',
    issue: 'ISS-014',
    detail: 'Hive 的 version_count 去重口径与 PostgreSQL 不同；Neo4j 缺少 4 个实体并多出 1 个未过滤 v8_class 的纪录片。',
    query: 'compare(B05, postgres, hive, neo4j)'
  },
  {
    id: 'Q-04',
    layer: 'CONFORMANCE',
    type: 'QUERY_CONFORMANCE',
    category: '查询一致性',
    name: 'B06 三引擎结果一致',
    target: 'B06 · 导演作品数',
    severity: 'HIGH',
    result: 'PASS',
    observed: '20 行 · 3 引擎',
    threshold: '逐行一致',
    owner: 'M1',
    issue: null,
    detail: '导演作品数在三库一致，TopN 截断位置相同。',
    query: 'compare(B06, postgres, hive, neo4j)'
  },
  {
    id: 'Q-05',
    layer: 'CONFORMANCE',
    type: 'QUERY_CONFORMANCE',
    category: '查询一致性',
    name: 'B07 三引擎结果一致',
    target: 'B07 · 演员参演/主演作品数',
    severity: 'HIGH',
    result: 'PASS',
    observed: '20 行 · 3 引擎',
    threshold: '逐行一致',
    owner: 'M1',
    issue: null,
    detail: '演员参演与主演作品数在三库一致。',
    query: 'compare(B07, postgres, hive, neo4j)'
  },
  {
    id: 'Q-06',
    layer: 'CONFORMANCE',
    type: 'QUERY_CONFORMANCE',
    category: '查询一致性',
    name: 'B08 三引擎结果一致',
    target: 'B08 · 类型电影数',
    severity: 'HIGH',
    result: 'PASS',
    observed: '24 行 · 3 引擎',
    threshold: '逐行一致',
    owner: 'M1',
    issue: null,
    detail: '类型电影数在三库一致，类型展开未产生重复计数。',
    query: 'compare(B08, postgres, hive, neo4j)'
  },
  {
    id: 'Q-07',
    layer: 'CONFORMANCE',
    type: 'QUERY_CONFORMANCE',
    category: '查询一致性',
    name: 'B09 三引擎结果一致',
    target: 'B09 · 演员—演员合作 TopN',
    severity: 'HIGH',
    result: 'PASS',
    observed: '20 行 · 3 引擎',
    threshold: '逐行一致',
    owner: 'M1',
    issue: null,
    detail: '合作次数 TopN 在三库一致，并列名次按契约规则稳定排序。',
    query: 'compare(B09, postgres, hive, neo4j)'
  },
  {
    id: 'Q-08',
    layer: 'CONFORMANCE',
    type: 'QUERY_CONFORMANCE',
    category: '查询一致性',
    name: 'B11 三引擎结果一致',
    target: 'B11 · 高分电影 TopN',
    severity: 'HIGH',
    result: 'PASS',
    observed: '20 行 · 3 引擎',
    threshold: '逐行一致',
    owner: 'M1',
    issue: null,
    detail: '高分电影 TopN 在三库一致。',
    query: 'compare(B11, postgres, hive, neo4j)'
  },
  {
    id: 'Q-09',
    layer: 'CONFORMANCE',
    type: 'QUERY_CONFORMANCE',
    category: '查询一致性',
    name: 'S01 实体全景',
    target: 'S01 · Neo4j 实体全景',
    severity: 'HIGH',
    result: 'PASS',
    observed: '1 行 · 聚合结果',
    threshold: '与契约一致',
    owner: 'M4',
    issue: null,
    detail: 'Neo4j 实体全景的计数与契约声明一致。',
    query: 'compare(S01, neo4j, contract)'
  },
  {
    id: 'Q-10',
    layer: 'CONFORMANCE',
    type: 'QUERY_CONFORMANCE',
    category: '查询一致性',
    name: 'S02 类型内演员组合',
    target: 'S02 · Neo4j 类型内演员组合',
    severity: 'HIGH',
    result: 'PASS',
    observed: '20 行',
    threshold: '与契约一致',
    owner: 'M4',
    issue: null,
    detail: '类型内演员组合 TopN 与契约声明一致。',
    query: 'compare(S02, neo4j, contract)'
  },
  {
    id: 'Q-11',
    layer: 'CONFORMANCE',
    type: 'QUERY_CONFORMANCE',
    category: '查询一致性',
    name: 'S03 正面评价占比',
    target: 'S03 · Neo4j 正面评价占比',
    severity: 'HIGH',
    result: 'PASS',
    observed: '20 行',
    threshold: '容差 1e-3',
    owner: 'M4',
    issue: null,
    detail: '正面评价占比与 golden 在容差内一致。',
    query: 'compare(S03, neo4j, golden)'
  },
  {
    id: 'R-01',
    layer: 'CONFORMANCE',
    type: 'RESULT_CONTRACT',
    category: '结果契约',
    name: '输出列与契约一致',
    target: '17 条查询契约',
    severity: 'HIGH',
    result: 'PASS',
    observed: '17 / 17 用例',
    threshold: '= 100%',
    owner: 'M1',
    issue: null,
    detail: '列名、类型与顺序均与契约声明一致。',
    query: 'validateSchema(suite)'
  },
  {
    id: 'R-02',
    layer: 'CONFORMANCE',
    type: 'RESULT_CONTRACT',
    category: '结果契约',
    name: '行序按契约 order 排序',
    target: '17 条查询契约',
    severity: 'MEDIUM',
    result: 'PASS',
    observed: '17 / 17 用例',
    threshold: '= 100%',
    owner: 'M1',
    issue: null,
    detail: '比较前按契约 order 重排，避免数据库默认排序造成假阳性。',
    query: 'validateOrder(suite)'
  },
  {
    id: 'P-01',
    layer: 'CONFORMANCE',
    type: 'PERFORMANCE_BUDGET',
    category: '性能预算',
    name: 'PostgreSQL p95 ≤ 800ms',
    target: 'postgres · 全部用例',
    severity: 'MEDIUM',
    result: 'PASS',
    observed: '412 ms',
    threshold: '≤ 800 ms',
    owner: 'M2',
    issue: null,
    detail: '最慢用例 B05，仍在预算内。',
    query: 'p95(run.results[engine=postgres])'
  },
  {
    id: 'P-02',
    layer: 'CONFORMANCE',
    type: 'PERFORMANCE_BUDGET',
    category: '性能预算',
    name: 'Neo4j p95 ≤ 900ms',
    target: 'neo4j · 全部用例',
    severity: 'MEDIUM',
    result: 'PASS',
    observed: '611 ms',
    threshold: '≤ 900 ms',
    owner: 'M4',
    issue: null,
    detail: 'S02 最慢，仍在预算内。',
    query: 'p95(run.results[engine=neo4j])'
  },
  {
    id: 'D-01',
    layer: 'RELIABILITY',
    type: 'DATA_ASSERTION',
    category: '完整性',
    name: 'product.asin 非空',
    target: 'product.asin',
    severity: 'HIGH',
    result: 'PASS',
    observed: '0 / 253,059',
    threshold: '= 0',
    owner: 'M2',
    issue: null,
    detail: '主键列无空值，商品维度可安全关联。',
    query: 'SELECT count(*) FROM product WHERE asin IS NULL'
  },
  {
    id: 'D-02',
    layer: 'RELIABILITY',
    type: 'DATA_ASSERTION',
    category: '完整性',
    name: 'review.review_id 唯一',
    target: 'review.review_id',
    severity: 'HIGH',
    result: 'PASS',
    observed: '1,916,021 distinct',
    threshold: '重复 = 0',
    owner: 'M2',
    issue: null,
    detail: '评论事实表主键唯一，未发现重复评论。',
    query: 'SELECT count(*) - count(DISTINCT review_id) FROM review'
  },
  {
    id: 'D-03',
    layer: 'RELIABILITY',
    type: 'DATA_ASSERTION',
    category: '完整性',
    name: 'entity.year 空值率',
    target: 'entity.year',
    severity: 'MEDIUM',
    result: 'WARN',
    observed: '61.78%',
    threshold: '≤ 60%',
    owner: 'M2',
    issue: 'ISS-009',
    detail: '空值率高于目标，但属于上游数据固有缺失，已登记为 ACCEPTED。',
    query: 'SELECT avg(CASE WHEN year IS NULL THEN 1 ELSE 0 END) FROM entity'
  },
  {
    id: 'D-04',
    layer: 'RELIABILITY',
    type: 'DATA_ASSERTION',
    category: '完整性',
    name: 'entity_genre 复合主键',
    target: 'entity_genre(entity_id, genre_id, source)',
    severity: 'HIGH',
    result: 'PASS',
    observed: '0 重复',
    threshold: '= 0',
    owner: 'M2',
    issue: null,
    detail: '复合主键包含 source，避免 IMDb 与 TMDB 来源互相覆盖。',
    query: 'SELECT count(*) FROM (SELECT entity_id, genre_id, source FROM entity_genre GROUP BY 1,2,3 HAVING count(*) > 1) t'
  },
  {
    id: 'D-05',
    layer: 'RELIABILITY',
    type: 'DATA_ASSERTION',
    category: '完整性',
    name: 'entity_product 单列主键',
    target: 'entity_product.asin',
    severity: 'HIGH',
    result: 'PASS',
    observed: '0 重复',
    threshold: '= 0',
    owner: 'M2',
    issue: null,
    detail: 'entity_product 以 asin 为唯一键，一个商品只映射一个实体。',
    query: 'SELECT count(*) - count(DISTINCT asin) FROM entity_product'
  },
  {
    id: 'D-06',
    layer: 'RELIABILITY',
    type: 'DATA_ASSERTION',
    category: '一致性',
    name: 'fact_review 商品外键覆盖',
    target: 'fact_review.product_asin → product.asin',
    severity: 'HIGH',
    result: 'PASS',
    observed: '99.87%',
    threshold: '≥ 99.5%',
    owner: 'M2',
    issue: null,
    detail: '少量孤儿评论来自已下架商品，低于阈值。',
    query: 'SELECT 1 - count(*) FILTER (WHERE p.asin IS NULL)::numeric / count(*) FROM fact_review r LEFT JOIN product p ON p.asin = r.product_asin'
  },
  {
    id: 'D-07',
    layer: 'RELIABILITY',
    type: 'DATA_ASSERTION',
    category: '一致性',
    name: '评分范围 1–10',
    target: 'review.rating',
    severity: 'HIGH',
    result: 'PASS',
    observed: '0 越界',
    threshold: '= 0',
    owner: 'M2',
    issue: null,
    detail: '评分全部落在契约范围内。',
    query: 'SELECT count(*) FROM review WHERE rating < 1 OR rating > 10'
  },
  {
    id: 'D-08',
    layer: 'RELIABILITY',
    type: 'DATA_ASSERTION',
    category: '唯一性',
    name: 'bridge_genre 重复边',
    target: 'bridge_genre',
    severity: 'HIGH',
    result: 'FAIL',
    observed: '3 条重复边',
    threshold: '= 0',
    owner: 'M4',
    issue: 'ISS-007',
    detail: 'Cypher 的 MERGE 未包含 source 字段，导致 IMDb/TMDB 来源边被合并。',
    query: 'MATCH (m:Movie)-[r:IN_GENRE]->(g:Genre) WITH m,g,count(r) AS c WHERE c > 1 RETURN count(*)'
  },
  {
    id: 'D-09',
    layer: 'RELIABILITY',
    type: 'DATA_ASSERTION',
    category: '时效性',
    name: '评论数据新鲜度',
    target: 'fact_review.review_date',
    severity: 'MEDIUM',
    result: 'WARN',
    observed: '11 天',
    threshold: '≤ 7 天',
    owner: 'M2',
    issue: 'ISS-004',
    detail: '上游 ETL 延迟导致，已恢复并在 2026-12-09 关闭。',
    query: 'SELECT current_date - max(review_date) FROM fact_review'
  }
];

export const gate = {
  status: 'BLOCK',
  score: 85,
  label: '阻断验收',
  policy:
    '按 100% 用例通过目标，B03、B05 两条契约用例未通过，阻断本次验收；修复关联发现并重跑后重新判定。',
  decidedAt: '2026-12-10 13:45',
  blockers: 2,
  high: 2,
  medium: 2,
  conformance: { passed: 14, total: 15 },
  reliability: { passed: 6, total: 9 }
};

export const issues = [
  {
    id: 'ISS-014',
    title: 'Neo4j B05 缺失 4 行并多出 1 行',
    status: 'OPEN',
    severity: 'HIGH',
    owner: 'M4',
    engine: 'neo4j',
    caseId: 'B05',
    contractVersion: 'movie-dw@1.0',
    firstSeenRun: 'RUN-20261210-0042',
    lastSeenRun: 'RUN-20261210-0042',
    firstSeenAt: '2026-12-10 13:44',
    lastSeenAt: '2026-12-10 13:44',
    description:
      'B05 在 Neo4j 上缺少 4 个实体，同时多出 1 个纪录片节点。缺少的实体集中在 2004 与 2009 年，疑似 MATCH 未走 entity_id 索引；多出的行未过滤 v8_class。',
    impact: 'B05 无法通过三库一致性证据；S01 实体全景可能受影响。',
    evidence: 'diff/B05.json · RUN-20261210-0042',
    timeline: [
      { time: '13:44', text: '由 B05 差异自动登记，绑定契约 movie-dw@1.0。', actor: 'system' }
    ]
  },
  {
    id: 'ISS-011',
    title: 'PostgreSQL B05 review_count 少 1',
    status: 'OPEN',
    severity: 'HIGH',
    owner: 'M2',
    engine: 'postgres',
    caseId: 'B05',
    contractVersion: 'movie-dw@1.0',
    firstSeenRun: 'RUN-20261210-0042',
    lastSeenRun: 'RUN-20261210-0042',
    firstSeenAt: '2026-12-10 13:44',
    lastSeenAt: '2026-12-10 13:44',
    description:
      'B05 在 PostgreSQL 上 review_count 少 1：聚合时把 rating 为空的评论计入 DISTINCT 去重。',
    impact: 'B05 行级一致性失败；评论数相关用例需要回归。',
    evidence: 'diff/B05.json · RUN-20261210-0042',
    timeline: [
      { time: '13:44', text: '由 B05 差异自动登记，绑定契约 movie-dw@1.0。', actor: 'system' }
    ]
  },
  {
    id: 'ISS-013',
    title: 'Hive B03 月份补零缺失',
    status: 'OPEN',
    severity: 'MEDIUM',
    owner: 'M3',
    engine: 'hive',
    caseId: 'B03',
    contractVersion: 'movie-dw@1.0',
    firstSeenRun: 'RUN-20261208-0039',
    lastSeenRun: 'RUN-20261210-0042',
    firstSeenAt: '2026-12-08 15:12',
    lastSeenAt: '2026-12-10 13:44',
    description:
      'Hive 的 B03 月度趋势在无评论月份缺少补 0 行，输出 9 行而非 12 行。需要构造完整月份序列后左连接。',
    impact: '月度趋势会出现断点；季度聚合暂不受影响。',
    evidence: 'queries/hive/B03.sql · fixtures/recorded/B03-hive.json',
    timeline: [
      { time: '12-08 15:12', text: '由 M3 创建，附 recorded 回放对比。', actor: 'M3' },
      { time: '12-10 13:44', text: '本轮验收再次复现。', actor: 'system' }
    ]
  },
  {
    id: 'ISS-007',
    title: 'bridge_genre 存在 3 条重复边',
    status: 'FIXING',
    severity: 'HIGH',
    owner: 'M4',
    engine: 'neo4j',
    caseId: 'D-08',
    contractVersion: 'movie-dw@1.0',
    firstSeenRun: 'RUN-20261208-0039',
    lastSeenRun: 'RUN-20261210-0042',
    firstSeenAt: '2026-12-08 16:40',
    lastSeenAt: '2026-12-10 13:44',
    description:
      'D-08 断言失败：bridge_genre 有 3 条重复边。MERGE 只按 (movie, genre) 匹配，未包含 source，导致 IMDb 与 TMDB 的来源边被合并。',
    impact: '类型计数偏高，B08 与 B12 可能受影响。',
    evidence: 'evidence/D-08.json · lineage/bridge_genre',
    timeline: [
      { time: '12-08 16:40', text: '由 M4 创建。', actor: 'M4' },
      { time: '12-09 14:20', text: '定位到 MERGE 键缺少 source。', actor: 'M4' },
      { time: '12-10 11:05', text: '修复脚本已写好，等待回归。', actor: 'M4' }
    ]
  },
  {
    id: 'ISS-009',
    title: 'entity.year 空值率 61.78%',
    status: 'ACCEPTED',
    severity: 'LOW',
    owner: 'M2',
    engine: 'postgres',
    caseId: 'D-03',
    contractVersion: 'movie-dw@1.0',
    firstSeenRun: 'RUN-20261206-0036',
    lastSeenRun: 'RUN-20261210-0042',
    firstSeenAt: '2026-12-06 17:44',
    lastSeenAt: '2026-12-10 13:44',
    description:
      'entity.year 空值 67,589 行，占 61.78%，高于 60% 目标。确认为上游抽样数据的固有缺失，不在本项目修复。',
    impact: '年度趋势类查询只覆盖 41,813 个有年份实体，报告中需注明口径。',
    evidence: 'evidence/D-03.json · docs/01_数据字典与口径.md',
    timeline: [
      { time: '12-06 17:44', text: '由 M2 创建。', actor: 'M2' },
      { time: '12-09 17:42', text: '全员确认接受，Gate 记为 WARN 而非 FAIL。', actor: 'M1' }
    ]
  },
  {
    id: 'ISS-004',
    title: '评论数据滞后 11 天',
    status: 'CLOSED',
    severity: 'MEDIUM',
    owner: 'M2',
    engine: 'postgres',
    caseId: 'D-09',
    contractVersion: 'movie-dw@1.0',
    firstSeenRun: 'RUN-20261205-0035',
    lastSeenRun: 'RUN-20261209-0040',
    firstSeenAt: '2026-12-05 14:18',
    lastSeenAt: '2026-12-09 16:22',
    description:
      'fact_review 最新评论日期比当前日期晚 11 天，超过 7 天阈值。上游 ETL 补跑后恢复。',
    impact: '时效性检查告警，不影响历史趋势。',
    evidence: 'evidence/D-09.json',
    timeline: [
      { time: '12-05 14:18', text: '由 M2 创建。', actor: 'M2' },
      { time: '12-09 18:10', text: '上游补跑完成，检查恢复 PASS。', actor: 'M2' }
    ]
  }
];

// 证据链详情：仅包含有差异或发现的契约；其余契约由用例目录与运行结果推导。
export const lineageDetails = {
  B05: {
    diff: { id: 'B05', status: 'FAIL', summary: '4 缺失 · 1 多出 · 7 值不一致' },
    findings: ['ISS-014', 'ISS-011'],
    gate: 'BLOCK'
  },
  B03: {
    diff: null,
    findings: ['ISS-013'],
    gate: 'BLOCK'
  }
};

export const datasetStats = [
  { label: '商品', value: '253,059' },
  { label: '评论', value: '1,916,021' },
  { label: '有年份实体', value: '41,813' }
];
