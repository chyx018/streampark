# StreamPark 部署指南

本文档面向运维人员，说明本分支（`3.0.1`，版本 3.0.1-SNAPSHOT）的部署环境、元数据库初始化、控制台配置、启动、验证与升级。文末「实测记录」列出了本文中经过实际运行验证的步骤。

> 阅读顺序建议：先看第 1 章确认环境，再按第 2 章初始化数据库，然后第 3、4 章配置并启动，最后按第 5 章验证。

---

## 1. 部署环境与系统依赖

### 1.1 逻辑架构

```
┌──────────────┐      HTTP       ┌───────────────────────────┐
│  浏览器/API   │ ──────────────▶ │  StreamPark Console        │
└──────────────┘                 │  (Spring Boot + Undertow)  │
                                 └─────┬───────────┬──────────┘
                                       │ JDBC      │ 文件系统
                            ┌──────────▼───┐   ┌───▼──────────────────────┐
                            │  元数据库      │   │  本地 workspace            │
                            │ H2/MySQL/PG   │   │  plugins/shims/uploads/   │
                            └──────────────┘   │  python/ logs/ ...        │
                                               └───┬──────────────────────┘
                                                   │ 发布作业资源
                                       ┌───────────▼──────────────┐
                                       │  远端 workspace (HDFS)     │
                                       │  jars/ python/venv.zip    │
                                       └───────────┬──────────────┘
                                                   │ 提交
                                ┌──────────────────▼───────────────────┐
                                │ Flink 集群：YARN / K8s / Standalone   │
                                └──────────────────────────────────────┘
```

| 角色 | 职责 | 部署位置 |
|---|---|---|
| Console | Web 界面、REST API、作业管理、引擎登记、PyFlink 环境构建 | 1 台（单活） |
| 元数据库 | 作业、环境、团队、菜单权限、告警等元数据 | 与 Console 同机或独立 |
| 本地 workspace | 插件、shims、上传资源、构建产物、日志 | Console 所在机器，须可写 |
| 远端 workspace | YARN 作业读取的 jar 与 `python/venv.zip` | HDFS（YARN 场景） |
| Flink 集群 | 实际运行作业 | 由现有大数据平台提供 |

> 控制台是单活服务，不需要多节点选举；高可用通过数据库与运维侧重启保障，而不是多实例同时写同一 workspace。

### 1.2 软硬件要求

| 项目 | 最低 | 推荐（生产） | 说明 |
|---|---|---|---|
| CPU | 4 核 | 8 核 | 构建（Maven/前端）与并发提交较吃 CPU |
| 内存 | 8 GB | 16 GB | JVM 默认 `-Xms512m -Xmx1g`，可调 |
| 磁盘 | 50 GB | 200 GB+ | 本地 workspace 缓存 Shims、客户端 jar、上传资源与 venv 归档 |
| 操作系统 | Linux x86_64 | Linux x86_64 | 生产建议 Linux；Windows 仅用于本地评估 |
| 文件系统 | 本地盘 | 本地盘 + 独立数据盘 | workspace 不要放在发行包目录内 |

> 上表为经验值，控制台本身资源消耗不大，主要压力来自它调度的 Flink/YARN 侧。

### 1.3 系统依赖

| 依赖 | 版本 | 必需性 | 说明 |
|---|---|---|---|
| JDK | 17+ | 必需 | 编译与运行；启动脚本已带 `--add-opens` 参数 |
| Hadoop | 3.x | YARN 场景必需 | 需要 `HADOOP_HOME` 或 `HADOOP_CONF_DIR`；纯本地 H2 评估可不需要 |
| Flink | 1.17–2.3 | 运行作业必需 | 通过 Shims 支持多版本，需在控制台登记 |
| Spark | 3.5+ / 4.x | 可选 | 本分支支持 Spark 作业 |
| Python | 3.8–3.11 | PyFlink 必需 | `apache-flink` 轮子覆盖范围有限 |
| MySQL / PostgreSQL | MySQL 5.7+ / PG 12+ | 生产必需 | 二选一，见第 2 章 |
| Docker | 24+ | 可选 | 仅容器化运行或构建 K8s 镜像时需要 |

