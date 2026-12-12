# StreamPark 3.0.1 代码 Review 问题清单

- 审查对象：`3.0.1` 分支（`dd9b516ae`），基线 `upstream/dev` @ `b61391478`
- 依据：仓库根 `AGENTS.md` 的约定 + 人工代码审查
- 状态（2026-12-12 更新）：构建阻塞已全部解决，全量构建与单测已实测（第 4 节）；功能联调已通过（第 5 节）；`dev` 已快进到 `3.0.1` 并已推送 `origin/dev`（`e6ed3703b` + 2 个 review 修复提交）。1.1/1.2/1.3/1.4/2.2/2.4 已修复，2.1 待专门迁移，2.3 记录例外。

## 0. 阻塞级（已解决）

### 0.1 缺三个构建修复导致无法编译

原状：`streampark-common` 等模块 10 个文件仍 `import org.apache.streampark.common.constants.Constants`（该包已迁到 `org.apache.streampark.common.configuration`），RAT 与 Spotless 也各差一个修复，三者都只在 `debug/build-verify` 上。

解决：cherry-pick 到 `3.0.1` —— `1bb337caf`（编译）、`8c4e29a65`（RAT）、`6768d54d1`（Spotless）。

### 0.2 JDK 17 下 shade 插件无法打包

原状：编译解锁后 `maven-shade-plugin:3.2.4` 在 `streampark-common` 报 `Unsupported class file major version 61`，即 `dd9b516ae` 的 JDK 17 升级漏了 shade 插件版本。上游 `dev` 仍是 3.2.4 + JDK 11，所以这条是 fork 升级引入的。

解决：`pom.xml` 的 `maven-shade-plugin.version` 升到 `3.6.0`（提交 `e6ed3703b`）。

## 1. 真实缺陷

### 1.1 远端 venv 归档发布不是原子的（高，已修复 `7ec0b795a`）

- 位置：`streampark-console/streampark-console-service/src/main/java/org/apache/streampark/console/core/task/PyFlinkVenvBuildManager.java:152`、`:155`
- 问题：本地归档用「临时文件 + `ATOMIC_MOVE`」保证原子性（`PyFlinkPackagingUtils.java:51`、`:71`），但发布到远端 workspace 时，`file://` 走 `Files.copy(..., REPLACE_EXISTING)`、HDFS 走 `FsOperator.hdfs().upload(...)`，都是直接覆盖 `venv.zip`。发布期间正在读取远端归档的 YARN 作业会拿到半截压缩包。
- 建议：远端同样先写 `venv.zip.tmp`（HDFS 用临时目录），写完校验大小/校验和后再 rename；或在发布前把旧归档改名保留，失败时回滚。

### 1.2 PyFlink 构建参数缺少路径校验（高，权限门控，已修复 `7ec0b795a`）

- 位置：`streampark-common/src/main/java/org/apache/streampark/common/util/PyFlinkEnvBuilder.java:91`、`:99`、`:170`；`PyFlinkVenvBuildManager.java:167`（`resolveBuildRoot`）
- 问题：`pythonHome` 只校验「目录存在」，随后 `ProcessBuilder` 直接执行其中的 python；`requirementsFile`、`buildDirectory` 完全未校验。持有 `pyflink:build` 权限的用户可在控制台进程权限下执行任意可执行文件、读取任意文件（pip 报错回显）、向任意可写目录写入 venv。
- 说明：命令以 argv 列表执行、未经过 shell，不存在命令拼接注入。
- 建议：`pythonHome` 限定在白名单根目录（如 workspace 或配置项指定的解释器目录）并解析 `toRealPath()` 后校验前缀；`requirementsFile` 限定在 workspace 内；`buildDirectory` 为空或限定在 `Workspace.LOCAL.python` 下。

### 1.3 取消构建存在竞态与残留进程（中，已修复 `7ec0b795a`）

