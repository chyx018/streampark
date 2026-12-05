# StreamPark 逻辑部署说明

本文说明本分支（`integration/3.0`，版本 3.0.0）的逻辑架构、部署形态、端口、存储布局、关键配置与验证方法。文中标注「已验证」的内容在本机实际运行过。

## 1. 逻辑架构

```
                         ┌──────────────────────────────┐
  浏览器 (Vue3 + Naive UI) │  Console (Spring Boot 3 + Undertow) │
                         └──────────────┬───────────────┘
                                        │ JDBC
                     ┌──────────────────┼───────────────────┐
                     │                  │                   │
              系统库 H2 / MySQL    本地 workspace        远端 workspace
              作业、环境、菜单      插件、shims、上传       HDFS：作业 jar、
              权限、告警等          资源、构建产物           python/venv.zip
                                        │
                              Flink shims 类加载器
                              (flink-1.18 ~ 2.3)
                                        │
                  ┌─────────────────────┼──────────────────────┐
             YARN 集群              Kubernetes              远程 Standalone
        (application / session)   (session / application)   (REST)
```

核心组件：

| 组件 | 职责 |
|---|---|
| `streampark-console-service` | Web 控制台，登录/权限（Shiro + JWT）、作业管理、环境登记、PyFlink 环境构建 |
| `streampark-common` | 配置模型、workspace 布局、文件系统抽象（`FsOperator`）、工具类、PyFlink 构建与打包工具 |
| Flink shims（1.18–2.3） | 按 Flink 版本隔离的提交与 SQL 客户端实现，`FlinkShimsProxy` 负责类加载 |
| Watchers | `FlinkAppHttpWatcher`、`SparkAppHttpWatcher`、K8s watcher 轮询作业状态并回写数据库 |

## 2. 部署形态

| 形态 | 系统库 | 远端存储 | 适用场景 |
|---|---|---|---|
| 单机评估 | H2（文件库） | 本地路径即可 | 本机体验、功能验证（本文已验证的形态） |
| 生产推荐 | MySQL 或 PostgreSQL | HDFS | 多用户、作业生命周期管理 |
| 容器 | H2/MySQL | HDFS（YARN 场景） | 快速拉起，仓库自带 `docker/docker-compose.yaml` |

三种形态的控制台是同一个进程，差别只在 `conf/config.yaml` 与外部依赖。

## 3. 端口

| 端口 | 用途 |
|---|---|
| 10000 | Console 默认 HTTP 端口（前端页面与 API 同端口） |
| 10002 | 前端 `webapp-v2` 开发服务器端口（仅开发时使用） |

本机自测时 10000 被其他软件占用，容器映射改为 `18000 → 10000`，访问 `http://localhost:18000`。

## 4. 存储布局

`APP_HOME` 为发行包解压目录，包含 `bin/`、`conf/config.yaml`、`lib/`、`temp/`。

本地 workspace（`streampark.workspace.local`）：

| 路径 | 内容 |
|---|---|
| `plugins/` | Flink/Spark 插件与客户端依赖 |
| `client/` | SQL 客户端分发 jar |
| `shims/` | 各 Flink 版本的 shim jar |
| `uploads/` | 用户上传的 jar / `.py` 资源 |
| `python/build/venv` | PyFlink 虚拟环境构建目录 |
| `python/venv.zip` | 构建产物，发布前的本地归档 |
| `workspace/<appId>/lib` | 应用级依赖 |
| `flink/`、`spark/` | 登记后链接的引擎安装目录 |
| `logs/pyflink/build-<id>.log` | PyFlink 构建日志 |
| `backups/`、`savepoints/`、`jars/` | 备份、保存点、应用 jar |

远端 workspace（`streampark.workspace.remote`，YARN 场景为 HDFS）：

- 布局与本地一致；
- YARN application 提交读取远端 `workspace/` 下的 jar 与 `python/venv.zip`；
- PyFlink 构建成功后会主动把归档发布到这里（发布失败不影响构建结论）。

H2 文件库位于 `datasource.h2-data-dir` 下的 `metadata.mv.db`，删除该文件即重置控制台数据。

## 5. 依赖

| 依赖 | 说明 |
|---|---|
| JDK 11+ | 编译与控制台运行；启动脚本 `bin/jvm_opts.sh` 已带 `--add-opens java.base/jdk.internal.loader=ALL-UNNAMED`、`jdk.zipfs/jdk.nio.zipfs=ALL-UNNAMED` |
| Hadoop | YARN 提交与监控需要 `HADOOP_HOME` 或 `HADOOP_CONF_DIR`；纯本地（H2 + 本地 workspace）可不装 |
| Flink 安装 | 支持 1.17–2.3，需要在「Flink 版本」中登记 Flink Home |
| Python 3.8–3.11 | PyFlink 环境构建（`apache-flink` 轮子覆盖范围有限） |
| Docker（可选） | 构建 K8s 作业镜像或本地容器化运行 |

## 6. 关键配置（`conf/config.yaml`）

