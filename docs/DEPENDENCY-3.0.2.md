# StreamPark 3.0.2 依赖矩阵与升级候选

对应需求：P1-03（分批验证 pgJDBC 42.7.x、MySQL 8.4.x、MyBatis-Plus 3.5.x；Shiro 2 或 Spring Security 的团队权限回归；Boot BOM 统一 HikariCP、Jackson、SLF4J/Logback；定期与发布依赖检查）。

基线：分支 `3.0.2`，提交 `8a2d5f30b`。核对日期：2026-12-14。

## 1. 现状矩阵

Boot 版本由 `streampark-console-service/pom.xml` 引入 `spring-boot-dependencies:2.7.11`（BOM import），下表中的 BOM 列取自本地仓库中的该 BOM 文件。

| 组件 | 仓库锁定 | Boot 2.7.11 BOM | 判定 |
| --- | --- | --- | --- |
| HikariCP | 4.0.3 | 4.0.3 | 已与 BOM 对齐（2026-12-15 升级并回归通过） |
| Jackson | 2.13.5 | 2.13.5 | 一致 |
| SLF4J | 1.7.36 | 1.7.36 | 已与 BOM 对齐 |
| Logback | 1.2.12 | 1.2.12 | 已与 BOM 对齐 |
| MySQL 驱动 | `com.mysql:mysql-connector-j:8.4.0` | 8.0.33 | 仓库高于 BOM，已对 8.4.13 服务端实测 |
| PostgreSQL 驱动 | 42.7.14 | 42.3.8 | 仓库高于 BOM，已对 PG19 schema 实测 |
| Guava | 33.4.8-jre | 不管理 | 已升级到 33.x（P2-01 候选已落地） |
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

1. **HikariCP**：已从 3.4.5 升到 BOM 的 4.0.3，Boot 2.7 自身以 4.0.3 为基线，升级后与 `spring-boot-starter-jdbc` 的默认行为一致；4.x 要求 JDK 11+，与 JDK 17 主线兼容。
2. **SLF4J / Logback**：已从 1.7.32 / 1.2.11 升到 BOM 的 1.7.36 / 1.2.12，属于同补丁线；注意 `streampark-shaded-slf4j` 会把 slf4j 重定位打包，版本升级会同时影响该模块。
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

## 7. 已落地的升级（2026-12-15）

用户决策：P1-03 的范围选「升级非鉴权类依赖并重跑全量构建」，鉴权模型（Shiro 2 / Spring Security）不在本次范围内。

| 组件 | 升级前 | 升级后 | 来源 |
| --- | --- | --- | --- |
| HikariCP | 3.4.5 | 4.0.3 | Boot 2.7.11 BOM |
| SLF4J | 1.7.32 | 1.7.36 | Boot 2.7.11 BOM |
| Logback | 1.2.11 | 1.2.12 | Boot 2.7.11 BOM |
| Guava | 30.0-jre | 33.4.8-jre | P2-01 候选 |

验证：

- JDK 17 + Maven 3.8.4，`mvn -Pshaded install`（测试、Spotless、Checkstyle、RAT 全开）BUILD SUCCESS，33 个模块，console 123 项用例 0 失败（5 跳过）。
- 出包 `mvn -Pshaded,webapp,dist -DskipTests clean install` 成功，控制台以新依赖启动并完成登录与鉴权接口冒烟。

仍然是候选、没有落到 POM 的版本：

| 组件 | 候选 | 为什么没落地 |
| --- | --- | --- |
| Hadoop | 3.4.3 | 会替换发行包里的 `hadoop-client-api/runtime`，需要连同 HDFS 发布回滚一起回归，不属于「非鉴权类的小版本对齐」 |
| MyBatis-Plus | 3.5.x 较新小版本 | 当前 3.5.3.1 已满足 3.5.x 范围，升级需要单独回归 mapper、分页与多租户行为 |
| Shiro | 2.x | 鉴权模型变更，按项目约定需要专项决策与团队权限回归 |