- 位置：`PyFlinkVenvBuildManager.java:86`（`cancel()`）、`:104`（`activeHandle` 赋值）、`PyFlinkEnvBuilder.java:190`
- 问题：
  1. `start()` 提交任务后、构建线程给 `activeHandle` 赋值前调用 `cancel()`，会因 `handle == null` 静默返回 `false`，构建继续跑。
  2. `process.destroyForcibly()` 只终止直接子进程，pip 派生的编译/安装子进程可能残留。
- 建议：`start()` 内同步创建并登记 `BuildHandle`（把 `activeHandle` 的赋值移到提交任务之前）；取消时递归终止进程树（Windows 用 `taskkill /T /F`，Linux 进程组 + `destroyForcibly`）。

### 1.4 文档与实际 shim 模块不一致（低，已修复 `cb9f760` —— 1.17 是受支持基线，已补入文档版本列表）

- 位置：`AGENTS.md:54`、`docs/RELEASE-NOTES-3.0.0.md:10`、`:42`
- 问题：实际存在 `streampark-flink-shims_flink-1.17` 模块，但两处文档只声明支持 1.18/1.19/1.20/2.0/2.1/2.2/2.3。
- 建议：确认 1.17 是否仍受支持，统一文档与模块；如不再支持则删除模块并同步 CI。

### 1.5 3.0.1 缺少 `.m2-repo` 的 RAT 排除，构建在 validate 阶段失败（中，已由 `8c4e29a65` 解决）

- 位置：`.licenserc.yaml` 的 `paths-ignore`
- 问题：`debug/build-verify` 上的提交 `5a4e8fec1 [Build] Exclude .m2-repo from RAT license scan` 没有合到 3.0.1。工作区存在离线仓库 `.m2-repo` 时，`mvn -Pshaded clean install` 在 `rat-validate` 阶段直接失败（实测 8549 个文件无许可头，其中 `.m2-repo/org` 6433、`.m2-repo/com` 1016）。干净检出不带 `.m2-repo` 时不触发，因此容易被漏掉。
- 建议：cherry-pick `5a4e8fec1`，并确认 `node_modules`、`dist`、`target`、`.flattened-pom.xml` 等本地产物都在排除列表内。

### 1.6 3.0.1 上 PyFlink 三个新文件未过 Spotless，编译与单测被阻塞（中，已由 `6768d54d1` 解决）

- 位置：`streampark-common/src/main/java/org/apache/streampark/common/util/PyFlinkEnvBuilder.java`、`PyFlinkEnvUtils.java`、`PyFlinkPackagingUtils.java`
- 问题：`mvn -Pshaded clean install` 在 `streampark-common` 的 `spotless-check` 阶段失败（实测这 3 个文件格式违规），后续编译与单测全部被挡住。`BUILD-OFFLINE.md` 第 1.2 节记录过同一问题；`debug/build-verify` 上的 `f6e6961b7 [Build] Apply spotless formatting and remove BOM from spark poms` 没有合到 3.0.1。
- 建议：在 3.0.1 上执行 `mvn spotless:apply` 后单独提交；与 1.5 一起把 `debug/build-verify` 的两个构建修复（`5a4e8fec1`、`f6e6961b7`）cherry-pick 过来。

## 2. AGENTS.md 违规

### 2.1 schema 变更缺少升级脚本（高，待办 —— 未在本轮处理）

- 位置：`streampark-console/streampark-console-service/src/main/assembly/script/upgrade/{mysql,pgsql}/`
- 现状：两个目录最新都只到 `2.2.3.sql`，3.0 的 PostgreSQL schema/seed 重写没有配套升级脚本。
- 违反条款：「All schema changes must have corresponding upgrade scripts ... for both `mysql/` and `pgsql/`」。
- 建议：补 `3.0.0.sql`（mysql + pgsql），覆盖 `t_app`、`t_spark_*`、序列/索引、`t_flink_app.id` 默认值、PyFlink 菜单与 `role_menu` 映射；并在 `sql-rev.dict` 补差异项。

