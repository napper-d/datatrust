<#
.SYNOPSIS
  把 ETL 的 sample Parquet 装进 DataTrust 的单机 Spark (datatrust-spark) 并注册分区。

.DESCRIPTION
  只读 DataTrust 验收口径的 sample（golden=20261202-sample）；不要用全量 movie_dw 跑验收。
  步骤：复制 Parquet 到容器 /tmp/spark-warehouse/movie_dw.db -> 生成 drop/create/add partition
  SQL -> 用容器内 beeline 通过 HiveServer2 (localhost:10000) 执行 -> 查询行数。

  ParquetDir 指向 ETL 的 warehouse/distributed/data/sample_dw/movie_dw.db（10 张表各一个子目录，
  product/review 已有 Hive 风格分区目录）。仓库不提交 Parquet 数据。

.EXAMPLE
  docker compose -f docker/docker-compose.yml --profile hive up -d spark
  pwsh docker/hive/load_sample.ps1 -ParquetDir 'C:\dev\amazon-movie-warehouse\warehouse\distributed\data\sample_dw\movie_dw.db'
#>
param(
    [Parameter(Mandatory = $true)][string]$ParquetDir,
    [string]$Container = 'datatrust-spark',
    [string]$JdbcUrl = 'jdbc:hive2://localhost:10000',
    [string]$ContainerRoot = '/tmp/spark-warehouse/movie_dw.db'
)

$ErrorActionPreference = 'Stop'
if (-not (Test-Path -LiteralPath $ParquetDir -PathType Container)) { throw "Parquet 目录不存在：$ParquetDir" }
if (-not (Test-Path -LiteralPath (Join-Path $ParquetDir 'review') -PathType Container)) { throw "ParquetDir 里没有 review/：$ParquetDir" }

$state = docker inspect -f '{{.State.Running}}' $Container 2>$null
if ($state -ne 'true') { throw "容器 $Container 未运行。先执行 docker compose -f docker/docker-compose.yml --profile hive up -d spark" }

$tables = @('genre_dim', 'product', 'review', 'entity', 'entity_product', 'product_genre', 'entity_genre', 'person', 'person_alias', 'entity_person')
foreach ($t in $tables) { if (-not (Test-Path -LiteralPath (Join-Path $ParquetDir $t) -PathType Container)) { throw "ParquetDir 缺少表目录：$t" } }

Write-Host "[1/4] 复制 Parquet 到容器 $Container`:$ContainerRoot ..."
docker exec -u root $Container sh -lc "rm -rf '$ContainerRoot' && mkdir -p /tmp/spark-warehouse"
if ($LASTEXITCODE -ne 0) { throw '准备容器目录失败' }
docker cp (Join-Path $ParquetDir '.') "${Container}:$ContainerRoot"
if ($LASTEXITCODE -ne 0) { throw 'docker cp Parquet 失败' }
# docker cp 落到容器里的文件属主是 root；Spark Thrift Server 以 spark(185) 运行，
# 不 chown 的话下一次重跑 rm -rf 会 Permission denied。
docker exec -u root $Container chown -R spark:spark /tmp/spark-warehouse
if ($LASTEXITCODE -ne 0) { throw '修正容器目录属主失败' }

Write-Host '[2/4] 生成 Hive DDL（替换 __DATA_ROOT__，附带显式 ADD PARTITION）...'
$ddlPath = Join-Path $PSScriptRoot '01_create_tables.sql'
$sql = [IO.File]::ReadAllText($ddlPath, [Text.Encoding]::UTF8)
$sql = $sql.Replace('__DATA_ROOT__', "file://$ContainerRoot")

$builder = [System.Text.StringBuilder]::new()
[void]$builder.AppendLine("CREATE DATABASE IF NOT EXISTS movie_dw;")
foreach ($t in $tables) { [void]$builder.AppendLine("DROP TABLE IF EXISTS movie_dw.$t;") }
[void]$builder.AppendLine($sql)

# Hive 风格分区目录是 col=value/；DDL 是外部表，Spark 不会自动发现分区，显式 ADD PARTITION。
$partitionCount = 0
foreach ($file in Get-ChildItem -LiteralPath (Join-Path $ParquetDir 'product') -Recurse -File -Filter '*.parquet') {
    $rel = $file.FullName.Substring((Join-Path $ParquetDir 'product').Length + 1)
    $parts = $rel -split '[\\/]'
    foreach ($part in $parts[0..($parts.Length - 2)]) {
        if ($part -match '^v8_class=(.+)$') {
            [void]$builder.AppendLine("ALTER TABLE movie_dw.product ADD PARTITION (v8_class='$($Matches[1])');")
            $partitionCount++
        }
    }
}
$reviewSeen = [System.Collections.Generic.HashSet[string]]::new()
foreach ($file in Get-ChildItem -LiteralPath (Join-Path $ParquetDir 'review') -Recurse -File -Filter '*.parquet') {
    $rel = $file.FullName.Substring((Join-Path $ParquetDir 'review').Length + 1)
    $parts = $rel -split '[\\/]'
    $year = $null; $month = $null
    foreach ($part in $parts[0..($parts.Length - 2)]) {
        if ($part -match '^review_year=(\d+)$') { $year = $Matches[1] }
        if ($part -match '^review_month=(\d+)$') { $month = $Matches[1] }
    }
    if ($null -ne $year -and $null -ne $month) {
        $spec = "review_year=$year, review_month=$month"
        if ($reviewSeen.Add($spec)) {
            [void]$builder.AppendLine("ALTER TABLE movie_dw.review ADD PARTITION ($spec);")
            $partitionCount++
        }
    }
}
[void]$builder.AppendLine('SELECT count(*) AS entity_rows FROM movie_dw.entity;')
[void]$builder.AppendLine('SELECT count(*) AS review_rows FROM movie_dw.review;')

$localSql = Join-Path $env:TEMP 'datatrust_load_sample.sql'
[IO.File]::WriteAllText($localSql, $builder.ToString(), [Text.UTF8Encoding]::new($false))
docker cp $localSql "${Container}:/tmp/datatrust_load_sample.sql"
if ($LASTEXITCODE -ne 0) { throw '复制装载 SQL 失败' }

Write-Host "[3/4] 用 beeline 执行 DDL + $partitionCount 条 ADD PARTITION ..."
docker exec $Container /opt/spark/bin/beeline -u $JdbcUrl -f /tmp/datatrust_load_sample.sql
if ($LASTEXITCODE -ne 0) { throw 'beeline 执行装载失败（看上面的报错；确认 Spark 已 healthy、Parquet 路径可读）' }
Remove-Item -LiteralPath $localSql -ErrorAction SilentlyContinue

Write-Host "[4/4] 行数冒烟（sample 预期：entity=5000, review=63740；上一步 SQL 最后两行会打印）"
Write-Host '完成。若容器被重建，/tmp/spark-warehouse 不会保留，需要重跑本脚本。'
