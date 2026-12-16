# StreamPark 3.0.2-SNAPSHOT 需求与进度

## 2026-12-16（Linux 验收，更新此前阻塞记录）

- Kiri PostgreSQL 17.12、18.7：各完成建表（35 张）、数据初始化、租约升级脚本连跑两次、Console 双格式登录、分页、Maven 无产物/成功/编译失败/修复重试。固定 Maven 子进程使用 Temurin 17。每库双 JVM：持有者退出，306 秒后另一实例重提，约 312 秒完成，活动租约归零。构建中的重复请求被拒绝但返回 HTTP 500 / 业务码 501，待调整。
- Linux Console → Flink 2.2.1 YARN Application（deployMode=4）：测试作业 sp302ye17aeab（100001），通过 Console 上传、发布、启动；RM application_1797348585955_0006，JobID bd43210024643ab357e9b322415a9b6f，两个顶点均 RUNNING；Console 取消后 RM FINISHED / KILLED。仅验证运行与取消，不含恢复。
- 条件：首次 HDFS 上传把 uploads/1 写成文件，保留为 1.first-upload-100001 后创建目录再发布。ApplicationBuildPipelineUtils.checkOrElseUploadJar 在目标 JAR 不存在时先调用 mkdirs，避免跳过同名普通文件冲突检查。JDK 17 离线运行 ApplicationBuildPipelineUtilsTest，临时本地文件系统 3/3 通过（缺目录、已有目录保留其他文件、同名文件报错且不覆盖）；新包仍需在 Linux HDFS 复测。失败回调另报 Shiro UnavailableSecurityManagerException。客户端读取默认 /streampark 而非自定义工作区，临时复制 lib、plugins 到 /streampark/flink/flink 并创建 /streampark/jars，故非干净环境通过。测试 Flink 目录同步夹带 streampark.jwt.key，HDFS 副本权限已改 600；需排除敏感文件、评估轮换并用干净发行目录复测。
- Hadoop 3.4.3：独立单容器、双 NameNode、单 JournalNode 和单 DataNode，逻辑地址 hdfs://spx；haadmin -failover a b 后确认主备互换，切换前后分别写文件并回读比对成功。容器已回收。未验多节点容灾、自动切换、RM HA 或 Console 长连接跨切换。
- Kerberos 未验收：KDC 镜像已到位，隔离测试域初始化被终端策略阻止；Hadoop KDiag 确认现有集群使用 simple。需在获准的隔离安全集群实测认证、HDFS 读写和 YARN 提交。

基线：dev @ 8490fb2be，分支 3.0.2。维护规则：需求变更、实现、验证和阻塞当轮更新；候选版本不等于已验证支持。未完成 P0 前不可升级生产。

|编号|需求与验收条件|状态|
|---|---|---|
|V01|父 POM、前端 v1/v2 版本一致|已完成|
|P0-01|PyFlink 发布时保留旧包直到切换；注入上传、切换失败，旧包可用；支持历史版本回滚|已完成（本地验证；真实 HDFS 待验）|
|P0-02|测试失败阻断发布；隔离 Workspace 初始化，保留生产校验，共享 JVM 回归|已完成（代码+定向回归）|
|P0-03|Flyway 分库管理 2.2.3 → 3.0.0 → 3.0.1 → 3.0.2；新建与存量升级比对表、序列、索引、菜单、用户作业及回滚恢复|暂缓（用户决策 2026-12-15）|
|P1-01|HTTP Connector 2xx 成功码改造（2xx 默认成功、可配成功码、回调异常不重复发送）|已下线：上游 #4432 已删除全部 connector 模块，本 fork 跟随上游删除孤儿 connector 源码（用户决策 2026-12-15 路线 A），该能力在 3.0.x 不再存在|
|P1-02|PG 17/18 主库，19 独测；MySQL 8.4 兼容，H2 仅开发。区分驱动与服务端，更新部署指南|PG19/MySQL8.4 schema 已验证；PG 17.12/18.7 初始化、登录、分页、构建及 SQL 租约测试通过|
|P1-03|分批验证 pgJDBC 42.7.x、MySQL 测试驱动 8.4.x、MyBatis-Plus 3.5.x；Shiro 2 或 Spring Security 回归团队权限；Boot BOM 统一 HikariCP、Jackson、SLF4J/Logback，定期及发布依赖检查|HikariCP 4.0.3、SLF4J 1.7.36、Logback 1.2.12、Guava 33.4.8-jre 已落到 POM 并全量回归 + 真机冒烟通过；pgJDBC 42.7.14 / MySQL 8.4.0 已实测；Shiro 2 鉴权模型按用户决策（路线 B）本轮不评估；MyBatis-Plus 仍为 3.5.3.1（已是 3.5.x），升级需单独回归 mapper 行为|
|P1-04|JDK 17 主线，21 验证；Flink 1.20/2.2 重点，其他 shim 兼容；Spark 3.5/Scala 2.12 与 Spark 4/2.13 分开验证构建、提交、停止、恢复；核对类加载|构建验证已完成（JDK17/JDK21 全绿、Spark 4/2.13 分离构建通过、发行包含 1.18~2.3 全部 shim）；引擎侧作业提交/停止/恢复未验|
|P2-01|Hadoop 3.4、Guava 33 候选；核对 HBase 可选化、Protobuf 传递依赖，验证 HDFS/YARN|真实 HDFS 3.4.3 发布/回滚 6 项校验通过（并修复 copyHdfs 缺陷）；Hadoop 3.4.3、Guava 33 仅编译级候选验证；YARN 未验|
|P2-02|PyFlink 构建进程隔离、依赖锁、归档版本管理；取消、重启、恢复测试|已完成（隔离、依赖锁、原子发布、归档版本与回滚快照，15 项新测试通过）|
|P2-03|维持模块化单体和单活，监测提交延迟、失败率、构建队列、连接池；演练故障恢复，不强制增加 Redis/Kafka/注册中心，Doris/ES 按需分析|已完成（进程内指标 + 定时写日志，4 项单测通过，真机日志可见连接池指标；恢复演练见 docs/OPERATIONS-3.0.2.md）|

## 2026-12-14（第二轮：全量回归通过、JDK 21 与候选依赖验证、Spark 4 / Scala 2.13 分离构建）