出包注意：发行包由 `streampark-console-service/target/apache-streampark-3.0.2-SNAPSHOT-bin` 装配而来，目录不会被自动清空。不带 `clean` 重新出包时，上一版的依赖 jar（例如旧的 guava、HikariCP、slf4j-api）会残留在 `lib/` 并被打进发行包，形成同包多版本。**出包必须带 `clean`**，出包后核对 `lib/` 里每个依赖只有一个版本。

## 8. Boot 4.1.3 落地与接手收尾（2026-12-14）

用户决策：鉴权保留 Shiro（不换 Spring Security），其余版本对齐由本轮把关。

| 组件 | 结果 | 说明 |
| --- | --- | --- |
| Spring Boot | 2.7.11 → **4.1.3**（BOM import） | Boot 4 移除了 Undertow，改用 `spring-boot-starter-webmvc` + Tomcat；`spring-boot-starter-aop` 改为 `spring-aop` + `aspectjweaver` |
| Jackson | 3.1.8（`tools.jackson`），注解仍在 `com.fasterxml.jackson.annotation` | Jackson 2 仍锁 2.13.5：Boot 4.1.3 的 jackson-2-bom 没有对应的 `jackson-annotations` 版本，整属性提到 2.21.8 会解析失败；Jackson 2 只剩 common 1 处、flink 4 处调用 |
| SLF4J / Logback / HikariCP | 仅在 console-service 的 `<properties>` 覆盖为 BOM 值（2.0.20 / 1.5.38 / 7.0.2） | 根 pom 的 `slf4j.version` 还被 `streampark-shaded-slf4j` 使用，而该模块重定位 `org.slf4j`；SLF4J 2 改用 ServiceLoader，重定位后 service 文件名不一定跟着改，所以不动全局 |
| MyBatis-Plus | 3.5.19 + jsqlparser 4.9 | **`FieldStrategy.IGNORED` 在新版已删除**，等价物是 `FieldStrategy.ALWAYS`；曾被整批替换成语义相反的 `NEVER`，导致 30 个字段的 UPDATE 静默丢写 |
| Shiro / pac4j | 3.0.1 + pac4j 6.5.9 + buji-pac4j 10.0.1 + jakartaee-pac4j 8.0.4 | jakartaee 线不再自动提供 `org.pac4j.core.config.Config` bean，改由 `SsoPac4jConfig` 装配 |
| Hadoop | 3.3.5 → **3.4.3**（已落 POM） | 发行包含 `hadoop-client-api/runtime-3.4.3` |
| surefire / jupiter | surefire 显式 3.5.6、jupiter 6.0.3 | 默认绑定的 surefire 2.22.2 发现不了 JUnit Platform 6 的用例，表现为「BUILD SUCCESS 但 Tests run: 0」 |
| 框架 API | `WebMvcTest` / `AutoConfigureMockMvc` 移到 `org.springframework.boot.webmvc.test.autoconfigure`，切片依赖换成 `spring-boot-starter-webmvc-test` | Boot 3+ 禁止循环依赖，`WebMvcConfig` → `FormOrJsonArgumentResolver` → `Validator` 用 `@Lazy` 断环 |

真机验证（WSL + Kiri：PostgreSQL 19、HDFS 3.4.3、Flink 2.2.1）：

- 控制台以 Boot 4 构建启动，登录（Shiro 3 + JWT）通过；匿名 `POST /passport/signtype` 返回 200，未登录访问受保护接口返回 401。
- 写路径用唯一值直读数据库回读：`t_yarn_queue.description` 更新确实落库，证明 `FieldStrategy.ALWAYS` 修复有效。
- 注册 Flink 环境与 remote 集群后，`/flink/cluster/alive` 返回 `clusterState=1`。
- 用发行包内的 Hadoop 3.4.3 客户端跑 `FsOperator` 的 mkdir / upload / copy / move，四项在 NameNode 侧确认。
- 上传接口曾以 `Object name must not be null` 报 500：`FormOrJsonArgumentResolver` 把 `getParameterName()`（未开 `-parameters` 时为 null）当作 binder 的 object name，Framework 7 记录绑定错误时要求非空。已修并补回归用例（该用例在修复前会失败）。

仍待验证：真实作业提交 / 停止 / 恢复（Flink remote 与 Spark）、PyFlink venv 归档的 HDFS 发布与回滚、YARN 路径。
