<!--
  Licensed to the Apache Software Foundation (ASF) under one
  or more contributor license agreements.  See the NOTICE file
  distributed with this work for additional information
  regarding copyright ownership.  The ASF licenses this file
  to you under the Apache License, Version 2.0 (the
  "License"); you may not use this file except in compliance
  with the License.  You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

  Unless required by applicable law or agreed to in writing,
  software distributed under the License is distributed on an
  "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
  KIND, either express or implied.  See the License for the
  specific language governing permissions and limitations
  under the License.
-->

# StreamPark 3.0（fork）隔离环境编译打包手册

> 适用范围：本仓库 `chyx018/streampark` fork（`branch-3.0` 派生分支），Windows + PowerShell。
> 本手册中的环境参数、命令、报错均为本机实测结果；凡"未实测"处已显式标注。

---

## 0. 结论速览

隔离环境（无外网）的正确做法只有一条主线：**在联网机器上把整个构建"跑通并落下所有缓存"，再把缓存整包搬进隔离机，隔离机只做编译打包（不再联网）**。

```powershell
# 联网机（预热 + 出货）
cd D:\code\streampark
.\mvnw.cmd -s D:\build\maven-settings.xml -Pshaded,webapp,dist -DskipTests -Dspotless.skip=true clean install

# 隔离机（纯离线，不碰 node/pnpm）
cd D:\code\streampark
.\mvnw.cmd -o -Dmaven.repo.local=D:\m2repo -Pshaded,dist -DskipTests -Dspotless.skip=true clean install
```

产物：`dist\apache-streampark-3.0.0-bin.tar.gz`
核心原始 jar：`streampark-console\streampark-console-service\target\streampark-console-service-3.0.0.jar`

---

## 1. 构建前必须处理的两个源码问题（已实测，会直接失败）

### 1.1 `org.apache.streampark.common.constants` 包缺失 → 编译失败

```
[ERROR] ConfigUtils.java:[21,46] 程序包org.apache.streampark.common.constants不存在
[ERROR] RedisClient.java:[111,54] 找不到符号 变量 Constants
[ERROR] InternalConfigHolder.java:[147,31] 找不到符号 变量 Constants
```

实测事实：

- 全仓库引用旧包 `org.apache.streampark.common.constants` 的源文件 **10 个**，`Constants.*` 引用 **81 处**（`streampark-common`、`streampark-flink-connector-*`、`streampark-spark-client-api` 均有）。
- 该 fork 把常量类迁到了新包：`streampark-common\src\main\java\org\apache\streampark\common\configuration\Constants.java`。
- `dev` 与 `branch-3.0` 两个分支都不存在旧包路径，`git ls-files` 也为空 → 属于 fork 改造遗留，**不是环境问题**。

处理方式（二选一，先做掉再打包）：

