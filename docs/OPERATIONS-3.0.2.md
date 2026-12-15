# StreamPark 3.0.2 运行监测与故障恢复演练

对应需求：P2-03（维持模块化单体和单活，监测提交延迟、失败率、构建队列、连接池；演练故障恢复，不强制增加 Redis/Kafka/注册中心，Doris/ES 按需分析）。

## 1. 监测范围

控制台进程内维护指标，不引入额外的中间件或注册中心。指标由 `ConsoleMetrics` 收集，由 `MetricsReportTask` 按固定间隔写入日志，日志行形如：

```
Console metrics: {db.pool.active=2, db.pool.idle=4, db.pool.total=6, db.pool.waiting=0, pyflink.build.failure=0, pyflink.build.latency.count=2, pyflink.build.latency.max_ms=84210, pyflink.build.latency.total_ms=91230, pyflink.build.running=0, submit.failure=1, submit.latency.count=37, submit.latency.max_ms=4210, submit.latency.total_ms=51230, submit.success=36}
```

| 指标 | 含义 | 关注点 |
| --- | --- | --- |
| `submit.latency.count/total_ms/max_ms` | 作业提交次数、累计耗时、最大耗时 | 最大耗时突增说明引擎或上传链路变慢 |
| `submit.success` / `submit.failure` | 提交成功与失败次数 | 失败率 = failure / (success + failure) |
| `pyflink.build.latency.*` | PyFlink 虚拟环境构建次数与耗时 | 构建慢会推迟作业提交 |
| `pyflink.build.running` | 构建队列中是否有构建在执行 | 单活设计下同一时间只有一个构建 |
| `pyflink.build.failure` | 构建失败次数 | 持续失败要检查 Python 环境与依赖源 |
| `db.pool.total/active/idle/waiting` | HikariCP 连接池状态 | `waiting` 持续大于 0 说明连接池偏小或慢查询多 |

上报间隔：`streampark.metrics.report-interval-ms`，默认 300000 毫秒；首次延迟 `streampark.metrics.report-initial-delay-ms`，默认 60000 毫秒。

查看方式：

```shell
# 最近一次指标
grep "Console metrics" logs/streampark-console-service.log | tail -1

# 提交失败增长
grep "Console metrics" logs/streampark-console-service.log | tail -20
```

## 2. 故障恢复演练

演练在单活部署下进行：同一时刻只有一个控制台实例对外服务，恢复手段是重启该实例。下面的步骤已经在本机的容器环境（MySQL 8.4、PostgreSQL 19、HDFS 3.4.3、Flink 2.2.1）验证过基础链路。

### 2.1 数据库不可用

1. 停止数据库容器（`docker stop ai-mysql`）。
2. 观察日志：连接池出现等待线程，提交路径记录失败计数。
3. 恢复数据库（`docker start ai-mysql`）后，控制台重连连接池，提交路径恢复。

结论：数据库是外部依赖，控制台不做本地降级；恢复依赖数据库可用，恢复过程不需要重新部署控制台。

### 2.2 HDFS 不可用

Linux 生产部署先检查以下条件：

- Console 服务进程的 `HADOOP_CONF_DIR` 应指向可读的集群配置目录。核对 `core-site.xml`、`hdfs-site.xml` 和 `fs.defaultFS`；HA 集群使用实际 nameservice，不照搬本机容器名或回环地址。
- JDK 17 启动保留发行脚本 `jvm_opts.sh` 中的 `--add-opens=java.base/jdk.internal.loader=ALL-UNNAMED` 等参数。若服务管理器绕过发行脚本，检查 JVM 实际参数。`BuiltinClassLoader.ucp` 反射失败时先核对此项。
- 使用 Console 运行账号，确认可解析并访问 NameNode、DataNode，在授权的测试子目录上传包含 `lib/` 和 `conf/` 的目录，回读比对文件内容。Windows 测试机的 `NativeIO$Windows.access0` 不作为 Linux 依赖依据。
- 使用 YARN 时另核对 `yarn-site.xml` 的 ResourceManager 地址或 HA 配置，执行 `yarn node -list -all` 检查可用节点，并核对目标队列。HDFS 读写正常不能替代 YARN 提交和恢复测试。


1. 停止 NameNode（`docker stop hdfs-namenode`）。
2. 远端工作区相关的操作（上传作业包、发布 PyFlink 归档）失败，但控制台保持可用。
3. PyFlink 归档发布是 best-effort：发布失败只标记状态，本地归档仍可用于共享文件系统的部署。
4. 恢复 HDFS 后重新构建并发布即可。