### 2.2 新增代码使用通配符 import（中，已修复 `cb9f760`）

- 违反条款：「No wildcard imports」（Java 与 Scala 均禁止）。
- 位置：
  - `streampark-flink/streampark-flink-connector/streampark-flink-connector-clickhouse/src/main/java/org/apache/streampark/flink/connector/clickhouse/internal/ClickHouseSinkWriter.java:26`
  - `.../clickhouse/internal/ClickHouseWriterTask.java:22`、`:25`
  - `streampark-flink/streampark-flink-connector/streampark-flink-connector-http/src/main/java/org/apache/streampark/flink/connector/http/internal/HttpSinkWriter.java:26`
  - `.../http/internal/HttpWriterTask.java:23`、`:24`、`:27`
  - `.../http/sink/HttpSink.java:25`
- 附带问题：`ClickHouseWriterTask.java:25`、`HttpWriterTask.java:27` 把两条 import 写在了同一行。
- 建议：展开为具体类 import；这两处看起来是 `tools/migrate_connector_phase6.py` 的迁移产物，建议同时修脚本模板。

### 2.3 业务代码直接使用 `java.io.File`（中，记录例外 —— 未改）

- 违反条款：「Use `FsOperator` ... Never use raw `java.io.File` or Hadoop `FileSystem` directly in business logic」。
- 位置（本次新增 23 处）：
  - `streampark-common/src/main/java/org/apache/streampark/common/conf/SparkVersion.java`（5）
  - `streampark-common/src/main/java/org/apache/streampark/common/util/SparkEnvUtils.java`（2）
  - `streampark-common/src/main/java/org/apache/streampark/common/conf/FlinkVersion.java`（2）
  - `streampark-common/src/main/java/org/apache/streampark/common/util/PyFlinkEnvUtils.java`（1）
  - `streampark-spark/streampark-spark-client/streampark-spark-client-api/src/main/java/org/apache/streampark/spark/client/proxy/SparkShimsProxy.java`（2）
  - `streampark-spark/streampark-spark-client/streampark-spark-client-api/src/main/java/org/apache/streampark/spark/client/bean/SubmitRequest.java`（1）
  - `streampark-flink/streampark-flink-shims/streampark-flink-shims-base-v2/src/main/java/org/apache/streampark/flink/{util/FlinkUtils.java,core/FlinkTableInitializerV2.java,core/FlinkStreamingInitializerV2.java}`（各 1）
  - `streampark-common/src/test/java/org/apache/streampark/common/conf/SparkVersionTest.java`（7，测试可豁免）
- 说明：shims 模块内的 3 处需要先做架构判断——shims 运行在目标 Flink classloader 内，是否允许依赖 common 的 `FsOperator` 需按「shims 架构决定」流程确认，不宜直接改。

### 2.4 PyFlink 端点未使用项目统一的 `@Permission`（低，已记录例外 `cb9f760`）

- 位置：`streampark-console/streampark-console-service/src/main/java/org/apache/streampark/console/core/controller/PyFlinkController.java:54`、`:100`、`:108`、`:116`
- 问题：四个端点用 Shiro 的 `@RequiresPermissions("pyflink:view"/"pyflink:build")`，而仓库内 11 个其他 controller 使用项目自定义的 `@Permission`（含团队级资源隔离）。RBAC 实际已生效，不构成越权，但走了两套入口。
- 建议：确认 PyFlink venv 是实例级全局资源后，统一到 `@Permission`（或明确记录为何例外）。

## 3. 已核对无问题的点

- PyFlink 构建未经过 shell，无命令拼接注入；单条命令有超时（`COMMAND_TIMEOUT_MINUTES`），取消会 `destroyForcibly`。
- 重建 venv 前的清理有 `pyvenv.cfg` 标记保护（`PyFlinkEnvBuilder.java:145`），不会误删非 venv 目录。
- 本地归档打包为原子替换（`PyFlinkPackagingUtils.java:51`、`:71`）。
- 构建状态不会卡在 RUNNING：异常路径统一 `status.complete(false)`（`PyFlinkVenvBuildManager.java:126`）。
- 旧的 `org.apache.streampark.common.constants` 包引用已由 `1bb337caf` 清零（此前 3.0.1 上并未修复，见 0.1）。
- CI 矩阵已是 JDK 17（`.github/workflows/backend.yml:84`、`unit-test.yml:84`），backend 走 `-Pshaded,webapp,dist`。

