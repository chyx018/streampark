# StreamPark 功能使用说明

面向本分支（`integration/3.0`）控制台的使用说明。PyFlink 相关流程已在实际运行的控制台中验证，其余为控制台既有能力的说明。

## 1. 登录与账号

访问控制台地址（默认 `http://localhost:10000`），使用初始化数据内置的账号登录：

| 账号 | 密码 | 类型 | 说明 |
|---|---|---|---|
| `admin` | `streampark` | ADMIN | 拥有全部权限，不受团队权限限制 |
| `test1` | `streampark` | 普通用户 | 默认团队 developer，测试团队 team admin |
| `test2` | `streampark` | 普通用户 | 默认团队 developer |
| `test3` | `streampark` | 普通用户 | 测试团队 developer |

登录接口为 `POST /passport/signin`，请求体需带 `loginType`（`PASSWORD` / `LDAP` / `SSO`）。登录后所有接口使用请求头 `Authorization: <token>`。

## 2. 菜单与权限

| 分组 | 页面 | 说明 |
|---|---|---|
| Apache Flink | 作业管理 | Flink 作业的创建、启动、停止、保存点、备份回滚等 |
| Apache Flink | Flink 版本 | 登记 Flink 安装目录（Flink Home） |
| Apache Flink | 集群管理 | 登记 YARN Session / Kubernetes Session / 远程 Standalone 集群 |
| Apache Spark | 作业管理 / Spark 版本 | Spark 作业管理 |
| 资源中心 | 项目管理 / 资源上传 / 变量管理 | 资源上传后才能在作业中引用 |
| 设置中心 | 环境设置 / 告警设置 / YARN 队列 / Flink 网关 / 扩展链接 | 平台级配置 |
| 设置中心 | **PyFlink 环境** | Python 环境校验与 venv 构建（见第 4 节） |
| 系统管理 | 用户 / 角色 / 团队 / 成员 / 秘钥 | 账号与团队资源隔离 |

团队权限说明：非 ADMIN 用户的权限来自其在团队中的角色映射；页面与按钮级权限都由菜单数据控制。本分支新增的两个权限点：

| 权限 | 作用 |
|---|---|
| `pyflink:view` | 校验 Python 环境、轮询构建状态、查看归档就绪情况 |
| `pyflink:build` | 构建与取消 venv 构建 |

内置种子的分配：developer 拥有 `pyflink:view`，team admin 拥有 `pyflink:view` + `pyflink:build`。

## 3. 引擎登记与资源准备

1. **Flink 版本**：登记 Flink 安装目录。控制台通过 shims 支持 Flink 1.17–2.3，同一实例可以登记多个版本。
2. **集群管理**：如需 YARN Session / Kubernetes Session / 远程 Standalone，先登记集群。
3. **资源上传**：上传统一的作业资源（jar 或 `.py`），在创建作业时选择「资源来源 → 上传」。

## 4. PyFlink 环境（重点）

PyFlink 作业依赖一个实例级的 Python 虚拟环境，由控制台统一构建与发布。

### 4.1 校验

进入 **设置中心 → PyFlink 环境**，填写：

| 字段 | 说明 |
|---|---|
| Python Home | 控制台主机上的 Python 安装目录，例如 `/usr` 或 `/opt/python3.11` |
| 虚拟环境目录 | 仅用于命令预览（构建实际输出到 workspace 下） |
| requirements.txt | 可选，构建时执行 `pip install -r` |
| PyFlink 版本 | 可选，为空时只创建 venv，不安装 `apache-flink` |

点击「校验并生成命令」后，页面展示：

- Python 可执行文件路径；
- 提交作业时应配置的 `python.executable`（`venv.zip/venv/bin/python3`）；
- 本地归档与远端归档是否就绪；
- requirements 文件是否存在；
- 将要执行的命令。

### 4.2 构建

点击「构建 venv」：

- 构建在后台执行，页面每 3 秒刷新，运行中可「取消构建」；
- 同一时刻只允许一个构建（都写同一个归档）；
- 构建前会删除旧环境，但仅当目录中有 `pyvenv.cfg` 时执行，避免误删；
- 归档先写临时文件再原子替换，提交路径不会读到半成品；
- 完整日志同时写入 `<本地 workspace>/logs/pyflink/build-<id>.log`；
- 成功后自动发布到远端 workspace 的 `python/venv.zip`。发布失败不影响构建结论，页面会显示失败原因。

### 4.3 创建 PyFlink 作业

进入 **Apache Flink → 作业管理 → 添加**：