系统检查（Linux）：

```shell
java -version                      # 确认 JDK 17+
ulimit -n                          # 建议 65536
timedatectl status                 # 与集群时间同步（Kerberos/YARN 场景必须）
df -h /data                        # workspace 所在盘剩余空间
```

> 与 Doris 不同，StreamPark 控制台本身不要求关闭 swap、不要求调 `vm.max_map_count`；这些是 Flink/Hadoop 集群侧的约束，请在集群节点上检查。

### 1.4 端口规划

| 端口 | 所在组件 | 用途 | 是否可改 |
|---|---|---|---|
| 10000 | Console | HTTP（页面 + REST API） | 可，`server.port` |
| 10002 | 前端开发服务器 | 仅前端本地开发 | — |
| 3306 / 5432 | MySQL / PostgreSQL | 元数据库 | 按数据库实际 |
| 8020 / 9000 | HDFS NameNode | 远端 workspace | 按集群实际 |
| 8088 / 8443 | YARN ResourceManager | 作业提交与状态 | 按集群实际 |
| 8081 | Flink JobManager | Standalone 场景 | 按集群实际 |

部署前确认 10000 未被占用：

```shell
ss -lntp | grep 10000
```

---

## 2. 元数据库部署与初始化

发行包解压后，**元数据库类型与连接信息配置在 `$APP_HOME/conf/config.yaml` 的 `datasource:` 段**；**初始化 SQL 放在 `$APP_HOME/script/` 目录**，MySQL 与 PostgreSQL 使用完全不同的脚本文件。

### 2.1 三种数据库对比

| 数据库 | 初始化方式 | 适用场景 | 脚本 |
|---|---|---|---|
| H2（默认） | **自动**：启动时执行 schema + data | 本地评估、单机体验 | 随 jar 打包，无需手工执行 |
| MySQL | **手工**：先 schema 后 data | 生产常用 | `script/schema/mysql-schema.sql`、`script/data/mysql-data.sql` |
| PostgreSQL | **手工**：先 schema 后 data | 生产常用 | `script/schema/pgsql-schema.sql`、`script/data/pgsql-data.sql` |

**关键差异**：H2 的表结构与种子数据由 `SpringProperties` 在启动时自动执行（data 脚本 `continue-on-error=true`，重复启动不会失败）；**MySQL 与 PostgreSQL 不会自动建表或灌数据**，必须先手工执行对应脚本，且两个数据库的脚本**不能混用**。

### 2.2 配置文件位置

```
$APP_HOME/
├── bin/                 # 启动/停止脚本
├── conf/
│   └── config.yaml      # ★ 元数据库、端口、workspace 全部在这里
├── lib/                 # 依赖 jar
├── script/
│   ├── schema/
│   │   ├── mysql-schema.sql
│   │   └── pgsql-schema.sql
│   ├── data/
│   │   ├── mysql-data.sql
│   │   └── pgsql-data.sql
│   └── upgrade/
│       ├── mysql/       # 1.2.3.sql、2.0.0.sql … 2.2.3.sql
│       └── pgsql/       # 2.1.0.sql … 2.2.3.sql
└── temp/
```

`conf/config.yaml` 的 `datasource` 段：

```yaml
datasource:
    dialect: h2            # h2 | mysql | pgsql
    h2-data-dir: ~/streampark/h2-data

    # dialect 为 mysql 或 pgsql 时填写
    username: root
    password: ******
    url: jdbc:mysql://127.0.0.1:3306/streampark?useUnicode=true&characterEncoding=UTF-8&useJDBCCompliantTimezoneShift=true&useLegacyDatetimeCode=false&serverTimezone=GMT%2B8
    # PostgreSQL 示例：
    # url: jdbc:postgresql://127.0.0.1:5432/streampark?stringtype=unspecified
```

### 2.3 MySQL 初始化