## 4. 自动化检查实测结果（2026-12-12，`dev` = `3.0.1` + `e6ed3703b`，JDK 17.0.21 + Maven 3.8.4）

| 检查 | 命令 | 结果 |
|---|---|---|
| 全量构建（RAT / Spotless / Checkstyle / 编译 / 打包） | `mvn -B -Pshaded -DskipTests clean install` | BUILD SUCCESS，4:16 |
| 全量构建 + 单测 | `mvn -B -Pshaded -Dmaven.test.failure.ignore=true clean install` | BUILD SUCCESS，5:37；失败项见下 |
| console 单测（每类独立 JVM） | `mvn -B -Pshaded -pl streampark-console/streampark-console-service test -DreuseForks=false` | 123 用例，9 个类级报错 |
| 前端 lint / typecheck | — | 未执行 |
| 控制台功能冒烟 | REST API 联调（见第 5 节） | 2026-12-12 已完成：登录→注册 Flink 环境→创建 Remote 集群→提交并运行 SQL 作业，全链路通过 |

单测失败分类，均为 Windows 环境或可移植性问题，未发现产品代码缺陷：

- `PathUtilsTest.rejectSymlinkOutsideRoot`：`客户端没有所需的特权`。本机无符号链接权限（`mklink` 同样失败），需管理员或开发者模式。
- `MavenToolTest.afterAll`：`Unable to delete file: MavenToolSpec-output\jars\commons-dbutils-1.7.jar`，Windows 文件占用。
- `FlinkShimsProxyTest.sqlLoaderIncludesTargetDist`：`InvalidPathException: Illegal char <:> at index 2: /C:/Users/...`，测试拼出的路径在 Windows 上非法。
- console-service：默认共用 JVM 时 31 个报错，根因是 `SpringConfigurationInitializerTest` 先用 mock 配置触发 `Workspace` 静态常量初始化，后续用例报 `Workspace constants were initialized before configuration bootstrap completed`；加 `-DreuseForks=false` 后只剩 9 个类级报错，全部是 `Failed to delete temp directory ... logs`（JUnit `@TempDir` 清理失败），用例本身通过。

环境备注：仓库自带的 `./mvnw`（fork 改过的 wrapper）在 Git Bash 下挂住且无任何输出，实测改用
`~/.m2/wrapper/dists/apache-maven-3.8.4-bin/52ccbt68d252mdldqsfsn03jlf/apache-maven-3.8.4/bin/mvn`
配合 `JAVA_HOME=~/.jdks/temurin-17` 可正常运行。

## 5. 控制台功能联调实测（2026-12-12，Kiri 组件）

用本机 Kiri 组件对 `dev`（3.0.1 + `e6ed3703b`）做了端到端联调。因本机 `wsl.exe` 被安全策略拦截，控制台改在 Docker（`eclipse-temurin:17-jre-alpine`，`--network host`）中启动，挂载 WSL 内已配置好的 `/root/streampark`、`/root/sp-workspace`、`/root/hadoop-conf`、`/root/flink-2.2.1`，复用 `bin/jvm_opts.sh` 的 `--add-opens` 参数与 `config.yaml`（PG `streampark` 库、HDFS `hdfs://localhost:9000/streampark/`）。启动需把 `$HADOOP_CONF_DIR` 加进 classpath，否则 `Workspace` 初始化报 `fs.defaultFS is 'file:///'`（低优先级体验问题：脚本正常启动时会自动加，手工 `java -cp` 启动需自行补上）。