1. 作业类型选择 `PYFLINK`；
2. 部署模式只保留 **standalone** 与 **yarn-application**，其余模式会置灰；若当前选中的模式不受支持，会自动切换到 yarn-application；
3. 动态参数会自动预填（已有内容不覆盖）：

   ```
   -Dpython.executable=venv.zip/venv/bin/python3
   -Dpython.client.executable=venv.zip/venv/bin/python3
   ```

4. 资源来源选择「上传」，选择已上传的 `.py` 文件；无需填写主类。

> 为什么是 `venv.zip/venv/bin/python3`：Flink 会把 `python.archives` 指向的归档解压到以归档名命名的目录，venv.zip 内的 `venv/bin/python3` 因此变为 `venv.zip/venv/bin/python3`。

### 4.4 启动与查看

- YARN application 提交前会检查远端 workspace 中是否存在 `python/venv.zip`，缺失时给出明确提示；
- 作业详情页的 PyFlink 区块显示 Python 脚本与已配置的 `python.executable`；
- 支持的模式：`standalone`（要求与控制台共享文件系统）、`yarn-application`；
- 不支持：`yarn-per-job`、`yarn-session`、`kubernetes-session/application`（提交时直接报错并说明原因）。

## 5. 作业创建字段说明

| 字段 | 说明 |
|---|---|
| 作业名 / 标签 / 描述 | 基本信息 |
| 作业类型 | `JAR` / `SQL` / `PYFLINK` |
| 部署模式 | standalone、yarn application、yarn session、kubernetes session、kubernetes application、yarn per-job（已废弃） |
| Flink 版本 | 从已登记的环境中选择 |
| 资源来源 | 项目构建 / 资源上传 |
| 主类 | JAR 作业必填（PYFLINK、SQL 不需要） |
| 程序参数 | 传给作业 main 的参数 |
| 并行度 / Slot / 重启次数 | 运行参数 |
| 动态参数 | 每行一个 `-Dkey=value`，会与应用配置合并 |
| JM / TM / 总内存选项 | 资源规格 |
| 检查点失败策略 / 告警 / 恢复策略 | 运维相关 |

## 6. 作业生命周期

作业管理列表提供启动、停止、取消、保存点触发、备份回滚、发布、复制、删除等操作，按钮是否可用由团队权限与作业状态共同决定。这些能力属于控制台既有功能，本分支未改动。

## 7. 接口示例

```shell
# 登录
TOKEN=$(curl -s -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"streampark","loginType":"PASSWORD"}' \
  http://localhost:10000/passport/signin | jq -r .data.token)

# 校验 PyFlink 环境
curl -s -H "Content-Type: application/json" -H "Authorization: $TOKEN" \
  -d '{"pythonHome":"/usr","venvDirectory":".pyflink-venv","requirementsFile":"","pyflinkVersion":""}' \
  http://localhost:10000/flink/pyflink/check

# 启动构建
curl -s -H "Content-Type: application/json" -H "Authorization: $TOKEN" \
  -d '{"pythonHome":"/usr","requirementsFile":"","pyflinkVersion":"","buildDirectory":""}' \
  http://localhost:10000/flink/pyflink/build

# 轮询状态
curl -s -H "Authorization: $TOKEN" http://localhost:10000/flink/pyflink/build/status

# 取消构建
curl -s -X POST -H "Authorization: $TOKEN" http://localhost:10000/flink/pyflink/build/cancel
```

## 8. 限制与排错

| 现象 | 说明 |
|---|---|
| 构建按钮不可用 / 返回无权限 | 当前用户角色没有 `pyflink:build`；developer 只有 `pyflink:view` |
| `pip install apache-flink` 失败 | Python 版本不在 `apache-flink` 轮子覆盖范围（建议 3.8–3.11），或网络不可达；查看 `logs/pyflink/build-<id>.log` |
| 构建成功但「发布失败」 | 远端 workspace 不可写或 HDFS 不可达；共享本地文件系统的部署仍可使用本地归档 |
| YARN 提交报 `python/venv.zip file does not exist` | 归档尚未发布到远端 workspace，重新构建并确认发布成功 |
| 重复点击构建提示已在运行 | 同一时刻只允许一个构建，等待或取消当前构建 |
| 单个构建超时 | 每条命令 30 分钟上限，超时会强制结束 |
| 不想重新下载依赖 | 归档是全局共享的，修改 Python 版本或 requirements 后才需要重建 |

## 9. 已验证的功能范围

本机实际运行验证过：登录、菜单（含 PyFlink 页面）、`/flink/pyflink/check`、异步构建、构建状态轮询、取消构建、发布到远端 workspace、developer 只读/team admin 可构建的权限切分。作业的真实提交需要可用的 Flink 集群，未在本机验证。