1. 准备数据库。`mysql-schema.sql` 自带建库语句（`utf8mb4`），无需手工 `create database`；如果权限受限，可先由 DBA 建库，再注释掉脚本头部的两行（`create database ...`、`use streampark;`）。

2. **准备 JDBC 驱动（易踩坑）**。MySQL Connector/J 因许可证原因**不随发行包提供**，`lib/` 下没有 MySQL 驱动，直接启动会报：

   ```
   datasource.dialect is mysql, "com.mysql.cj.jdbc.Driver" and "com.mysql.jdbc.Driver" classes not found...
   ```

   解决：下载 `mysql-connector-j-8.x.jar` 放入 `$APP_HOME/lib/`。

3. 依次执行 schema 与 data（顺序不能反）：

   ```shell
   mysql -h127.0.0.1 -P3306 -uroot -p < script/schema/mysql-schema.sql
   mysql -h127.0.0.1 -P3306 -uroot -p streampark < script/data/mysql-data.sql
   ```

4. 修改 `conf/config.yaml`：`dialect: mysql`，填写 `url` / `username` / `password`。

5. 验证：

   ```sql
   use streampark;
   select count(*) from t_user;       -- 1（内置 admin）
   select count(*) from t_menu;       -- 97
   select count(*) from t_role_menu;  -- 124
   select menu_id, perms from t_menu where menu_id in (140600,140601,140602);
   -- 140600 menu:view / 140601 pyflink:view / 140602 pyflink:build
   ```

### 2.4 PostgreSQL 初始化

PostgreSQL 脚本**不创建数据库**，且所有对象都在 `public` schema 下。

1. 建库：

   ```shell
   createdb -h 127.0.0.1 -p 5432 -U postgres streampark
   ```

2. PostgreSQL 驱动已随发行包提供（`lib/postgresql-42.5.1.jar`），无需额外下载。

3. 依次执行 schema 与 data：

   ```shell
   psql -h 127.0.0.1 -p 5432 -U postgres -d streampark -v ON_ERROR_STOP=1 \
        -f script/schema/pgsql-schema.sql
   psql -h 127.0.0.1 -p 5432 -U postgres -d streampark -v ON_ERROR_STOP=1 \
        -f script/data/pgsql-data.sql
   ```

   `ON_ERROR_STOP=1` 建议保留：脚本出错时立即中止，避免“看起来成功、实际缺数据”。

4. 修改 `conf/config.yaml`：`dialect: pgsql`，`url` 必须带 `stringtype=unspecified`：

   ```yaml
   url: jdbc:postgresql://127.0.0.1:5432/streampark?stringtype=unspecified
   ```

5. 验证：

   ```sql
   select count(*) from t_user;       -- 1
   select count(*) from t_menu;       -- 97
   select count(*) from t_role_menu;  -- 124
   select count(*) from t_spark_app;  -- 1（示例作业）
   ```

> 本分支修复了 PostgreSQL 脚本的历史问题：补齐 `t_app` 与 8 张 `t_spark_*` 表、`t_flink_app.id` 缺少自增默认值、`display` 布尔值、以及 3.0 菜单树与角色映射（此前 PG 种子仍是旧菜单且没有任何 `t_role_menu` 记录）。

### 2.5 初始化内容

| 内容 | 说明 |
|---|---|
| 表结构 | 34 张表：应用、环境、集群、构建流水线、告警、团队/角色/菜单、Spark 应用等 |
| 内置账号 | `admin` / `streampark`（ADMIN 类型，拥有全部权限） |
| 角色与菜单 | 角色 `developer`(100001)、`team admin`(100002)；3.0 菜单树共 97 条，角色映射 124 条 |
| 示例作业 | 1 个 Flink SQL Demo、1 个 Spark SQL Demo |
| PyFlink 菜单 | 140600 页面 + 140601 `pyflink:view` + 140602 `pyflink:build` |
| 账号差异 | H2 开发种子额外包含 `test1`/`test2`/`test3` 与团队成员；MySQL/PostgreSQL 种子只有 `admin` |

### 2.6 危险操作提示