- 方案 1（改引用，推荐）：把 10 个文件的 `import org.apache.streampark.common.constants.Constants;` 改为 `import org.apache.streampark.common.configuration.Constants;`。
- 方案 2（加兼容层）：在 `streampark-common\src\main\java\org\apache\streampark\common\constants\` 新增一个 `Constants`，内容委托到 `configuration.Constants`（注意 `streampark-common` 之外的模块也需要能解析到同类引用）。

> 改动前先确认你要的分支语义；本手册其余步骤不依赖此项的哪种实现。

### 1.2 Spotless 格式校验失败 → 校验阶段中断

```
[ERROR] Failed to execute goal com.diffplug.spotless:spotless-maven-plugin:2.27.2:check (spotless-check)
[ERROR]     src\main\java\org\apache\streampark\common\util\PyFlinkEnvBuilder.java
```

`spotless:check` 在 `validate` 阶段就会执行，fork 代码缩进与项目 formatter 不一致即失败。两种处理：

- 只想打包：加 `-Dspotless.skip=true`（本手册主线做法，不改源码）。
- 要合规：先 `.\mvnw.cmd spotless:apply` 再构建（会改写源码，独立提交）。

---

## 2. 工具链（版本与实测路径）

| 组件 | 要求 | 本机实测 | 说明 |
| --- | --- | --- | --- |
| JDK | 8/11/17 均可 | `D:\tools\java\jdk-17.0.21` | 项目 `project.build.jdk=11`，JDK 17 编译 `--release 11` 正常；`JAVA_HOME` 必须指向 JDK 而非 JRE |
| Maven | 3.8.4（由 wrapper 固定） | `.mvn\wrapper\maven-wrapper.properties` → `apache-maven-3.8.4-bin.zip` | 首次执行 `mvnw.cmd` 会联网下载 wrapper jar + Maven 发行版，隔离机必须预置 |
| Git | 仅用于取分支 | `C:\Users\19148\.qoder\bin\git\cmd\git.exe` | 本机系统 PATH 无 git；**构建本身不需要 git**，直接拷源码即可 |
| Node/pnpm | 仅 `-Pwebapp` 需要 | 未安装 | `frontend-maven-plugin 1.12.1` 自动下载 `node v20.19.0` + `pnpm 10.33.0` 到 `streampark-console\streampark-console-webapp-v2\node` |

隔离机只需：**JDK + 一份预热好的 Maven 本地仓库 + 源码（含前端 `dist` 或 `static`）**。

---

## 3. 联网机：预热（一次性）

### 3.1 准备 Maven 镜像（实测必要）

`repo.maven.apache.org` 直连实测约 **5–10 kB/s**，阿里云 `https://maven.aliyun.com/repository/public` 实测约 **1 MB/s（约 6 倍）**。首次构建要从零下载上千个 jar，必须换镜像。

新建 `D:\build\maven-settings.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<settings xmlns="http://maven.apache.org/SETTINGS/1.0.0"
          xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
          xsi:schemaLocation="http://maven.apache.org/SETTINGS/1.0.0 https://maven.apache.org/xsd/settings-1.0.0.xsd">
  <mirrors>
    <mirror>
      <id>aliyun-public</id>
      <name>Aliyun public mirror</name>
      <mirrorOf>central</mirrorOf>
      <url>https://maven.aliyun.com/repository/public</url>
    </mirror>
  </mirrors>
</settings>
```

> 该文件独立存放、用 `-s` 传入，**不改动** `%USERPROFILE%\.m2\settings.xml`，对机器无副作用。

### 3.2 执行完整构建（把前后端、所有 profile 都跑一遍）

```powershell
cd D:\code\streampark
.\mvnw.cmd -s D:\build\maven-settings.xml -Pshaded,webapp,dist -DskipTests -Dspotless.skip=true clean install *> D:\build\build.log
```

要点（PowerShell 特有，实测踩过）：

