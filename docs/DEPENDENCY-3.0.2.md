# StreamPark 3.0.2 依赖矩阵与升级候选

对应需求：P1-03（分批验证 pgJDBC 42.7.x、MySQL 8.4.x、MyBatis-Plus 3.5.x；Shiro 2 或 Spring Security 的团队权限回归；Boot BOM 统一 HikariCP、Jackson、SLF4J/Logback；定期与发布依赖检查）。

基线：分支 `3.0.2`，提交 `8a2d5f30b`。核对日期：2026-12-14。

## 1. 现状矩阵

Boot 版本由 `streampark-console-service/pom.xml` 引入 `spring-boot-dependencies:2.7.11`（BOM import），下表中的 BOM 列取自本地仓库中的该 BOM 文件。

| 组件 | 仓库锁定 | Boot 2.7.11 BOM | 判定 |
| --- | --- | --- | --- |
| HikariCP | 3.4.5 | 4.0.3 | 仓库低于 BOM，缺少 4.x 的修复 |
| Jackson | 2.13.5 | 2.13.5 | 一致 |
| SLF4J | 1.7.32 | 1.7.36 | 仓库低于 BOM |
| Logback | 1.2.11 | 1.2.12 | 仓库低于 BOM |
| MySQL 驱动 | `com.mysql:mysql-connector-j:8.4.0` | 8.0.33 | 仓库高于 BOM，已对 8.4.13 服务端实测 |
| PostgreSQL 驱动 | 42.7.14 | 42.3.8 | 仓库高于 BOM，已对 PG19 schema 实测 |
| Guava | 30.0-jre | 不管理 | 候选 33.x（P2-01） |
| Hadoop | 3.3.5（hadoop-client-api/runtime） | 不管理 | 候选 3.4.x（P2-01） |
| Protobuf | 2.5.0 | 不管理 | Hadoop 传递依赖，需核对 |
| MyBatis-Plus | 3.5.3.1 | 不管理 | 候选 3.5.x 较新小版本 |
| Shiro | 1.10.0 | 不管理 | 候选 Shiro 2.x，属于鉴权模型变更，需专项决策 |
| Flink | 1.20.1（shims 覆盖 1.18–2.3） | 不管理 | 主线版本 1.20，shims 已全部编译通过 |
| Spark / Scala | 3.5.4 / 2.12.18 | 不管理 | Spark 4 + Scala 2.13 需分开验证 |

## 2. 已验证项

- MySQL：`com.mysql:mysql-connector-j:8.4.0` 经 JDBC 连接 `ai-mysql`（服务端 8.4.13），驱动版本 `mysql-connector-j-8.4.0`，查询 t_user=1、t_menu=97，与初始化脚本一致。
- PostgreSQL：pgJDBC 42.7.14 编译通过；PG19（`ai-pg`）执行 `pgsql-schema.sql` + `pgsql-data.sql` 成功，校验 t_user=1、t_menu=97、t_role_menu=124。
- Flink：shims 1.18、1.19、1.20、2.0、2.1、2.2、2.3 全部编译通过（JDK 17）。
- Spring Boot BOM：2.7.11（Spring Framework 5.3，javax 命名空间），与 JDK 17 主线兼容。

## 3. 风险点

1. **HikariCP 3.4.5 低于 BOM 的 4.0.3**：Boot 2.7 自身以 4.0.3 为基线，仓库锁在 3.x 会失去上游修复，且与 `spring-boot-starter-jdbc` 的默认行为不一致。
2. **SLF4J / Logback 略低于 BOM**：1.7.32 / 1.2.11 与 1.7.36 / 1.2.12 差距很小，属于同补丁线，升级风险低。
3. **MyBatis-Plus 3.5.3.1**：3.5.x 后续小版本包含分页插件与多租户相关修复，需单独回归 mapper 行为。
4. **Shiro 1.10.0 → 2.x**：会改变鉴权模型（`ShiroConfig`、`JWTUtil`、`ShiroRealm`、`@Permission`），按项目约定必须先决策再动，并回归团队权限隔离。
5. **Protobuf 2.5.0**：版本过旧，来自 Hadoop 传递依赖；与 HBase/Hadoop 升级绑定，不能单独提升。