- `schema` 脚本开头是 `drop table if exists`，**重复执行会清空数据**，只允许用于首次初始化或重建。
- `data` 脚本重复执行会触发主键冲突（H2 因为 `continue-on-error=true` 会吞掉，MySQL/PG 会直接报错）。
- 初始化顺序固定：**先 schema，后 data**。

### 2.7 升级

`script/upgrade/` 下按数据库分目录，文件名表示“从上一版本升级到该版本”：

| 数据库 | 已有序脚本 |
|---|---|
| MySQL | 1.2.3、2.0.0、2.1.0、2.1.2、2.1.3、2.2.0、2.2.3 |
| PostgreSQL | 2.1.0、2.1.2、2.1.3、2.2.0、2.2.2、2.2.3 |

规则：跨多个版本时按版本顺序逐个执行（例如 1.2.2 → 2.0.0 需要 `1.2.3.sql` + `2.0.0.sql`）。

本分支（3.0.1）**没有 3.0 升级脚本**（上游 3.0 尚未发布）。从 2.x 升级到本分支需要：

1. 按上面顺序执行 2.x 升级脚本；
2. 对照 `script/schema/*-schema.sql` 手工补齐 3.0 新增的表（尤其是 PG 的 `t_app`、`t_spark_*`）；
3. 为已有数据库补充 PyFlink 菜单与角色映射（菜单 id 140601/140602 及对应 `t_role_menu`，见 `docs/pyflink.md`）。

---

## 3. 配置控制台

### 3.1 配置项

| 配置 | 说明 |
|---|---|
| `server.port` | 控制台端口，默认 10000 |
| `server.session.ttl` | 登录会话有效期，如 `2h` |
| `datasource.dialect` | `h2` / `mysql` / `pgsql`，**必须显式设置** |
| `datasource.h2-data-dir` | H2 数据目录；文件为 `<dir>/metadata.mv.db` |
| `datasource.url/username/password` | MySQL/PostgreSQL 连接信息 |
| `streampark.workspace.local` | 本地 workspace，必须存在、可读写、位于 `$APP_HOME` 之外 |
| `streampark.workspace.remote` | 远端 workspace；`hdfs:///...` 形式要求能解析到 HDFS 默认文件系统 |
| `streampark.hadoop-user-name` | YARN 提交使用的 HADOOP_USER_NAME |
| `streampark.yarn.http-auth` | YARN 监控认证方式（`simple` / `kerberos`） |
| `security.kerberos.*` | Kerberos 登录参数 |
| `ldap.*` / `sso.*` | 外部认证集成 |

### 3.2 配置优先级

- **元数据库四项**（`dialect`/`url`/`username`/`password`）只从 `conf/config.yaml` 读取；
- 其余 Spring 绑定项（workspace、Hadoop、workspace、K8s、Maven 等）可被环境变量或 JVM 系统属性覆盖，例如 `SPRING_PROFILES_ACTIVE=pgsql`、`STREAMPARK_WORKSPACE_REMOTE=/streampark-remote`；
- 优先级：JVM 系统属性 > 环境变量 > `config.yaml` > 内置默认值。

---

## 4. 启动控制台

### 4.1 发行包

```shell
tar -zxf apache-streampark-3.0.1-SNAPSHOT-bin.tar.gz -C /opt
ln -s /opt/apache-streampark-3.0.1-SNAPSHOT-bin /opt/streampark

# 启动前确认本地 workspace 存在
mkdir -p /data/streampark
# 修改 /opt/streampark/conf/config.yaml 后启动
/opt/streampark/bin/startup.sh
# 停止
/opt/streampark/bin/streampark.sh stop
```

启动日志写入 `$APP_HOME/logs/streampark.out`。启动脚本会先校验 `streampark.workspace.local` 存在且可读写。

### 4.2 Docker Compose

```shell
docker compose -f docker/docker-compose.yaml up -d
```

默认 `apache/streampark:latest`、H2、`10000:10000`。

### 4.3 本分支本地镜像（实测）

