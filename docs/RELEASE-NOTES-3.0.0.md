# Apache StreamPark 3.0.0 (rc01) 发布说明

| 项 | 值 |
|---|---|
| 版本 | `3.0.0` |
| Tag | `3.0.0-rc01` |
| 发布分支 | `branch-3.0` |
| 基线 | `apache/streampark` `dev` @ `b61391478`（2026-12-02），本分支领先 87 个提交 |
| 运行时 | JDK 11+（构建与实测使用 Corretto 11.0.22） |
| 引擎 | Flink 1.17 / 1.18 / 1.19 / 1.20 / 2.0 / 2.1 / 2.2 / 2.3；Spark 3.5+ 与 4.x |
| 元数据库 | H2（默认免安装）、MySQL 8、PostgreSQL 14+ |
| 控制台 | Spring Boot + Undertow，内置 Naive UI 版前端（`streampark-console-webapp-v2`） |

本仓库为 `apache/streampark` 的 fork，在 3.0 开发线基础上补齐 PyFlink 环境管理、Naive UI 新控制台、
PostgreSQL 元数据库与中文文档，并完成引擎版本基线调整。分支与标签规则参考 Apache Doris：
发布分支 `branch-<major>.<minor>`，候选版本以 `<version>-rc<n>` 打 tag。

## 发布内容

### PyFlink 环境管理

- 新增「设置 → PyFlink 环境」页面，按实例维护一套共享 Python 虚拟环境。
- 环境校验：检查 Python Home、`requirements.txt` 与 PyFlink 版本，预览生成命令并报告本地/远端归档状态。
- venv 构建在后台单飞执行，页面每 3 秒轮询状态，支持流式日志与**取消构建**；完整日志写入
  `<local workspace>/logs/pyflink/build-<id>.log`。
- 归档采用临时文件原子替换，保证不会发布半成品 `venv.zip`；构建成功后发布到
  `<remote workspace>/python/venv.zip`，发布失败不判定构建失败（共享文件系统的部署仍可用本地归档）。
- 提交 PyFlink 作业时预填 `python.executable` / `python.client.executable` 为
  `venv.zip/venv/bin/python3`（Windows 为 `venv.zip/venv/Scripts/python.exe`），与 Flink 解压目录规则一致。
- 部署模式限制为 `local`、`remote`、`yarn-application`；Kubernetes 与不支持 venv 的部署方式在编辑/提交时被拒绝。
- 新增权限 `pyflink:view`、`pyflink:build`，菜单与角色映射已写入 MySQL / H2 / PostgreSQL 种子数据。

### 控制台与前端

- 新增基于 Naive UI 的 3.0 控制台（`streampark-console-webapp-v2`），Maven `webapp` 配置对齐 v1 前端构建方式，
  构建产物打入 console jar 的 `static/`。
- 修复 v2 路由重定向、Flink Gateway 路由路径、设置页提示与种子数据对齐问题。
- 控制台 JDK 11 运行时适配；包内 `bin/` 启动脚本可直接以 JDK 11+ 运行。

### 引擎与构建基线

- **Flink**：移除 1.12–1.16 shims，基线提升到 1.17+，新增 Flink 2.0 / 2.1 / 2.2 / 2.3 shims；
  Flink 2.x 移除的 API 仅保留在 1.x 实现中。
- **Spark**：基线提升到 Spark 3.5+，新增 Spark 4.x 支持；Spark SQL client 由 Scala 迁移为 Java。
- **Scala 瘦身**：`streampark-common` 由 Scala 迁移为 Java，保留 `streampark-scala` 作为共享兼容层。
- 修复整合分支的 SparkVersion 类型、HTTP 依赖与 Sonar 安全问题。

### 数据库

- 重写 PostgreSQL `pgsql-schema.sql` / `pgsql-data.sql`，使其可用于 3.0 全新建库：
  补齐 `t_app`、`t_spark_*` 系列表、序列与索引，为 `t_flink_app.id` 增加默认值以适配 MyBatis AUTO 主键策略，
  布尔构建标志按 boolean 写入，菜单与 `role_menu` 种子按 MySQL 脚本重新生成并包含 PyFlink 菜单。
- 3.0 尚未提供 `2.x → 3.0` 升级脚本，升级需按下文「升级说明」手工迁移。

### 文档

- 新增中文 README（`README-cn.md`）、部署指南（`docs/deployment-cn.md`）、使用说明（`docs/usage-cn.md`）
  与 PyFlink 环境管理文档（`docs/pyflink.md`），均在分支内按实际环境验证后成文。

## 验证记录（2026-12-06）

| 场景 | 结果 |
|---|---|
| H2 初始化 | 自动建表并写入种子：users=4、menus=97、role_menu=124、members=5 |
| PostgreSQL 14（容器） | `pgsql-schema.sql` → `pgsql-data.sql` 全部成功：users=1、menus=97、role_menu=124、pyflink_menus=3、flink_app=1、spark_app=1、teams=1 |
| PostgreSQL 启动控制台 | 启动成功，`admin` 登录成功，菜单含 `/setting/pyflink`，`/flink/pyflink/check` 返回 200 |
| 自增 id | 空表插入 `t_flink_app` / `t_spark_app` 能生成 id（10000 起，避开种子 100000） |
| 控制台 UI | 登录、菜单及 PyFlink 校验/构建/发布/取消在 H2 与 PostgreSQL 下均通过 |
| CentOS 7 虚拟机（裸机） | `/` 返回 200，`admin` 登录成功，菜单含 PyFlink 页（元数据库为 PG 专用库） |
| 低熵环境 | 修复前登录挂起；覆盖 `securerandom.strongAlgorithms` 后登录 0.4s 返回 |
| MySQL | schema 与 data 脚本已做静态配对校验；本机未安装 MySQL 驱动，未做运行时验证 |

## 升级说明

- 使用 **JDK 11+** 运行控制台；本次构建与实测使用 Corretto 11.0.22。
- PostgreSQL 新建库：先执行 `script/schema/pgsql-schema.sql`，再执行 `script/data/pgsql-data.sql`。
- 从 2.x 升级：本分支**没有** 3.0 升级脚本（上游 3.0 尚未发布），需要按 `docs/deployment-cn.md` 第 6 章手工迁移；
  已有数据库启用 PyFlink 时，需按 `docs/pyflink.md` 手工补充菜单行与角色映射。
- MySQL：脚本已随包提供并与 PostgreSQL 配对，但本版本未做 MySQL 运行时验证，生产使用前请自行验证。
- 控制台为单活服务，多实例同时写同一 workspace 不受支持。

## 安装包

- `apache-streampark-3.0.0-bin.tar.gz`：包含 `bin/`、`client/`、`conf/`、`lib/`、`plugins/`、`python/`、`script/`，
  前端静态资源已打入 `lib/streampark-console-service-3.0.0.jar` 的 `static/`，启动后直接访问控制台根路径。
- 部署步骤见 `docs/deployment-cn.md`。