- **全量回归**：JDK 17 + Maven 3.8.4，`mvn -Pshaded install`（未跳过测试，Spotless、Checkstyle、RAT 全部开启）BUILD SUCCESS，33 个模块全部成功。common 147 项（1 跳过）、console 118 项（5 跳过），其余模块用例全通过，无失败项。
- **Windows 用例兼容**：修复 4 个只在 Linux 主机成立的用例（`CommandUtilsTest` 用 `echo`、`PathUtilsTest` 建符号链接、`MavenToolTest` 未关闭 jar、`FlinkShimsProxyTest` 把 URL 路径当路径解析），Windows 上全量构建不再失败。
- **P1-04 JDK 21 验证**：同一 reactor 在 JDK 21（`D:\code\tools\jdk-21.0.2`）下 BUILD SUCCESS，21 线可作为次要验证线。
- **P1-03 候选依赖编译验证**（只覆盖属性、不改仓库版本）：HikariCP 4.0.3 + SLF4J 1.7.36 + Logback 1.2.12、Guava 33.4.8-jre、Hadoop 3.4.3，三项均为 33 模块 BUILD SUCCESS。
- **P1-04 Spark 4 / Scala 2.13 分离验证**：把 Spark 模块的依赖坐标从写死的 `_2.12` 改为 `_${scala.binary.version}`，默认构建不变；随后以 `-Dspark.version=4.1.4 -Dscala.version=2.13.16 -Dscala.binary.version=2.13` 只构建 Spark 模块，BUILD SUCCESS。整仓切 2.13 会让 Flink 1.18 shims 无法解析（Flink 1.x 无 Scala 2.13 产物），因此 Spark 4 只能单独构建验证。
- **P1-02 数据库复核**：PostgreSQL 16.16（`postgres:16-alpine`）执行 schema + data 成功，校验 1/97/124；pgJDBC 42.7.14 直连该实例成功。MySQL 侧 `mysql-connector-j:8.4.0` 直连服务端 8.4.13 成功，校验 1/97/124。PG 17/18 仍未验证：Docker Hub 不可达，本机只有 postgres:19 与 postgres:16-alpine 镜像。
- **提交与推送**：本轮共 7 个提交（PyFlink 隔离与依赖锁、控制台指标与锁发布、HDFS 复制缺陷修复、Windows 用例兼容、shims 用例兼容、依赖矩阵文档、运维与恢复演练文档），已推送到 `origin/3.0.2`。

## 2026-12-14（续做：P2-02/P2-03 落地、P2-01 HDFS 真实验证、copyHdfs 缺陷修复）

- **环境与构建**：JDK 17（`G:\Apps\jdk-17\jdk-17.0.21.1+2`）、Maven 3.8.4（wrapper 发行版）、本地仓库 `G:\code\streampark\.m2-repo`。Maven Central 直连只有几十 kB/s，改用阿里云镜像（仅本次会话的 settings 文件，未改动用户 `settings.xml`）。全量后端构建 33 模块 BUILD SUCCESS；前端用仓库内 node v20.19.0 + pnpm 10.33.0 离线重建成功。
- **P2-02 PyFlink 构建隔离与依赖锁**（代码 + 单测）：
  - 新增 `PyFlinkProcessRunner`：构建子进程使用隔离环境（独立 HOME、PIP_CACHE_DIR、`PYTHONNOUSERSITE=1`，剔除 `PYTHONHOME/PYTHONPATH/VIRTUAL_ENV`），取消时终止整棵进程树，超时同样终止；pip 安装补 `--disable-pip-version-check --no-input`。
  - 新增 `VenvDependencyLock`：构建结束执行 `pip freeze --all` 生成 `requirements.lock`，写入构建目录，并随归档一起发布到本地/HDFS 工作区。
  - 新增 `VenvArchivePublisher`：本地归档的原子替换、历史快照与保留期清理，从 console 管理器中抽出以便单测。
  - 取消/重启/恢复测试：取消后无归档产出、取消后重建成功、发布失败时旧归档保持可用（`PyFlinkProcessRunnerTest` 5 项、`PyFlinkEnvBuilderTest` 3 项、`VenvDependencyLockTest` 4 项、`VenvArchivePublisherTest` 3 项，共 15 项通过；venv 构建用本机 Python 3.13 实跑）。
- **P2-03 运行监测**（代码 + 单测）：新增 `ConsoleMetrics`（提交延迟、成功/失败计数、venv 构建队列与耗时、连接池 gauge）与 `MetricsReportTask`（定时把指标写入日志，不引入 Redis/Kafka/注册中心）；`FlinkApplicationActionServiceImpl.start` 与 `PyFlinkVenvBuildManager` 接入埋点。`ConsoleMetricsTest` 4 项通过。
- **P2-01 HDFS 真实验证**（补上一轮未验项）：
  - 在 `sp-console` 容器（host 网络，与 console 部署同网络）内用项目自身 `HdfsUtils` 对真实 HDFS 3.4.3 执行「上传 → 原子替换 → 历史快照 → 二次发布 → 回滚」，六项校验全部通过。
  - **缺陷修复**：`HdfsUtils.copyHdfs` 先对目标路径调用 `getFileStatus`，目标不存在时必然抛 `FileNotFoundException`，导致 console 在 HDFS 上的历史包快照（回滚依赖）总是失败并被 best-effort 静默吞掉。改为先判断存在性，并抽出 `resolveCopyTarget` 供单测（`HdfsCopyTargetTest` 3 项通过）。
  - 环境说明：Windows 宿主机上的 HDFS 客户端写入失败是网络原因（datanode 数据端口 9866 未发布到宿主机，宿主机客户端建不了数据管道），不是代码问题；容器内（host 网络）写入正常。
- **P1-03 依赖矩阵**：新增 `docs/DEPENDENCY-3.0.2.md`，登记仓库锁定版本与 Boot 2.7.11 BOM 的偏差（HikariCP 3.4.5 vs 4.0.3、SLF4J 1.7.32 vs 1.7.36、Logback 1.2.11 vs 1.2.12 等）及候选验证方式。
- **Windows 测试可移植性**：三个既有用例只在 Linux 主机成立，导致 Windows 上全量构建失败——`CommandUtilsTest` 执行 `echo`（Windows 上是命令行内建命令）、`PathUtilsTest` 创建符号链接（Windows 需要提权）、`MavenToolTest` 未关闭被检查的 jar 导致输出目录删不掉。已改为跨平台写法，符号链接用例在无权限时跳过。
- **未完成 / 阻塞**：
  - P1-01（HTTP 2xx 改造验证）仍阻塞于 connector sink 模块，等待 A/B 决策：删除孤儿连接器源码跟随上游，或把 StreamingContext 迁移到 V2 API 重建 flink-core 链。
  - P0-03 仍按用户决策暂缓。
  - PG 17/18 主库验证未做：本机 Docker Hub 不可达，只有 postgres:19 与 postgres:16-alpine 镜像，无法拉取 17/18。
  - 候选依赖是否落到 POM，取决于用户对 P1-03 升级范围的决策。

## 2026-12-15（P0-02 状态核对 + MySQL 驱动升级）

- **P0-02 状态核对**：代码已齐（docker-push 工作流 `-Dmaven.test.failure.ignore=false`；SpringConfigurationInitializer 的 publishOverrides/verifyInitializedFrom 分离；logback-test.xml 隔离），定向回归通过，状态由待办改为已完成。
- **P1-03 MySQL 驱动升级**：`mysql-connector-java:8.0.27`（groupId mysql）→ `com.mysql:mysql-connector-j:8.4.0`，父 POM dependencyManagement 与 console-service 引用同步更新；代码用 `com.mysql.cj.jdbc.Driver`，新 artifact 保留该类。
  - 编译验证：JDK 17 定向 package 成功，common 14 项（13 通过/1 跳过）、console 3 项通过，未忽略失败。
  - **真实连接验证**：用 8.4.0 驱动经 JDBC 连 kiri `ai-mysql`（服务端 8.4.13），驱动版本 `mysql-connector-j-8.4.0`，查得 t_user=1/t_menu=97，与 CLI 一致。确认驱动与服务端均 8.4 兼容。
- **P1-02 / 文档**：更新状态与部署指南残留的旧 PG 驱动版本号（42.5.1 → 42.7.14）。
- **提交后缀规则**：改为当前会话实际模型的详细名；已强推改写前两个提交为 `[Hy4 flash]`。