注意：宿主机上的 HDFS 客户端需要能到达 DataNode 的数据端口，仅发布 NameNode 端口是不够的；控制台容器使用 host 网络时不受影响。

### 2.3 PyFlink 构建被中断

1. 在控制台触发 `pyflink:build`，随后取消。
2. 取消会终止整个构建进程树，构建状态标记为已取消，本地归档保持上一版本可用。
3. 重新触发构建：构建目录中的旧虚拟环境会被清理，重建成功后新归档原子替换旧归档，旧归档保留为历史版本。

### 2.4 控制台重启

1. 重启控制台实例。
2. 启动后配置由 `SpringConfigurationInitializer` 发布，工作区路径由 `Workspace.verifyInitializedFrom` 校验，配置未就绪时不允许访问工作区。
3. 重建中的 PyFlink 任务不会跨重启恢复：重启后需要重新触发构建，历史归档仍可用于回滚。

### 2.5 引擎侧故障

1. Flink 集群不可用时，提交路径返回失败，`submit.failure` 计数增加。
2. 引擎恢复后重新提交即可，控制台不做自动重试，避免重复提交作业。

## 3. 不做的事

- 不引入 Redis、Kafka 或注册中心：当前的模块化单体加单活部署足以承载当前的规模，新增中间件只增加运维成本。
- 不做 Doris / ES 的分析链路：按需在业务侧接入，不作为控制台的内置依赖。
- 不做跨可用区的自动切换：单活部署下由部署流程负责恢复，控制台只保证状态与数据一致。

## 4. 3.0.2 发行包冒烟步骤

发行包：`dist/apache-streampark-3.0.2-SNAPSHOT-bin.tar.gz`，解压后目录内含 `bin`、`conf`、`lib`、`script`。

### 4.1 准备数据库

用发行包自带的脚本初始化数据库，脚本内置 `use streampark`，如需隔离库名先改写脚本里的库名：

```shell
# MySQL
mysql -uroot -p < script/schema/mysql-schema.sql
mysql -uroot -p < script/data/mysql-data.sql

# PostgreSQL
psql -v ON_ERROR_STOP=1 -d streampark -f script/schema/pgsql-schema.sql
psql -v ON_ERROR_STOP=1 -d streampark -f script/data/pgsql-data.sql
```

### 4.2 准备驱动

MySQL Connector/J 与 Apache 2.0 许可不兼容，不随发行包分发，需自行下载 `mysql-connector-j-8.4.0.jar` 放入 `lib/`；控制台启动时会直接报「driver classes not found」。PostgreSQL 驱动已随包提供（`postgresql-42.7.14.jar`）。

### 4.3 修改 conf/config.yaml

```yaml
server:
    port: 10000            # 端口，与 banner 打印的一致
datasource:
    dialect: mysql         # mysql | pgsql | h2
    username: root
    password: <password>
    url: jdbc:mysql://<host>:3306/streampark?useUnicode=true&characterEncoding=UTF-8&serverTimezone=GMT%2B8
streampark:
    workspace:
        local: /data/streampark/workspace   # 不能放在 $APP_HOME 下
        remote: hdfs:///streampark/
```

### 4.4 启动与自检

```shell
cd apache-streampark-3.0.2-SNAPSHOT-bin
export HADOOP_CONF_DIR=/etc/hadoop/conf      # 需要能访问到 NameNode 与 DataNode
./bin/startup.sh                             # JDK 17 需要 jvm_opts.sh 中的 --add-opens
```

启动成功后依次自检：

```shell
curl -s http://localhost:10000/ | head -5                 # 前端首页
curl -s -X POST http://localhost:10000/passport/signin \
     -d 'username=admin&password=streampark&loginType=PASSWORD'
grep "Console metrics" logs/streampark-console-service.log | tail -1
```

注意：

- JDK 17 必须带 `--add-opens java.base/jdk.internal.loader=ALL-UNNAMED`，否则加载 Hadoop 资源会抛 `InaccessibleObjectException`，控制台无法启动；`bin/jvm_opts.sh` 已包含该参数。
- 宿主机上的 HDFS 客户端必须能连到 DataNode 的数据端口，仅开放 NameNode 端口时上传会失败；控制台与 HDFS 同网络部署不受影响。
- banner 中的版本号来自 jar manifest，端口来自 `conf/config.yaml`，两者与实际运行一致。