- profile 参数**必须加引号**：`.\mvnw.cmd -Pshaded,webapp,dist ...` 会报 `参数列表中缺少参量`，写成 `"-Pshaded,webapp,dist"`。
- 日志用 `*>` 重定向；`> log 2>&1` 在 PowerShell 里不成立。
- `-Pshaded,webapp,dist` 等价于官方 `build.sh` 的三个 profile：
  - `shaded`：把 `streampark-shaded` 打进 reactor；
  - `webapp`：`frontend-maven-plugin` 构建 `streampark-console-webapp-v2`，并把 `dist` 拷到 `streampark-console-service\src\main\resources\static`；
  - `dist`：把 `package` 产出的 `apache-streampark-3.0.0-bin.tar.gz` 复制到仓库根部 `dist\`。
- 若想跳过所有静态检查（Checkstyle/RAT/Spotless/javadoc/测试）：额外加 `-Pfast`。

**关键点：这一步必须在联网机成功跑完一次。** 之后 `%USERPROFILE%\.m2\repository` 才包含全部依赖与插件（比 `dependency:go-offline` 可靠，后者会漏插件和 dynamic 解析）。

### 3.3 收集离线资产

在 `D:\build\offline\` 下准备如下内容：

| 序号 | 来源 | 用途 | 必需 |
| --- | --- | --- | --- |
| 1 | `%USERPROFILE%\.m2\repository` 整个目录 | 全部依赖 + 插件 | 是 |
| 2 | `%USERPROFILE%\.m2\wrapper\dists` | Maven 3.8.4 发行版（供 `mvnw.cmd` 复用） | 是* |
| 3 | 仓库内 `.mvn\wrapper\maven-wrapper.jar` | wrapper 自身（首次执行后生成） | 是* |
| 4 | `streampark-console\streampark-console-webapp-v2\dist` | 前端产物（方案 A 需要） | 见 §4 |
| 5 | `streampark-console\streampark-console-service\src\main\resources\static` | 已被 `-Pwebapp` 写入的前端静态资源 | 见 §4 |
| 6 | `streampark-console\streampark-console-webapp-v2\node`、`node_modules`、pnpm store | 仅方案 B 需要 | 否 |
| 7 | 已解压的 `apache-maven-3.8.4`（可选） | 绕过 wrapper，直接 `mvn.cmd` | 否 |

\* 若隔离机不打算用 `mvnw.cmd`，而是直接用 7 号里的 `mvn.cmd`，则 2、3 可省。

打包命令示例：

```powershell
New-Item -ItemType Directory -Force D:\build\offline | Out-Null
Copy-Item -Recurse -Force "$env:USERPROFILE\.m2\repository" D:\build\offline\repo
Copy-Item -Recurse -Force "$env:USERPROFILE\.m2\wrapper"    D:\build\offline\wrapper
Compress-Archive -Force -Path D:\build\offline\* -DestinationPath D:\build\streampark-offline-assets.zip
```

同时把**当前源码树**（去掉 `target`、`.git` 可选）一并带走：

```powershell
Compress-Archive -Force -Path D:\code\streampark -DestinationPath D:\build\streampark-src.zip
```

---

## 4. 隔离机：两种可行方案

### 方案 A（推荐）：隔离机零 Node，只用 Maven

原理：前端在联网机上已经构建完，产物留在 `streampark-console\streampark-console-service\src\main\resources\static`（`webapp` profile 的 `maven-resources-plugin` 直接写到这里）。隔离机不再启用 `webapp` profile，因此完全不需要 node/pnpm 和 npm 私服。

前置：源码包中必须包含 `src\main\resources\static`（`-Pwebapp` 跑过就有）。

```powershell
# 1) 还原缓存
New-Item -ItemType Directory -Force "$env:USERPROFILE\.m2" | Out-Null
Copy-Item -Recurse -Force D:\offline\repo    "$env:USERPROFILE\.m2\repository"
Copy-Item -Recurse -Force D:\offline\wrapper "$env:USERPROFILE\.m2\wrapper"

# 2) 离线构建
cd D:\code\streampark
.\mvnw.cmd -o "-Dmaven.repo.local=$env:USERPROFILE\.m2\repository" "-Pshaded,dist" "-DskipTests" "-Dspotless.skip=true" clean install *> D:\build\build-offline.log
```

### 方案 B：隔离机上还要重新构建前端

需要额外带上 `streampark-console-webapp-v2\node`（含 node+pnpm）、`node_modules`、pnpm store（`%LOCALAPPDATA%\pnpm\store`），并防止 pnpm 联网：

```powershell
$env:npm_config_offline = "true"
$env:npm_config_store_dir = "D:\offline\pnpm-store"
cd D:\code\streampark
.\mvnw.cmd -o "-Pshaded,webapp,dist" "-DskipTests" "-Dspotless.skip=true" clean install
```

> 方案 B 的 pnpm 离线行为与 store 一致性相关，属**未实测**路径；能选方案 A 就不要选 B。

### 4.1 离线仓库首次使用若报 "Artifact not found"

`_remote.repositories` 记录的是下载时的仓库 id（如 `aliyun-public`），与隔离机设定不一致时 Maven 会认为需要重新下载。清理一次即可（只作用于仓库副本）：

```powershell
Get-ChildItem "$env:USERPROFILE\.m2\repository" -Recurse -Include _remote.repositories,*.lastUpdated |
  Remove-Item -Force