## 2026-12-15（P0-01 历史版本回滚）

- **connector sink 编译与 P1-01 已标记阻塞**（用户确认），不再投入；等待 A/B 专项决策。
- **P0-01 历史回滚完成**：新增 `VenvArchiveVersions`（common），历史归档命名 `venv-{buildId}.zip`、按 buildId 保留最近 3 个，live `venv.zip` 与无关文件永不清理。`publish` 在原子切换前把旧包快照为历史版本（file:// 与 HDFS 均覆盖），切换后清理超限历史；快照/清理均为 best-effort，失败只记日志不影响发布。
- **验证**：JDK 17 + Maven 3.8.4 定向 package 成功、未忽略失败。common 14 项（13 通过/1 跳过），其中 VenvArchiveVersionsTest 4 项全过；console 3 项全过。真实 HDFS 发布/回滚未验（kiri 容器 CLI 问题）。
- 回滚使用方式：将目标历史 `venv-{id}.zip` 恢复为 `venv.zip` 即可（当前无自动回滚 API，需在控制台 workspace 手工替换；自动化入口列为后续增强）。
- 本地提交 `95904bcfe [Feature] Add PyFlink venv archive versioning and rollback snapshots [Hunyuan]`。**推送仍阻塞**：代理 7877 关闭、直连连接被重置；待代理恢复后 `git push origin 3.0.2`（届时共 2 个本地提交待推：1320542be、95904bcfe）。

## 2026-12-15（connector POM 补全）

- **POM 补全（主体完成）**：从 `16f5fdc0d^` 恢复 15 个 connector POM（含 elasticsearch 3 个子模块），新增 redis 模块声明；统一 parent 为 `${revision}`、去掉 streampark artifact 的 `_${scala.binary.version}` 后缀、移除 flink-scala/streaming-scala/table-api-scala-bridge 依赖、补 flink-streaming-java。`streampark-flink/pom.xml` 恢复 connector profile。全部 16 个 POM 通过 XML 校验。
- **迁移丢失类恢复**：从 `2322bd5b0`/`e770d2e8e` 恢复 13 个被 Scala→Java 迁移误删的 Java 类（FailoverStorageType、RunningFunction、SQLQueryFunction、SQLResultFunction、TransformFunction、HBaseQuery/QueryFunction/ResultFunction、HttpConfigOption、InfluxField/TagFunction、MongoQuery/ResultFunction）及 common 的 Semantic 枚举。
- **已验证**：`connector-base` 模块独立编译 BUILD SUCCESS（JDK 17 + -Pshaded,connector，联网补 objenesis 依赖）。
- **阻塞（未解决）**：含 sink 的模块（http/clickhouse/jdbc/kafka/...）源码 import `org.apache.streampark.flink.core.scala.StreamingContext`，该类属被 #4432 从 reactor 移除的 `streampark-flink-core` 模块。尝试恢复 flink-core 时发现其依赖链延伸到 shims-base/shims-base-v2/各版本 shim 的 Context/Initializer 类，类名体系在 Java 迁移中不一致（旧名 vs V2 名），完整修复等价于重建 dev framework。已回退该尝试，flink-core 保持原状。**下一步需专项决策**：A) 跟随上游彻底删除这些孤儿 connector 源码；B) 系统性迁移 StreamingContext 到 V2 API 后重建 flink-core 链。
- **P1-01 HTTP 改造已写入代码**（HttpSuccessCodes + HttpWriterTask 2xx 判断 + ThresholdConf.getProperty + 单测），代码层面完成，但因上述阻塞暂时无法在 http 模块编译验证；HttpSuccessCodes 逻辑此前已用 JDK 17 独立验证 1004 项判断通过。
- **真实数据库验证（kiri，已完成）**：
  - PostgreSQL 19（`ai-pg`，用户 dolphinscheduler，隔离库 sp302_test）：`pgsql-schema.sql` + `pgsql-data.sql` 全部执行成功，ON_ERROR_STOP=1 无报错；校验 t_user=1 / t_menu=97 / t_role_menu=124，与文档一致。
  - MySQL 8.4.13（`ai-mysql`，root/root123456）：脚本内置 `use streampark`，schema+data 执行成功，校验 1/97/124 一致。确认双库初始化脚本在目标服务端版本可用（pgJDBC 42.7.14 由编译验证，未在此步走 JDBC 连接）。
  - HDFS 3.4.3（`hdfs-namenode`/`hdfs-datanode`）：宿主机 9000 端口可达、NameNode 进程在跑，但容器内 hadoop CLI 报 `No FileSystem for scheme "H"`（容器 shell/CONF_DIR 问题），PyFlink venv 原子发布的真实 HDFS 验证未完成。
  - Flink 2.2.1（`flink-jobmanager`:8083 / taskmanager）：容器在用，未做新作业提交（受 connector 阻塞与额度限制）。
- 提交已本地完成：`1320542be [Build] Restore connector POMs and migrate-lost classes, verify PG/MySQL schemas [Hunyuan]`（101 文件）。**推送阻塞**：本机代理 127.0.0.1:7877 当前未运行（系统 ProxyEnable=0，端口拒绝），直连 github.com:443 超时。待代理恢复后执行 `git push origin 3.0.2`。
- **阻塞标记（用户确认 2026-12-15）**：connector sink 模块编译（P1-01 连带）标记为阻塞，不继续投入；等待 A/B 专项决策。本阶段转向不依赖 connector 的需求。

## 2026-12-15

- **用户决策**：P0-03 数据库迁移暂缓；真实 PG/MySQL/HDFS/Flink 用本机 kiri 已安装组件验证；connector 补全 POM 恢复为可编译模块。

- **方向纠正（connector）**：上游提交 `16f5fdc0d`（#4432）已从 Maven 移除全部 `streampark-flink-connector` 模块定义。本仓库中的 connector Java 源码是 fork 的 Scala→Java 迁移（`2322bd5b0`，脚本 `tools/migrate_connector_phase6.py`）生成但没有配套 POM 的孤儿代码，不被任何模块编译。故撤销 P1-01 对 `ThresholdConf`/`HttpWriterTask`/新增 `HttpSuccessCodes` 的改动（改动不会生效）；注释掉 `streampark-flink/pom.xml` 中指向已删除 POM 的失效 `connector` profile。待决策：删掉孤儿源码跟随上游，或补全 POM 真正恢复模块。
- 提交规范更新：功能改完后提交并推送 GitHub，commit 后缀带模型名称。详见全局记忆。
- 最终回归：JDK 17 + Maven 3.8.4 离线 package 成功、未忽略失败。common 10 项（9 通过/1 跳过），console 3 项全通过，BUILD SUCCESS。已校验 XML 合法、git diff --check 干净、无孤儿代码残留引用。未跑全量构建、前端、Docker 发布、真实 PG/MySQL/HDFS 及引擎矩阵。
- 注：下文 12-14 的 HTTP 2xx 改造条目已随 P1-01 撤销，仅作历史留存。

## 2026-12-14