```shell
# 1) 打包（含前端时先把 webapp-v2/dist 拷入 console 的 src/main/resources/static）
./mvnw -Pspark -pl streampark-console/streampark-console-service -am -DskipTests package

# 2) 构建上下文
mkdir -p docker/dist
cp streampark-console/streampark-console-service/target/apache-streampark-3.0.1-SNAPSHOT-bin.tar.gz docker/dist/
docker build -t streampark-local:3.0.1-SNAPSHOT -f docker/Dockerfile docker

# 3) 运行（宿主 18000 映射容器 10000）
docker run -d --name streampark -p 18000:10000 \
  -e TZ=Asia/Shanghai \
  -v /path/to/config.yaml:/streampark/conf/config.yaml:ro \
  streampark-local:3.0.1-SNAPSHOT
```

---

## 5. 部署验证

数据库层（以 PostgreSQL 为例）：

```sql
select count(*) from t_user;        -- 1
select count(*) from t_menu;        -- 97
select count(*) from t_role_menu;   -- 124
```

应用层：

```shell
# 1) 页面与静态资源（200 + text/html）
curl -o /dev/null -w "%{http_code} %{content_type}\n" http://127.0.0.1:10000/

# 2) 登录（返回 token）
curl -s -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"streampark","loginType":"PASSWORD"}' \
  http://127.0.0.1:10000/passport/signin

# 3) 菜单（teamId 为查询参数，不是 JSON body）
curl -s -H "Authorization: <token>" -X POST \
  "http://127.0.0.1:10000/menu/router?teamId=100000"

# 4) PyFlink 环境接口
curl -s -H "Content-Type: application/json" -H "Authorization: <token>" \
  -d '{"pythonHome":"/usr","venvDirectory":".pyflink-venv","requirementsFile":"","pyflinkVersion":""}' \
  http://127.0.0.1:10000/flink/pyflink/check
```

页面验证：登录后应能看到 `Apache Flink`、`资源中心`、`设置中心 → PyFlink 环境`、`系统管理` 等菜单。

---

## 6. 接入引擎与 PyFlink

1. **Apache Flink → Flink 版本**：登记 Flink Home（1.17–2.3）。
2. **Apache Flink → 集群管理**：按需登记 YARN / K8s Session / 远程 Standalone 集群。
3. **设置中心 → PyFlink 环境**：校验 Python Home → 构建 venv → 确认本地/远端归档就绪。
4. 新建作业时自动预填 `python.executable=venv.zip/venv/bin/python3`；PyFlink 仅支持 `standalone` 与 `yarn-application`。

详细操作见 `docs/usage-cn.md`。

---

## 7. 扩容、升级与备份

| 事项 | 做法 |
|---|---|
| 控制台扩容 | 控制台为单活，无需横向扩容；压力大时提升 CPU/内存并拆分元数据库 |
| 版本升级 | `dev` 对齐官方，本地改动在 `integration/3.0`；升级时 fetch upstream、更新 `dev`、在整合分支解决冲突 |
| 数据库备份 | 直接备份元数据库；H2 备份 `metadata.mv.db` |
| workspace 备份 | 备份 `uploads/`、`jars/`、`python/venv.zip` 等关键产物 |
| 重置 H2 | 停止控制台，删除 `metadata.mv.db` 后重启（会重新初始化并丢失数据） |

---

## 8. 常见问题