```

---

## 5. 产物与验收

| 产物 | 路径 | 说明 |
| --- | --- | --- |
| 发行包 | `dist\apache-streampark-3.0.0-bin.tar.gz` | 需 `-Pdist` |
| 控制台可执行 jar | `streampark-console\streampark-console-service\target\streampark-console-service-3.0.0.jar` | Spring Boot 主程序 |
| 各模块 jar | `*\<module>\target\*.jar` | |

验收（Windows 无 tar 时用 7-Zip，或 `tar -tf` 若系统已带 bsdtar）：

```powershell
tar -tf dist\apache-streampark-3.0.0-bin.tar.gz | Select-Object -First 30
# 期望看到 bin/、conf/、lib/、plugins/、script/ 等
```

进 tar 里的目录应包含 `apache-streampark-3.0.0-bin\`，且 `lib\` 内有 `streampark-console-service-3.0.0.jar`。

---

## 6. 排错速查

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| `git 不是内部或外部命令` | 系统 PATH 无 git | 用绝对路径 `C:\Users\19148\.qoder\bin\git\cmd\git.exe`；构建不需要 git |
| PowerShell `参数列表中缺少参量` | `-Pshaded,webapp,dist` 被当作 PowerShell 参数 | 参数加引号 `"-Pshaded,webapp,dist"` |
| `Could not resolve dependencies` / 下载卡在几 kB/s | 直连 Maven Central | 用 §3.1 镜像；离线机加 `-o` 并用本地仓库 |
| `spotless-maven-plugin ... check` 失败 | fork 代码未按 formatter 格式化 | `-Dspotless.skip=true` 或 `spotless:apply` |
| `程序包org.apache.streampark.common.constants不存在` | fork 迁移了常量类但旧引用未改 | 见 §1.1 |
| `Unable to download node` / pnpm 报网络错误 | 隔离机没有 node/pnpm 私服 | 改用方案 A（`-Pshaded,dist`） |
| `Cannot run program "pnpm"` | `webapp` profile 需要 pnpm | 同上，或按方案 B 预置 `node` 目录 |
| 发行包缺前端页面 | 未启用 `webapp` 且 `src/main/resources/static` 为空 | 从联网机拷 `static`；或启用 `webapp` 方案 B |
| Maven wrapper 卡住下载发行版 | `~/.m2/wrapper/dists` 缺失 | 拷 `wrapper` 目录，或改用解压好的 `apache-maven-3.8.4\bin\mvn.cmd` |
| `clean` 后 `static` 消失 | 不会发生 | `clean` 只删 `target`；但 `git clean -xdf` 会删掉未跟踪的 `static`，注意 |

---

## 7. 附：命令速查

```powershell
# 只看后端（最快，需已可编译）
.\mvnw.cmd -s D:\build\maven-settings.xml "-Pshaded" "-DskipTests" clean install

# 后端 + 发行包（不含前端构建）
.\mvnw.cmd -s D:\build\maven-settings.xml "-Pshaded,dist" "-DskipTests" "-Dspotless.skip=true" clean install

# 全量（后端 + 前端 + 发行包）
.\mvnw.cmd -s D:\build\maven-settings.xml "-Pshaded,webapp,dist" "-DskipTests" "-Dspotless.skip=true" clean install

# 跳过所有检查的快速构建
.\mvnw.cmd -s D:\build\maven-settings.xml "-Pfast,shaded" clean install

# 从失败模块继续（不要加 clean）
.\mvnw.cmd -s D:\build\maven-settings.xml "-Pshaded,dist" "-DskipTests" "-Dspotless.skip=true" install -rf :streampark-common

# 格式修复
.\mvnw.cmd spotless:apply
```

---

## 8. 未实测项（使用前请自行确认）

1. **完整构建跑通**：本机执行到 `streampark-common` 因 §1.1 编译错误中断，尚未产出过 `dist\apache-streampark-3.0.0-bin.tar.gz`。修掉 §1.1 后再按 §3.2 复跑一次，才算真正验证。
2. **方案 B 的 pnpm 离线**：`npm_config_offline` 与 store 一致性未验证。
3. **隔离机验收**：`tar` 命令依赖 Windows 自带的 bsdtar（Win10+ 一般有）。