- P0-01：独立暂存文件 + DistributedFileSystem 原子覆盖，保留原 venv.zip 路径，非 HDFS 拒绝降级。普通 rename 返回 false 现抛异常。离线 -Pshaded -pl streampark-common -am package 通过，PyFlink 7 通过、1 跳过；真实集群和历史回滚尚未验收。
- P0-02：docker-push 工作流不再跳过测试；将配置发布与 Workspace 校验分开，生产仍校验。配置测试 2 项通过。FlinkClusterServiceTest 首次因 Windows logs 清理失败，新增仅测试使用的 logback-test.xml。
- HdfsReplaceTest 两项通过（模拟覆盖失败及拒绝不支持的文件系统）。HTTP 默认 2xx，http.sink.success-codes=200,204 可覆盖；JDK 17 独立验证默认、指定列表和非法输入 1004 项通过，回调异常不再重复调用失败处理。
- P1-03：控制台 pgJDBC 42.5.1 → 42.7.14，未连接业务库。
- 最终回归：JDK 17、Maven 3.8.4，离线 package 成功，未忽略失败。common 9 通过、1 跳过，console 3 通过，Windows logs 清理错误未重现。未跑全量、Docker 发布、前端、真实 PG/MySQL、HDFS 和引擎矩阵。

```shell
mvn -o -B -Pshaded -pl streampark-console/streampark-console-service -am package '-Dtest=HdfsReplaceTest,PyFlink*Test,SpringConfigurationInitializerTest,FlinkClusterServiceTest' -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=false -Dlogging.level.root=WARN
```
- P0-03：上游无匹配 2.2.3 标签，a542f8ac3 引入的升级脚本不能替代完整历史库基线。禁止对存量库直接执行初始化脚本。
- P1-01：connector profile 缺聚合 POM，Git 未跟踪 HttpConfigOption；默认构建不含此模块，独立测试不代表连接器集成通过。

- 从干净 dev 创建本地分支。使用定向测试和本地缓存，不自动迁移业务库。历史报告见 ../REVIEW-3.0.1.md，旧结果不计作本版验收。

## 2026-12-14（第三轮：3.0.2 发行包构建、控制台真机冒烟与启动横幅缺陷修复）

- **发行包**：`mvn -Pshaded,webapp,dist -DskipTests clean install` 构建成功，产出 `dist/apache-streampark-3.0.2-SNAPSHOT-bin.tar.gz`（533 MB）。包内含 `streampark-console-service-3.0.2-SNAPSHOT.jar` 与 `lib/`（Flink 1.20.1、Spark 3.5.4/Scala 2.12.18、Flink shims 1.18~2.3、HikariCP 3.4.5、pgJDBC 42.7.14、Shiro 1.10.0）。MySQL 驱动按 Apache 许可约定不随包分发，需自行放入 `lib/`，控制台启动时会明确报错提示。
- **控制台真机冒烟**（JDK 17 + 本机容器）：
  - 用发行包内 `script/schema/mysql-schema.sql` + `script/data/mysql-data.sql` 在 `ai-mysql`（服务端 8.4.13）建隔离库 `streampark302`，34 张表导入成功。
  - 启动：`bin/jvm_opts.sh` 已带 JDK 17 需要的 `--add-opens java.base/jdk.internal.loader=ALL-UNNAMED`；`HADOOP_CONF_DIR` 指向 `fs.defaultFS=hdfs://localhost:9000` 的客户端配置；控制台在 10002 端口启动成功（Hikari 连接池、Quartz、Undertow 均正常）。
  - 接口验证：`GET /` 返回前端首页（200，标题 Apache StreamPark）；`POST /passport/signin`（admin/streampark，`loginType=PASSWORD`）签发 JWT；带 token 的 `POST /user/list` 正常返回用户数据，鉴权与数据库链路打通。
  - P2-03 指标在真机日志可见：`Console metrics: {db.pool.active=0, db.pool.idle=10, db.pool.total=10, db.pool.waiting=0}`。
- **缺陷修复（启动横幅）**：`StartedUpRunner` 把版本号写死为 `3.0.0`，端口取的是系统属性 `server.port`（与 `conf/config.yaml` 的实际端口不一致，3.0.2 发行包启动时仍打印 3.0.0 和默认端口 10000）。改为版本取 jar manifest 的 `Implementation-Version`（shell 脚本 `bin/streampark.sh` 从 `streampark-console-service-*.jar` 文件名推导），端口优先从 Spring Environment 读取 `server.port`，系统属性只作兜底；新增 `StartedUpRunnerTest` 5 项。
- **打包注意**：`-Pwebapp` 会把前端 `dist` 复制进 `streampark-console/streampark-console-service/src/main/resources/static`（该目录被 .gitignore 覆盖，但 apache-rat 会扫描），出包后需 `mvn -pl streampark-console/streampark-console-service clean` 再做常规构建，否则 RAT 报「Too many files with unapproved license」。

## 2026-12-14（第四轮：按用户决策删除孤儿 connector 模块）

- **用户决策**：P1-01 的 connector 路线选 **A（跟随上游删除孤儿连接器源码）**；P1-03 的依赖升级范围选 **B（升级非鉴权类依赖并重跑全量构建）**。
- **P1-01 下线**：删除 `streampark-flink/streampark-flink-connector` 整棵孤儿源码树（12 个模块、105 个受版本控制的文件，含 base/http/clickhouse/doris/hbase/elasticsearch/influx/jdbc/kafka/mongo/redis），移除 `streampark-flink/pom.xml` 中指向该目录的 `connector` profile，并清理根 POM 中只服务于这些模块的属性 `flink.connector.version`、`flink.elasticserch.connector.version`。
  - 这些模块在 fork 里是 Scala→Java 迁移生成的孤儿代码：`connector-base` 能单独编译，但 14 个 sink/source 类 import 了上游已从 reactor 移除的 `streampark-flink-core` 的 `StreamingContext`，默认构建不含它们，永远不参与编译与出包。
  - 后果：HTTP Connector 的 2xx 成功码语义随模块一并下线，3.0.x 不再提供该能力；需要时必须重新引入 connector 模块（等价于重做 V2 API 迁移），不能只改一行判定。

## 2026-12-14（第五轮：P1-03 非鉴权类依赖升级落地）

- **P1-03 升级**：按用户决策（路线 B），把已验证的非鉴权类候选落到根 POM：HikariCP 3.4.5 → 4.0.3、SLF4J 1.7.32 → 1.7.36、Logback 1.2.11 → 1.2.12、Guava 30.0-jre → 33.4.8-jre。Hadoop 3.4.3、MyBatis-Plus 较新小版本、Shiro 2 未落地，分别需要 HDFS 回归、mapper 回归或鉴权模型专项决策。
- **全量回归**：JDK 17 + Maven 3.8.4，`mvn -Pshaded install`（测试、Spotless、Checkstyle、RAT 全开）BUILD SUCCESS，33 模块，console 123 项用例 0 失败（5 跳过）。
- **出包**：`mvn -Pshaded,webapp,dist -DskipTests clean install` 成功，产出 `dist/apache-streampark-3.0.2-SNAPSHOT-bin.tar.gz`（533 MB）。核对包内 `lib/` 只有单一版本：guava-33.4.8-jre、HikariCP-4.0.3、slf4j-api-1.7.36、logback-classic-1.2.12。
- **真机冒烟**（新包 + MySQL 8.4.13）：控制台启动成功，横幅打印 `Version: 3.0.2-SNAPSHOT`、`Local: http://localhost:10002`；HikariCP 4.0.3 连接池正常（指标 `db.pool.total=10`）；首页 200，`POST /passport/signin` 签发 token，带 token 的 `POST /user/list` 返回用户数据。
- **出包坑位（重要）**：装配目录 `streampark-console-service/target/apache-streampark-3.0.2-SNAPSHOT-bin` 不会被自动清空，不带 `clean` 重新出包时上一版的依赖 jar 会残留在 `lib/` 并被打进发行包，出现同包多版本（本次实测到 guava 30 与 33、HikariCP 3 与 4 同时存在）。**出包必须带 `clean`**，出包后核对 `lib/` 每个依赖只有一个版本。
- **验证**：删除后默认 reactor 仍为 33 个模块，JDK 17 + Maven 3.8.4 的 `mvn -Pshaded install`（测试、Spotless、Checkstyle、RAT 全开）BUILD SUCCESS，console 123 项用例 0 失败（5 跳过）。