| 现象 | 原因 | 处理 |
|---|---|---|
| 启动报 `Remote workspace uses HDFS but fs.defaultFS is 'file:///'` | 配置了 `hdfs:///` 但没有 Hadoop 默认文件系统 | 提供 `core-site.xml`（`HADOOP_CONF_DIR`），或改为无 scheme 路径 |
| 启动报 `... Driver ... not found` | MySQL 驱动未放入 `lib/` | 下载 `mysql-connector-j` 放入 `$APP_HOME/lib` |
| PG 初始化报 `relation "public.t_spark_app" does not exist` | 使用了修复前的脚本 | 使用本分支的 `pgsql-schema.sql`（已补齐） |
| PG 初始化报 `column "display" is of type boolean` | 旧版种子把布尔列写成整数 | 使用本分支的 `pgsql-data.sql`（已修正） |
| `psql` 执行 data 报主键冲突 | 重复执行了 data 脚本 | 只对空库执行，或清库后重来 |
| 10000 端口被占用 | 本机其他软件占用 | 修改 `server.port` 或调整端口映射 |
| `JAVA_TOOL_OPTIONS` 后启动报 `requires JDK 11 or later (current: )` | JVM 打印 `Picked up JAVA_TOOL_OPTIONS` 打断版本解析 | 用 `config.yaml` 覆盖，不要用该变量传参 |
| 页面 404（仅 `/passport` 可用） | 发行包未打入前端 | 用 `-Pwebapp` 构建，或把 `webapp-v2/dist` 拷入 console 的 `static` 再打包 |
| Windows 上 `file:///` 发布失败 | Hadoop LocalFileSystem 需要 `HADOOP_HOME` + winutils | 生产环境无此问题；本地改用无 scheme 路径 |
| 登录请求一直挂起不返回 | 新装系统熵低，`SecureRandom.getInstanceStrong()` 阻塞 `/dev/random` | 用 `java.security.properties` 把 `securerandom.strongAlgorithms` 覆盖为 `NativePRNGNonBlocking:SUN` |
| SeaTunnel-Web 报 `Access denied for user 'root'@'localhost'` | 未激活 `h2`/`pg` profile，应用走了默认 MySQL 配置 | 用环境变量 `SPRING_PROFILES_ACTIVE=h2` 或 `=pg` 启动（启动脚本不转发应用参数） |
| SeaTunnel-Web 启动成功但作业/连接器功能报 `Connection refused` | `SEATUNNEL_ENGINE_BASE_URL` 不可达或引擎未启动 | 确认引擎地址与端口可达（如 `http://192.168.10.1:8090`） |

---

## 9. 混合部署实例：CentOS 7 虚拟机（裸机）+ 宿主机容器（实测）

本节是 2026-12-06 实际跑通的部署：控制台与 SeaTunnel-Web 以裸机方式装在 CentOS 7 虚拟机里，元数据库和 SeaTunnel 引擎复用宿主机 Kiri 里的容器。

### 9.1 拓扑

| 组件 | 安装位置 | 访问地址 | 说明 |
|---|---|---|---|
| StreamPark 3.0.0 | VM 裸机 `/opt/streampark` | `192.168.10.136:10000` | JDK 11，元数据库为 Kiri PG 专用库 `streampark_vm`，前端已内置 |
| SeaTunnel-Web 3.1.0-SNAPSHOT | VM 裸机 `/opt/st-web/apache-seatunnel-web-3.1.0-SNAPSHOT` | `192.168.10.136:8801/ui/` | JDK 17，`pg` profile |
| SeaTunnel Engine 3.1.0 | 宿主机 Kiri 容器 `ai-seatunnel` | `192.168.10.1:8090`（容器 8080） | SeaTunnel-Web 通过 REST 提交作业 |
| PostgreSQL 19 | 宿主机 Kiri 容器 `ai-pg` | `192.168.10.1:5432`，库 `streampark_vm`、`seatunnel_vm` | 账号 `dolphinscheduler` |

虚拟机通过 VMware NAT 网关 `192.168.10.1` 访问宿主机发布的端口；Kiri 容器监听 `0.0.0.0`，因此宿主机防火墙需放行 5432 与 8090。

### 9.2 虚拟机准备（无人值守安装）

- 安装介质：CentOS 7.9 Everything ISO（离线包含 JDK 11、open-vm-tools、MariaDB 等）
- 自动安装：把 `ks.cfg` 打成卷标为 `OEMDRV` 的 ISO，作为第二块光驱，Anaconda 会自动加载
- 两个必须注意的点：
  1. `.vmx` 中的 ISO 路径必须是纯 ASCII：中文路径会被 VMware 按单字节解码成乱码，虚拟机会报 “No operating system was found”
  2. kickstart 末尾用 `poweroff` 而不是 `reboot`，否则安装完成后又会从光盘引导，进入死循环