## 4. 候选版本的编译级验证结果（2026-12-14）

候选版本全部以属性覆盖的方式验证，没有改动仓库里的版本声明；每项都是完整 reactor 的构建：

| 候选 | 覆盖参数 | 结果 |
| --- | --- | --- |
| HikariCP 4.0.3 / SLF4J 1.7.36 / Logback 1.2.12 | `-DhikariCP.version=4.0.3 -Dslf4j.version=1.7.36 -Dlogback.version=1.2.12` | BUILD SUCCESS（33 模块） |
| Guava 33.4.8-jre | `-Dguava.version=33.4.8-jre` | BUILD SUCCESS（33 模块） |
| Hadoop 3.4.3 | `-Dhadoop.version=3.4.3` | BUILD SUCCESS（33 模块） |
| Spark 4.1.4 / Scala 2.13.16 | `-Dspark.version=4.1.4 -Dscala.version=2.13.16 -Dscala.binary.version=2.13` | BUILD SUCCESS（Spark 模块单独构建） |
| JDK 21 | `JAVA_HOME=D:\code\tools\jdk-21.0.2` | BUILD SUCCESS（33 模块） |

Spark 4 / Scala 2.13 的验证需要把 Spark 模块的依赖坐标从写死的 `_2.12` 改成 `_${scala.binary.version}`（`streampark-spark/pom.xml` 与 `streampark-spark-connector-kafka/pom.xml`）。默认值仍是 2.12，出包构建不受影响。整仓切到 2.13 会让 Flink 1.18 的 shims 依赖无法解析（Flink 1.x 没有 Scala 2.13 产物），因此 Spark 4 的验证必须只构建 Spark 模块。

数据库侧的实测：

| 组合 | 结果 |
| --- | --- |
| pgJDBC 42.7.14 → PostgreSQL 16.16 | 连接成功，t_user/t_menu/t_role_menu = 1/97/124 |
| pgJDBC 42.7.14 → PostgreSQL 19 | schema 与 data 执行成功，1/97/124 |
| `mysql-connector-j:8.4.0` → MySQL 8.4.13 | 连接成功，1/97/124 |
| PostgreSQL 17 / 18 | 未验证：本机 Docker Hub 不可达，只有 postgres:19 与 postgres:16-alpine 镜像 |

## 5. 升级候选与验证方法

候选版本先以属性覆盖方式做编译级验证，不改动仓库文件：

| 候选 | 覆盖参数 | 验证命令要点 |
| --- | --- | --- |
| HikariCP 4.0.3 / SLF4J 1.7.36 / Logback 1.2.12 | `-DhikariCP.version=4.0.3 -Dslf4j.version=1.7.36 -Dlogback.version=1.2.12` | console-service 编译 + 定向测试 |
| Guava 33.x | `-Dguava.version=33.4.8-jre` | 全量编译 |
| Hadoop 3.4.x | `-Dhadoop.version=3.4.3` | 全量编译 + HDFS 冒烟 |
| Spark 4 / Scala 2.13 | `-Dspark.version=4.1.4 -Dscala.version=2.13.16 -Dscala.binary.version=2.13` | Spark 模块单独编译 |

任何候选升级都必须落到 POM 并重跑：全量编译、common 与 console-service 测试、真实数据库连接与 HDFS 发布回滚验证。

## 6. 依赖检查的固化方式

- 发布前执行 `mvn -Pshaded,webapp,dist -DskipTests clean install`，确认依赖解析版本与本文档矩阵一致。
- 定期检查依赖版本漂移：核对根 POM 的版本属性与 Boot BOM 的偏差，偏差项在本文档登记，升级前走决策流程。