## 2026-12-14（第六轮：出包启动缺陷修复 + P1-04 作业链路验证）

- **发现真实出包缺陷（启动失败）**：用 3.0.2 发行包在 Docker + JDK17 起控制台时启动崩溃——`GsonBuilder.setLenient()` 不存在。根因：`streampark-spark-sqlclient` / `streampark-flink-sqlclient` 的 shade 配置 `includes=*:*` 只排除了 slf4j/log4j/jsr305，把 Spark 传递依赖的旧版 Gson（159 类）也打进了 sqlclient jar；该 jar 被复制到控制台 `lib/` 后，classpath 顺序下旧 Gson 遮蔽了 `gson-2.9.1.jar`，Spring Boot 2.7.11 的 `GsonAutoConfiguration` 调用 `setLenient()` 失败。
  - 修复：两个 sqlclient pom 的 shade `artifactSet.excludes` 增加 `com.google.code.gson:gson`。重包后 jar 内 Gson 类归零（159→0）；用修复后的 jar 替换 lib 中对应包，控制台 10002 端口 `Started StreamParkConsoleBootstrap in 8.3s`，登录 API 正常签发 token。
  - 曾尝试一并排除 Jackson 以修 savepoint 的 `SerializedThrowable` 类转换问题，但实测无效（根因是 ChildFirstClassLoader 隔离 + Flink 容器网络，非 Jackson 遮蔽）且会破坏 sqlclient 独立 CLI，已撤销；最终改动只保留 Gson 排除。
- **P1-04 引擎侧作业提交/停止/恢复验证**（Remote 模式，Kiri Flink 2.2.1，控制台 3.0.2 + PG `streampark` 库）：
  - 提交：创建 Flink SQL 应用（datagen→print），create→build→start 全成功，Flink `/jobs` 出现新作业并 RUNNING，应用 state=5。
  - 停止：`/flink/app/cancel` 后作业 CANCELED，应用 state=9。
  - 恢复：再次 start 成功提交新作业并 RUNNING，state=5。基本「提交→停止→恢复」链路通过。
  - savepoint 停止：Remote 模式默认无 `state.savepoints.dir`，需在 cancel 请求显式传 `savepointPath`。传 `hdfs://localhost:9000/streampark/savepoint` 后 Flink JM 容器无法访问宿主机 9000（容器网络），报 `Failed to create savepoint directory`；且解析远端失败响应时触发 `SerializedThrowable` 的 app/ChildFirstClassLoader 双加载类转换错误（次生问题）。Flink REST 直接触发 savepoint 同样因容器网络失败。savepoint 恢复待在容器网络打通（Flink JM 能访问 HDFS）后复验；非 3.0.2 代码缺陷。
  - 过程中 build pipeline 出现非致命 `NoClassDefFoundError: HttpUriRequest`（已下线 connector 的残留引用），不影响 shading 成功与作业提交，属 P1-01 路线 A 的已知副作用。
- **验证环境**：控制台容器 `sp302-console`（3.0.2 发行包，host 网络，10002，挂载 `/root/streampark-302`、`sp-workspace-302`、`hadoop-conf`、`flink-2.2.1`）；复用 PG `streampark` 库已注册的 Flink 环境 id=10000、集群 id=10000。验证作业已 cancel，Flink `/jobs` 均无 RUNNING。

## 2026-12-15：控制台发布与项目构建审查修复

- P1-01、P1-02、P2-01：在更新发布状态前检查历史流水线。Remote、YARN Session / Per-Job 与 Kubernetes Session 只复用类型匹配、状态成功且结果通过的记录，本地 JAR 必须可读且非空。缺失或不匹配时执行真实构建，不再补写成功记录。YARN Application 和 Kubernetes Application 暂不复用远端产物，每次发布重新构建。
- P2-02：构建目录不存在或不可列举时，配置路径查询返回 null。
- P2-03：单实例内串行检查数量并提交任务，达到上限即拒绝，负值不限、零禁用。拒绝重复构建，提交异常时回写失败。多实例共享限额仍需分布式协调。
- JDK 17 控制台定向测试 BuildReuseTest、ProjectAdmissionTest：3 通过，0 失败，0 跳过。未做集群发布、并发压测或全量回归。

### 2026-12-15 多实例项目构建准入（替代单实例限制）

- 各实例使用同一主库、相同 streampark.project.max-build 和同版本。短事务锁定项目表首行，再统计 BUILDING、锁目标行并条件占位，提交后异步构建。锁失败不放行。无需新增中间件。
- 定向用例：独立 H2 数据源竞争最后名额、同项目并发申请。真实 MySQL、PostgreSQL 双实例与共享目录仍待验。异常退出残留 BUILDING 需核实任务停止后处理，不按固定超时释放。YARN/K8s Application 仍重建。

### 2026-12-15 独立构建租约（替代首行锁）

- 升级前停发构建、排空旧任务，在共享主库单次执行 streampark-console/streampark-console-service/src/main/resources/project-build-lease.sql，再统一升级各节点。未初始化时拒绝构建。所有节点需相同并发上限、数据库时区。
- 固定 -1 行串行化准入，实例与批次 UUID 标记所有权，30 秒续约。下一次准入回收数据库时间超过 5 分钟未续约的批次，标记失败，不自动重跑。无租约的旧 BUILDING 需人工核实。旧批次不能覆盖新批次构建状态。
- H2 定向用例涵盖双连接竞争、重复初始化、模拟过期与旧回调。真实 MySQL/PostgreSQL 双实例和网络分区待验；租约不能终止失联的 Maven 子进程，不能代替共享目录隔离。远端镜像及 YARN 仍保守重建。

### Kiri 双进程验证（2026-12-15）
- MySQL 8.4.13、PostgreSQL 19 独立会话 SQL 验证通过。PostgreSQL 隔离库上两套 Spring Boot 测试入口调用 ProjectServiceImpl.build，限额 1：HTTP 202/409，仅一个 BUILDING。终止占位进程，重试 409；将测试心跳回拨 6 分钟后重试 202，所有者已变更。
- JDK 17 初次因 Hadoop 反射初始化失败（500），测试 JVM 开放 java.base 下 jdk.internal.loader、java.net、java.lang 后通过。模拟项目读取和任务排队，未覆盖正式控制器、鉴权、完整打包、自然超时和共享目录。

### Kiri 自然超时回归（2026-12-15）
- 正式入口加 app.home 后仍未完成验收，需继续排查。
- 服务探针：心跳更新=True，终止持有进程后立即重试 409，自然等待 310 秒后重试 202，所有者变化=True。数据库记录年龄及会话时区 -28482.725005|Etc/UTC。未回拨时间。