- 系统账号：`dev/streampark`（`sudo` 免密）

### 9.3 PostgreSQL：为两个实例各建独立数据库（宿主机 Kiri）

不要复用默认库或已有共享库。宿主机 `ai-pg` 的默认库是 `dolphinscheduler`，另有 `seatunnel` 库被 Kiri 里的 SeaTunnel-Web 占用。因此：

```shell
# SeaTunnel-Web 的元数据库
docker exec ai-pg psql -U dolphinscheduler -d postgres -c "create database seatunnel_vm"

# StreamPark 的元数据库
docker exec ai-pg psql -U dolphinscheduler -d postgres -c "create database streampark_vm"
```

StreamPark 使用本分支修复后的 PG 脚本初始化（注意：发行包若构建于修复之前，包内 `script/` 是旧脚本，请用仓库当前脚本或重新打包）：

```shell
docker cp script/schema/pgsql-schema.sql ai-pg:/tmp/
docker cp script/data/pgsql-data.sql ai-pg:/tmp/
docker exec ai-pg psql -U dolphinscheduler -d streampark_vm -v ON_ERROR_STOP=1 -f /tmp/pgsql-schema.sql
docker exec ai-pg psql -U dolphinscheduler -d streampark_vm -v ON_ERROR_STOP=1 -f /tmp/pgsql-data.sql

# 期望结果
docker exec ai-pg psql -U dolphinscheduler -d streampark_vm -tAc \
  "select (select count(*) from t_menu)||' menus, '||(select count(*) from t_role_menu)||' role_menu'"   # 97 menus, 124 role_menu
```

SeaTunnel-Web 的 `pg` profile 会在启动时自动执行 `seatunnel_server_pg.sql`（幂等，14 张表 + `admin/admin` 种子），无需手工建表。

### 9.4 部署 StreamPark（裸机）

```shell
# 1) 解压发行包（含前端）
sudo mkdir -p /opt/streampark-install
sudo tar -zxf apache-streampark-3.0.1-SNAPSHOT-bin.tar.gz -C /opt/streampark-install
sudo ln -sfn /opt/streampark-install/apache-streampark-3.0.1-SNAPSHOT-bin /opt/streampark
sudo chown -R dev:dev /opt/streampark-install

# 2) conf/config.yaml：连接 Kiri PG 的专用库（其余保持默认）
#    dialect: pgsql
#    url:      jdbc:postgresql://192.168.10.1:5432/streampark_vm?stringtype=unspecified
#    username: dolphinscheduler
#    password: dolphinscheduler
#    streampark.workspace.local: /data/streampark
#    streampark.workspace.remote: /streampark-remote
#    server.port: 10000

# 3) 新系统熵低会导致登录挂起，先覆盖强随机算法
printf 'securerandom.strongAlgorithms=NativePRNGNonBlocking:SUN\n' \
  > /opt/streampark/conf/security-egd.properties
echo '-Djava.security.properties=/opt/streampark/conf/security-egd.properties' \
  >> /opt/streampark/bin/jvm_opts.sh

# 4) 启动（PostgreSQL 驱动 postgresql-42.5.1.jar 已随发行包提供）
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
export SPRING_PROFILES_ACTIVE=pgsql
cd /opt/streampark && bin/startup.sh
```

验证：`curl -o /dev/null -w "%{http_code}" http://192.168.10.136:10000/` 返回 200，`admin/streampark` 可登录；在宿主机执行
`docker exec ai-pg psql -U dolphinscheduler -d streampark_vm -tAc "select count(*) from pg_stat_activity where datname='streampark_vm'"` 可以看到来自虚拟机的连接。

### 9.5 部署 SeaTunnel-Web（裸机，使用宿主机 PG 与引擎）

**关键差异**：用 `SPRING_PROFILES_ACTIVE` 传 profile，不然后端启动脚本会把 `--spring.profiles.active` 当成 JVM 参数，进程直接退出。