| 配置 | 说明 |
|---|---|
| `server.port` | 控制台端口，默认 10000 |
| `server.session.ttl` | 登录会话有效期，如 `2h` |
| `datasource.dialect` | `h2` / `mysql` / `pgsql` |
| `datasource.h2-data-dir` | H2 数据目录（默认 `~/streampark/h2-data`） |
| `datasource.url/username/password` | MySQL/PostgreSQL 连接信息 |
| `streampark.workspace.local` | 本地 workspace，必须在 APP_HOME 之外且可写 |
| `streampark.workspace.remote` | 远端 workspace。写 `hdfs:///...` 时必须能解析到 HDFS 默认文件系统；无 Hadoop 配置时改为无 scheme 路径 |
| `streampark.hadoop-user-name` | YARN 提交使用的 HADOOP_USER_NAME |
| `streampark.yarn.http-auth` | YARN 监控认证方式（simple / kerberos） |
| `security.kerberos.*` | Kerberos 登录参数 |

覆盖优先级（从高到低）：JVM 系统属性 > 环境变量 > `config.yaml` > 内置默认值。

## 7. 启动方式

### 7.1 发行包

```shell
# Linux / macOS
bin/startup.sh
# 或
bin/streampark.sh start

# 停止
bin/streampark.sh stop
```

启动前会校验 `streampark.workspace.local` 存在且可读写。

### 7.2 Docker Compose

```shell
docker compose -f docker/docker-compose.yaml up -d
```

默认使用 `apache/streampark:latest` 镜像、H2、端口 `10000:10000`，并挂载宿主机 Docker socket 与 `~/.kube`（用于 K8s 场景）。

### 7.3 本分支本地镜像（已验证）

```shell
# 1) 打包（前端需拷入 console 的 static，或用 -Pwebapp profile 让 Maven 完成）
./mvnw -Pspark -pl streampark-console/streampark-console-service -am -DskipTests package

# 2) 准备构建上下文（Dockerfile 期望 dist/apache-streampark*-*-bin.tar.gz）
mkdir -p docker/dist
cp streampark-console/streampark-console-service/target/apache-streampark-3.0.0-bin.tar.gz docker/dist/

# 3) 构建镜像（若 download.docker.com 不可达，可去掉 Docker CLI 安装层）
docker build -t streampark-local:3.0.0 -f docker/Dockerfile docker

# 4) 运行（Kiri / Docker Desktop 均可）
docker run -d --name streampark-3.0.0 \
  -p 18000:10000 \
  -e TZ=Asia/Shanghai \
  -e DATASOURCE_DIALECT=h2 \
  streampark-local:3.0.0
```

H2 + 本地 workspace 场景不需要 HDFS：把 `conf/config.yaml` 的 `streampark.workspace.remote` 改成无 scheme 路径（例如 `/streampark-remote`），以只读文件挂载覆盖容器内配置即可：

```shell
docker run -d --name streampark-3.0.0 -p 18000:10000 \
  -v C:\path\config.yaml:/streampark/conf/config.yaml:ro \
  streampark-local:3.0.0
```

## 8. 部署检查清单

```shell
# 1) 页面与静态资源
curl -o /dev/null -w "%{http_code} %{content_type}\n" http://localhost:18000/

# 2) 登录
curl -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"streampark","loginType":"PASSWORD"}' \
  http://localhost:18000/passport/signin

# 3) 菜单（teamId 必填，查询参数而非 JSON body）
curl -H "Authorization: <token>" \
  -X POST "http://localhost:18000/menu/router?teamId=100000"

# 4) PyFlink 环境接口
curl -H "Content-Type: application/json" -H "Authorization: <token>" \
  -d '{"pythonHome":"/usr","venvDirectory":".pyflink-venv","requirementsFile":"","pyflinkVersion":""}' \
  http://localhost:18000/flink/pyflink/check
```

首次启动会自动执行 `db/schema-h2.sql` 与 `db/data-h2.sql`，内置账号见《功能使用说明》。

## 9. 常见问题

| 现象 | 原因与处理 |
|---|---|
| 启动报 `Remote workspace uses HDFS but fs.defaultFS is 'file:///'` | 配置了 `hdfs:///` 但容器/主机没有 Hadoop 默认文件系统。提供 `core-site.xml`（`HADOOP_CONF_DIR`），或把 `streampark.workspace.remote` 改为无 scheme 路径 |
| 端口被占用 | 本机 10000 可能被其他软件占用；修改 `server.port` 或调整端口映射 |
| 镜像构建失败于 `download.docker.com` / tini 下载 | 容器内不需要 Docker CLI 时可去掉对应安装层；只保留 JDK、解压发行包 |
| 设置 `JAVA_TOOL_OPTIONS` 后启动报 `requires JDK 11 or later (current: )` | JVM 会先打印 `Picked up JAVA_TOOL_OPTIONS`，打断启动脚本的版本解析；改用 `config.yaml` 覆盖配置 |
| Windows 上 PyFlink 发布到 `file:///` 失败 | Hadoop LocalFileSystem 在 Windows 需要 `HADOOP_HOME` + winutils；生产环境为 Linux 不受影响 |
| 前端页面 404 | 发行包未包含前端静态资源；用 `-Pwebapp` 构建，或在打包前把 `streampark-console-webapp-v2/dist` 拷入 console 的 `src/main/resources/static` |

## 10. 与官方 3.0 的关系

- `dev` 分支与 `apache/streampark:dev` 保持一致，官方升级可直接 fast-forward；
- 本地改动集中在 `integration/3.0`（Spark 3.5+/4.x、Naive UI 前端、PyFlink）；
- 升级流程：fetch upstream → 更新 `dev` → 在 `integration/3.0` 上 merge/rebase，冲突只在整合分支解决。