### 2026-12-15 PostgreSQL 租约时区升级
- PostgreSQL 新装和升级使用 streampark-console/streampark-console-service/src/main/assembly/script/upgrade/pgsql/3.0.2-project-build-lease.sql，替代通用租约脚本。先停发并排空构建；旧表有非协调记录时拒绝转换，不猜测来源时区。其他数据库沿用原脚本。
- Kiri PostgreSQL 19 隔离库：旧表有租约时拒绝迁移，排空后重复执行成功。上海写 UTC 读 0.148 秒，反向 0.171 秒。
- 正式 Bootstrap：未通过，末层异常类型：org.postgresql.util.PSQLException

### 2026-12-15 正式启动 SQL 回归
- Kiri PostgreSQL 19 隔离库复现，失败 SQL（占位符）：`SELECT  id,team_id,job_type,project_id,user_id,job_name,job_id,job_manager_url,version_id,cluster_id,flink_image,k8s_namespace,k8s_rest_exposed_type,k8s_pod_template,k8s_jm_pod_template,k8s_tm_pod_template,ingress_template,default_mode_ingress,k8s_hadoop_integration,state,`release`,build,restart_size,restart_count,option_state,alert_id,args,module,options,hot_params,resolve_order,deploy_mode,dynamic_properties,app_type,tracking,jar,jar_check_sum,main_class,start_time,end_time,duration,cp_max_failure_interval,cp_failure_rate_interval,cp_failure_action,TOTAL_TM,HADOOP_USER,total_slot,available_s`。
- 正式启动尚未通过，不能据此确认登录、构建及多实例验收。

### 2026-12-15 正式入口配置对照
- 更正：之前仅覆盖 Spring JDBC 连接，测试 YAML 仍保留 h2，导致 PostgreSQL 查询使用 MySQL 的 `release` 反引号；非 LIMIT 错误。重新按行设置 YAML 的 dialect、URL、用户名，独立账号密码由环境注入，取消命令行方言覆盖。
- Kiri PostgreSQL 19 正式入口匿名资源请求：未收到 HTTP 响应。登录、完整项目打包、跨节点共享及引擎恢复仍待验。

### 2026-12-15 工作目录回归
- 正式入口使用隔离 PostgreSQL 库，纠正方言后确认下一处阻塞为 HDFS 与 file:/// 不一致。仅调整隔离配置尝试本地工作目录，未改生产默认值。
- 匿名资源请求：未通过，末层异常： org.apache.streampark.common.configuration.ConfigException: Option 'streampark.workspace.remote' must use the hdfs scheme: file:///G:/code/streampark/streampark-console/streampark。未验收登录、打包和真实 HDFS。