```shell
D=/opt/st-web/apache-seatunnel-web-3.1.0-SNAPSHOT
export JAVA_HOME=/opt/jdk-17
export SEATUNNEL_HOME=$D
export ST_WEB_BASEDIR_PATH=$D
export SPRING_PROFILES_ACTIVE=pg
export SEATUNNEL_DB_URL="jdbc:postgresql://192.168.10.1:5432/seatunnel_vm"
export SEATUNNEL_DB_USER=dolphinscheduler
export SEATUNNEL_DB_PASSWORD=dolphinscheduler
export SEATUNNEL_ENGINE_BASE_URL=http://192.168.10.1:8090
export JAVA_OPTS="-Xmx768m -Djava.security.properties=$D/conf/security.properties"
bash $D/bin/seatunnel-backend-daemon.sh start
```

`pg` profile 启动时会执行 `script/seatunnel_server_pg.sql`（幂等，建 14 张表并写入 `admin/admin` 种子）。

验证：

```shell
# 登录
curl -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"admin"}' \
  http://192.168.10.136:8801/seatunnel/api/v1/user/login

# 元数据表
docker exec ai-pg psql -U dolphinscheduler -d seatunnel_vm -tAc \
  "select count(*) from information_schema.tables where table_schema='public'"   # 14

# 引擎连通（宿主机）
curl http://192.168.10.1:8090/overview
```

应用日志中出现 `源连接器元数据已成功加载: source=46 transform=8 sink=44`，说明 SeaTunnel-Web 已从 Kiri 的 SeaTunnel 引擎成功拉取连接器元数据。

### 9.6 连通性与运维

- VM 到宿主机：`bash -c "</dev/tcp/192.168.10.1/5432"` 与 `curl http://192.168.10.1:8090/overview` 应成功；失败先查 Windows 防火墙
- 两个服务都未配置 systemd，VM 重启后需手动启动；可在验证完成后补 unit
- 建议给虚拟机打快照（本实例快照名为 `after-baremetal-install`）

---

## 10. 实测记录（2026-12-06）

| 场景 | 结果 |
|---|---|
| H2 初始化 | 自动建表 + 种子：users=4、menus=97、role_menu=124、members=5 |
| PostgreSQL 14（容器） | 执行 `pgsql-schema.sql` → `pgsql-data.sql` 全部成功：users=1、menus=97、role_menu=124、pyflink_menus=3、flink_app=1、spark_app=1、teams=1 |
| PostgreSQL 启动控制台 | 启动成功、`admin` 登录成功、菜单含 `/setting/pyflink`、`/flink/pyflink/check` 返回 200 |
| 自增 id | 空表插入 `t_flink_app`/`t_spark_app` 能生成 id（10000 起，避开种子 100000） |
| MySQL | 脚本配对已做静态校验（schema 覆盖全部 data 目标表）；本机未装 MySQL 驱动，未做运行时验证 |
| 控制台 UI | 页面、登录、菜单、PyFlink 校验/构建/发布/取消均通过（H2 与 PG 两种库） |
| CentOS 7 虚拟机（裸机） | StreamPark 3.0.0：`/` 返回 200、`admin/streampark` 登录成功、菜单含 PyFlink 页（元数据库为 Kiri PG 的 `streampark_vm`） |
| CentOS 7 虚拟机（裸机） | SeaTunnel-Web 3.1.0-SNAPSHOT：`/ui/` 返回 200、`admin/admin` 登录成功（`pg` profile） |
| Kiri PostgreSQL 专用库 | `seatunnel_vm`：`pg` profile 自动建 14 张表并写入种子用户；`streampark_vm`：执行修复后的 pgsql 脚本，users=1、menus=97、role_menu=124 |
| Kiri SeaTunnel 引擎 | `http://192.168.10.1:8090/overview` 可达；Web 启动日志显示连接器元数据加载成功（source=46 transform=8 sink=44） |
| 低熵环境 | 修复前登录挂起；覆盖 `securerandom.strongAlgorithms` 后登录 0.4s 返回 |