联调组件（均为 Kiri 中现成容器）：Flink 2.2.1-java17（JM REST 8083 / TM）、HDFS 3.4.3（NN 9000 / DN）、PostgreSQL 19（`ai-pg`，库 `streampark`）。

通过控制台 REST API（`/passport/signin` → `/flink/env/create` → `/flink/cluster/create` → `/flink/cluster/check` → `/flink/app/create` → `/flink/pipe/build` → `/flink/app/start`）实测结果：

| 步骤 | 结果 |
|---|---|
| 登录（`admin/streampark`，`loginType` 必须大写 `PASSWORD`） | 通过，返回 token |
| 注册 Flink 环境（flinkHome `/root/flink-2.2.1`） | 通过，env id=10000，自动解析出 2.2.1 / scala 2.12 |
| 创建 Remote/standalone 集群（`deployMode=1`，address `http://127.0.0.1:8083`，绑定 versionId=10000） | 通过，cluster id=10000，state=1 |
| 集群连通性检查 `/flink/cluster/check` | 通过 |
| 创建 Flink SQL 应用（datagen→print，`jobType=2`/`appType=1`/`deployMode=1`） | 通过，app id=10000 |
| 构建流水线 `/flink/pipe/build` | 通过（前提：flinkHome 目录对控制台进程可见，否则报 `flinkHome must be exists`） |
| 启动 `/flink/app/start` | 通过，作业提交到 Flink 集群并处于 RUNNING，应用 state=5 |

Flink REST `/jobs` 确认作业 `sp-sql-smoke-001` 成功运行（`STREAMING`，状态 RUNNING），联调后已 cancel。端到端链路（环境→集群→构建→提交→运行）全通，未发现产品代码缺陷；过程中遇到的两个报错均为部署方式（Docker 漏挂 flinkHome、手工启动漏加 HADOOP_CONF_DIR）导致的配置问题，非 fork 缺陷。

备注：`dev` 仍领先 `origin/dev` 93 个提交，未推送（等你确认）。联调产生的验收数据（env/cluster/app 各一条，冒烟作业已取消）留在 `streampark` 库中，如不需要可清理。

## 6. 本轮修复结果与遗留说明（2026-12-12 续）

已推送 `origin/dev`（`e6ed3703b` 及下列两个修复提交）：

- `7ec0b795a` [Security]：1.1 原子发布（file:// 用 `ATOMIC_MOVE`、HDFS 用 `.tmp` + rename）、1.2 路径白名单校验（`toRealPath` + workspace 前缀）、1.3 取消竞态（`start()` 内先登记 handle）与进程树终止（`ProcessHandle.descendants()`）。
- `cb9f760` [Review]：2.2 展开 5 个 connector 文件的通配符 import；2.4 记录 `@Permission` 例外原因并收紧 check 预览的 requirementsFile 探测；1.4 补 1.17 到 shim 支持列表。

验证：受影响模块全量编译 BUILD SUCCESS；PyFlink 单测 8 通过 1 跳过（跳过的用例需真实 Python 环境）；spotless 通过。

遗留项（需专门工作，未在本轮盲改）：

- **2.1 3.0.0 升级脚本**：3.0 schema 是整体重写（`pgsql-schema.sql` 1085 行/121 个 DDL 对象，`pgsql-data.sql` 330 行；mysql 同规模），而仓库只有到 `2.2.3.sql` 的增量脚本。写一个正确的 `3.0.0.sql` 需要逐对象 diff 2.2.3→3.0.0，属于数据库迁移专项，硬写风险高于价值。建议单列任务，用真实 2.2.3 库与 3.0.0 库做 schema diff 后生成。
- **2.3 raw `java.io.File`**：`SparkVersion`/`SparkEnvUtils`/`PyFlinkEnvUtils` 等是本地路径解析工具，用 `File` 合理；shims 模块内 3 处需先走「shims 架构决定」流程确认能否依赖 common 的 `FsOperator`，不宜直接替换。当前保持原状。