### 2026-12-15 Kiri HDFS 正式入口回归
- Kiri NameNode 发布的 RPC 地址 hdfs://127.0.0.1:9000，测试目录单独使用 /tmp 下随机子目录。
- 正式入口使用 PostgreSQL 隔离库、独立 core-site.xml 和带 authority 的 HDFS URI，未改生产默认值。
- 匿名资源请求：未通过，末层异常：2026-12-15 21:44:05 | [1;31mERROR[0;39m | [1;33mmain[0;39m | [1;32morg.springframework.boot.SpringApplication[0;39m:852] Application run failed。未验收登录、打包和引擎恢复。

### 2026-12-15 新装数据库与正式入口
- 新装库：将构建租约表及协调行 -1 纳入三种初始化脚本，PostgreSQL 使用带时区心跳。已有库仍按升级脚本执行。
- Kiri MySQL 8 测试副本移除建库和选库语句后在随机空库执行，确认固定行唯一。
- H2 内存库按 MySQL 模式执行完整 schema，确认固定行唯一。
- 定位前次 EnvInitializer.uploadClientJar 异常：临时 app.home/client 为空。此次使用已有真实编译产物，不禁用发行目录校验。
- PostgreSQL 19 仅执行发行 schema 与 data，确认协调行唯一、heartbeat 为 timestamptz。
- 正式入口隔离回归：org.apache.streampark.common.configuration.ConfigException: Missing key=value for group --spring.sql.init.mode=never。未验收登录、项目打包、跨实例产物共享与引擎恢复。

### 2026-12-15 QuickStart 参数隔离
- QuickStartRunner 仅将 --quickstart 和其后键值成对交给原解析器，不再误解析 Spring 属性。新增纯 Boot、混合参数和缺值回归；项目准入、产物复用、Shiro 配置定向测试通过。
- Kiri PostgreSQL 19 和 HDFS 下，正式入口携带 --spring.sql.init.mode=never：启动后 15 秒匿名 POST /resource/page HTTP 401。登录、真实项目打包和引擎恢复仍待验。

### 2026-12-15 Kiri Flink 原生引擎验收

- 仅在空闲集群使用内置有状态样例，单并行度，独立作业 ID。恢复需同时满足运行状态与 REST 恢复来源一致，不代表 Console 提交流程已通过。
- flink120-jm：Flink 1.20.1；独立样例 RUNNING；stop 生成保存点；待验：停止未确认；测试作业状态 FINISHED；保存点 file:/tmp/sp302_f485c2c0d530_flink120-jm/savepoints/savepoint-977292-fdf8af843208
- flink-jobmanager：Flink 2.2.1；独立样例 RUNNING；待验：WARNING: Unknown module: jdk.compiler specified to --add-exports WARNING: Unknown module: jdk.compiler specified to --add-exports WARNING: Unknown module: jdk.compiler specified to --add-exports；测试作业状态 CANCELED

### 2026-12-15 保存点复测
- 1.20 复用前次已完成的保存点；2.2 调用 REST stop，等待异步操作与作业终态。仅验原生引擎，不等于 Console 作业链路。
- flink120-jm：Flink 1.20.1；保存点 file:/tmp/sp302_f485c2c0d530_flink120-jm/savepoints/savepoint-977292-fdf8af843208；恢复通过：所有顶点 RUNNING，is_savepoint=true，external_path 与保存点一致；测试作业 CANCELED
- flink-jobmanager：Flink 2.2.1；待验：Kb2luVGFza3QAIkZvcmtKb2luRXhlY3V0b3JDb25maWd1cmF0b3Iuc2NhbGFxAH4AhXBwc3EAfgAPAv////9wcQB+AIdwcQB+AIhxAH4AS3EAfgBMc3EAfgAPAv////9wcQB+AIpwcQB+AItxAH4AS3EAfgBMc3EAfgAPAv////9wcQB+AI1wcQB+AI5xAH4AS3EAfgBMc3EAfgAPAv////9wcQB+AI1wcQB+AJBxAH4AS3EAfgBMc3EAfgAPAv////9wcQB+AJJwcQB+AINxAH4AS3EAfgBMcQB+AJR4'}}；测试作业 CANCELED

### 2026-12-15 Kiri 余项实测
- PostgreSQL 17：Kiri 本地没有对应 PostgreSQL 镜像，未拉取外部镜像，未验收。
- PostgreSQL 18：Kiri 本地没有对应 PostgreSQL 镜像，未拉取外部镜像，未验收。
- Flink 2.2.1 原生：stop Caused by: org.apache.flink.runtime.checkpoint.CheckpointException: Checkpoint Coordinator is suspending.；savepoints Caused by: org.apache.flink.runtime.checkpoint.CheckpointException: Checkpoint triggering task Source: Events Generator Source (1/1) of job d1c60a29d6c28aa84c8ebd2b289b8518 is not being executed at th；本轮无残留测试作业
- Console：隔离初始库登录 /passport/signin HTTP 500，未取得令牌；未完成正式项目构建及 Console 提交恢复，不以列表查询替代
- YARN：hdfs-namenode 有客户端，但 18 秒内未取得节点清单；Kiri 运行中的 RM 候选数 0，应用提交未验收。

### Kiri PostgreSQL 17 / 18 专项复验
- 使用独立容器与数据卷，不暴露主机端口。仅记录数据库层实测，不替代登录及作业恢复。
- PostgreSQL 17：阻塞：couldn't reach Docker Hub: check the network, or set a proxy in Settings → Network (network error: timeout: connect)
- PostgreSQL 18：阻塞：couldn't reach Docker Hub: check the network, or set a proxy in Settings → Network (network error: timeout: connect)

### Kiri PG 镜像备用来源复验
- PG 17：Google 镜像缓存及 ECR Public 均未获取镜像，未挂卷。
- PG 18：Google 镜像缓存及 ECR Public 均未获取镜像，未挂卷。

### 2026-12-15 登录与 Flink 2.2.1 专项复验
- Flink 2.2.1 原生：上轮异常 Caused by: java.lang.UnsupportedOperationException: Not supported yet.；未通过 java.util.concurrent.CompletionException: org.apache.flink.runtime.checkpoint.CheckpointException: Checkpoint Coordinator is suspending. 	at java.base/java.util.concurrent.Completa；本轮测试作业均已终止
- 正式 Console 隔离库：表单 /passport/signin HTTP 500，未确认登录；异常类型 org.apache.streampark.console.base.exception.ApiAlertException: the login type is null。

### 2026-12-15 正式登录与 Flink 2.2.1 原生恢复复验通过

- 对照 LoginForm.vue、PassportAssembler 和 LoginTypeEnum：`POST /passport/signtype` 返回小写 `password`，而 `/passport/signin` 的 `loginType` 必须使用枚举名称 `PASSWORD`。上次请求漏传该字段。PassportController 在调用认证器前拒绝缺失或未识别的类型，沿用空用户名的 HTTP 200、业务码 0、无会话响应，不默认选择认证方式。合法类型仍交由原认证器检查。
- JDK 17、Boot 4.1.3：新增 PassportControllerMvcTest 表单、JSON 枚举绑定及缺失/未知类型拒绝测试，与 QuickStartRunnerArgumentsTest、ProjectAdmissionTest、BuildReuseTest、ShiroConfigTest 联跑，14 项全通过。正式入口使用当前编译类、发行依赖及 Kiri PostgreSQL 19 新建隔离库。缺类型表单返回 200/0，完整表单和 JSON 均返回 200/200 且签发令牌；带令牌访问 `/project/list`、`/flink/app/list` 均返回 200/200 和分页结构。进程、临时库及角色已清理。
- Flink 2.2.1：作业 `d1c60a29d6c28aa84c8ebd2b289b8518` 的异常栈指向 [StreamOperatorStateHandler.snapshotState:275](https://github.com/apache/flink/blob/release-2.2.1/flink-runtime/src/main/java/org/apache/flink/streaming/api/operators/StreamOperatorStateHandler.java#L275)。异步键控状态后端不支持 CANONICAL 保存点，协调器挂起是后续现象。此类作业应显式选 NATIVE；2.2 shim 已支持 `nativeFormat=true`，未更改全局默认值，也未验证跨后端迁移。
- 原生验证：`StateMachineExample.jar --sleep 10`，并行度 1，两个顶点运行后向 `/jobs/{id}/stop` 发送 `formatType=NATIVE`、`drain=false` 与共享 HDFS targetDirectory，轮询保存点异步结果。原作业 `34003577d749aa9b9c05e24e7e3ba8e8` 到达 FINISHED。使用 `flink run -d -p 1 -s` 和返回的 `hdfs://namenode:9000/tmp/sp_native_c5e5b17398/savepoint-340035-8031135a72ac` 重新提交，新作业 `84a0bdf94bf4d3ed7fc6d0680096fde6` 两个顶点均 RUNNING，`latest.restored.is_savepoint=true` 且 `external_path` 完全一致。复验后已确认新作业 CANCELED。
- 范围：分页成功不代表项目已打包；原生恢复不代表 Console 端到端通过。下一步仍需正式项目构建、日志及租约核对，Console 两版本提交与恢复、YARN 验证；PostgreSQL 17/18 不阻塞当前工作。

### 2026-12-15 正式项目构建与失败重试

- 复现：使用本地 Git 仓库 main 分支、`packaging=pom` 且不含子模块，Maven 成功但没有可部署文件。修复前 `/project/build_log` 报 `can't find tar.gz or jar`，数据库却为 SUCCESSFUL。原因是 ProjectBuildTask 在 deploy 之前就调用成功回调，删除了租约，异常回调随后无法再更正状态。
- 修复：部署及关联应用通知完成后才标记成功并释放租约。目录创建和 JAR 移动改用 Files.createDirectories、Files.move(REPLACE_EXISTING)，检查 tar 退出码，出错交给原失败回调。该修复不保证跨节点文件写入隔离或多文件部署原子回滚。
- 正式 Bootstrap + Kiri PostgreSQL 19 隔离库，JDK 17、Maven 3.6.3 离线模式。登录并经 `/project/create`、`/project/list` 获取项目 10000，连续更新同一仓库并请求 `/project/build`、`/project/build_log`，同步查询 t_flink_project.build_state 与该项目租约数。四轮均观察到 BUILDING/1：无产物 → FAILED/0；正常 Java 源码 → SUCCESSFUL/0；Java 编译错误 → FAILED/0；修复重试 → SUCCESSFUL/0。两次成功均检查 `dist/10000/sample-1/sample-1.jar` 中 BuildSample.class 的版本标记，确认 first 被 fixed 替换。测试进程、临时库和角色已清理。
- ProjectAdmissionTest 5 项、BuildReuseTest 1 项全通过。未单独注入 tar 解压失败；下一阶段为 Console 双版本 Flink 提交、保存点和恢复。

### 2026-12-15 Console Remote 双版本端到端通过

- 正式 Bootstrap、JDK 17、Kiri PostgreSQL 19 隔离库。分别从 flink120-jm（8084）与 flink-jobmanager（8083）复制匹配的 bin、conf、lib 和 StateMachineExample.jar。经 `/flink/env/create`、`/flink/cluster/create` 注册，`/resource/upload` 后用 `/resource/add` 登记团队 APP 资源，再 `/flink/app/create`。按唯一作业名及团队定位，核对 deploy_mode=1、version_id 和 flink_cluster_id；不可用 MAX(id)，预置应用 100000 曾误触 HDFS 目录上传并报 Windows NativeIO.access0，非本轮 Remote 作业问题，HDFS 目录上传兼容性仍需单独核验。
- 修复：两版 `/flink/app/start` 均曾返回 200 但无 Job ID，t_app_log 显示 PackagedProgramUtils.resolveURI 解析 Windows 盘符和反斜杠时抛 URISyntaxException。FlinkConfigurationBuilder 改为直接对本地 File 调用 toURI()。client-core 离线 package 退出码 0，FlinkConfigurationBuilderTest 3 项通过；构建末尾有 Eclipse 后台保存任务关闭报错，复验已加载新 JAR。
- `/flink/pipe/build` 强制构建，均为 pipe_status=3。启动后通过 Console 记录的 Job ID 核对 Flink 全部顶点 RUNNING；`/flink/app/cancel` 设置 restoreOrTriggerSavepoint=true、drain=false。仅选择对应应用及本轮目录下的 savepoint，排除普通 checkpoint 占位值。先确认 Flink FINISHED 及 Console state=10、option_state=0，再携带指定路径和 allowNonRestored=false 重新启动；过早重启曾被防重复启动检查拒绝，未修改该检查。
- 1.20.1：cc3278ebc06228174410ca5643bedc11 → 31f7100074abfa0b3755780abfb82c0e，`file:/tmp/sp_sign_86d16d92638084/savepoint-cc3278-61c6f27006f7`，仅验证当前集群本地路径，不代表跨节点存储可用。
- 2.2.1：712447f9b5503da0c8cdc288b592318a → 5315f40cce58db9c002ea9e08de0fd91，nativeFormat=true，`hdfs://namenode:9000/tmp/sp_sign_86d16d92638083/savepoint-712447-9200fd2cdb09`。
- 两版新作业全部顶点 RUNNING，latest.restored.is_savepoint=true，external_path 与指定路径完全一致。恢复后经 Console 取消并确认 CANCELED，隔离库、角色和 Console 进程已清理。未覆盖非强制构建复用、失效重建及 YARN。

### 2026-12-15 Linux HDFS 与双版本非强制构建

- 部署目标为 Linux Hadoop，Windows 仅作测试。Kiri Linux 容器内以 Java 17 独立进程加载 StreamPark 发行依赖，指定 `HADOOP_CONF_DIR=/opt/hadoop-conf`，通过 `HdfsUtils.upload(src,dst,false,true)` 向 `hdfs://namenode:9000` 的唯一测试目录递归上传。回读 `lib/example.jar`（5450613 字节）和 `conf/test.yaml`（22 字节），逐字节相同并清理 HDFS 测试目录。未带 JVM 开放参数时加载配置失败；保留发行脚本已有的 `--add-opens=java.base/jdk.internal.loader=ALL-UNNAMED` 即复验通过。没有为 Windows NativeIO 修改生产逻辑。本次是 Linux 上传方法实测，非完整 Linux Console、HA 或 Kerberos 验收。
- 正式 Console Remote 1.20.1 和 2.2.1：正常发布后 `build=false`，再次 `/flink/pipe/build` 传 `forceBuild=false`，流水线 xmin、状态、结果和 JAR 修改时间不变。上传模式直接引用源 JAR；仅在隔离库将历史 shadedJarPath 分别指向不存在和零字节文件，保留上传源。两版均出现新流水线行版本、状态 3、路径重新指向有效上传 JAR，且可启动。验证的是失效引用恢复，不是源文件丢失后重建二进制。
- 2.2.1 重建后 HDFS 保存点恢复成功；1.20.1 自动检查恢复阶段查询超时，清理后补查 c990823a57a2fb1a1e34e31d5059315a 的 latest.restored，is_savepoint=true，路径与原作业一致。两版测试作业均已终止。YARN 客户端连接 0.0.0.0:8032 失败，未确认可用 ResourceManager、NodeManager 和队列，提交恢复仍待验证。

### 2026-12-15 Linux 发行包和 YARN 专项

- Kiri 临时 sp302-rm、sp302-nm，Hadoop 3.4.3，default 队列单节点 RUNNING，6144 MB、4 vcores。首次应用 application_1797348585955_0001 运行后 RM proxy POST 返回 405，终止该测试应用，改用对应 JobManager REST。
- 原生 YARN 保存点恢复尚未完整通过。 应用：application_1797348585955_0002。
- Linux 发行包 HTTP 尚未验证通过，需继续检查工作目录和启动日志。 客户端定向 17 项、Console 定向 14 项无失败或错误；Console 外层等待超时，Maven 日志 BUILD SUCCESS，已解包。非全量回归，未覆盖 Console 到 YARN、HA 和 Kerberos。

- 复验：启动脚本要求预建应用目录之外的工作区。Flink CLI 按应用 ID 停止，RM 代理读取作业。application_1797348585955_0003 RUNNING；SUCCEEDED hdfs://namenode:9000/tmp/sp302-9cf4e3ed/savepoint-80fda3-5e0a6f4fa243；application_1797348585955_0004 RUNNING；恢复元数据与路径匹配；Linux 原发行脚本启动后登录类型接口通过（隔离 H2）。原生 YARN 与 Console 集成分开验收。

### 3.0.2 源码封版（2026-12-15）

- 冻结标签 `3.0.2-freeze-20261215`，封版前提交 `521951fa7020557b4fb582fb9e252b30b147f9be`。冻结现有 fork 代码，不更名 SNAPSHOT，不发布正式二进制。后续修复使用新提交，不移动该标签。
- 发行包：apache-streampark-3.0.2-SNAPSHOT-bin.tar.gz，551677188 字节，SHA-256 `a4488f3c2b4e544be2780f560e7fba8d0b01c745271b596b64bb93b1ef5a3bd1`。归档内 index.html 数 0，FlinkConfigurationBuilder 字节码与本次客户端构建一致：False。
- 前端：本次复核未通过：RuntimeError
- 回归：复核 7 组 Surefire 报告，31 项定向测试通过，无失败、错误或跳过。
- YARN：YARN 原应用及恢复后清理状态：['SUCCEEDED', 'KILLED']
- 适用范围：Console Remote 两版恢复已验；Linux Console 为 H2 启动验证，Linux YARN 为 Flink 2.2.1 CLI 验证。未覆盖 Linux 外置数据库与 Console 直接提交 YARN 的完整链路、HA、Kerberos、全量矩阵。生产投用前须按目标环境补验。

### 冻结后发行包装配修复

- 保留旧标签。在 JDK 17 下先对 streampark-flink-client-core 执行 install，再以 shaded,webapp 打包 Console；本轮使用已有依赖直接运行 Vite production 构建，跳过重复安装和 pnpm 执行。webapp 静态文件直接复制至 target/classes/static，clean 的 dist 目录按模块 basedir 定位。客户端 17 项、Console 14 项定向测试通过。
- 新 SNAPSHOT SHA-256 `228aad5d25bf574e8e70903c944fb86c08f4fc0df04d376181b524b159555aeb`。从归档内嵌 JAR 验证首页与本次 dist/index.html 一致，FlinkConfigurationBuilder.class 与客户端构建字节一致。
- Kiri 验收：后续步骤未完成：RuntimeError。PostgreSQL 17/18 镜像拉取超时，Console 直接 YARN、HA、Kerberos 和完整矩阵未验收。

- Kiri 改用环境变量注入临时库配置后复测：PG19 初始化通过；Linux 发行包启动通过；后续未完成：AssertionError。

- 分项验收（HTML 解析、跟随重定向、检查状态和 MIME）：Linux 新发行包正式密码登录签发令牌，外部 PostgreSQL 19 已确认活跃连接；首页及 60 个本地 JS/CSS 响应状态和 MIME 通过。
