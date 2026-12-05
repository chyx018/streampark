<!--
  ~ Licensed to the Apache Software Foundation (ASF) under one or more
  ~ contributor license agreements.  See the NOTICE file distributed with
  ~ this work for additional information regarding copyright ownership.
  ~ The ASF licenses this file to You under the Apache License, Version 2.0
  ~ (the "License"); you may not use this file except in compliance with
  ~ the License.  You may obtain a copy of the License at
  ~
  ~    http://www.apache.org/licenses/LICENSE-2.0
  ~
  ~ Unless required by applicable law or agreed to in writing, software
  ~ distributed under the License is distributed on an "AS IS" BASIS,
  ~ WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  ~ See the License for the specific language governing permissions and
  ~ limitations under the License.
  ~
  -->

Apache StreamPark
==========

[English](README.md) | **简体中文**

<img src="https://streampark.apache.org/image/logo_name.png" alt="StreamPark logo" height="90px" align="right" />

**StreamPark**：一个流处理应用开发框架与云原生实时计算平台。

[![GitHub stars](https://img.shields.io/github/stars/apache/streampark?style=for-the-badge&label=stars)](https://github.com/apache/streampark/stargazers)
[![Latest release](https://img.shields.io/github/v/release/apache/streampark.svg?style=for-the-badge&label=release)](https://github.com/apache/streampark/releases)
[![X Follow](https://img.shields.io/badge/2K%2B-follow?style=for-the-badge&logo=X&label=%40ASFStreamPark)](https://x.com/ASFStreamPark)

## 📊 项目概览

**StreamPark** 是一个用于构建和管理实时流处理应用的开源框架，旨在简化流处理的端到端生命周期。它为 Apache Flink 与 Apache Spark 提供统一的开发框架，并配套一个功能强大的云原生应用管理平台。

StreamPark 让用户能够高效、一致地开发、调试、部署和运维大规模流处理应用。项目原名 StreamX，于 2022 年 8 月更名为 StreamPark，并于 2025 年 1 月成为 Apache 顶级项目（TLP）。

* **流处理应用开发框架**
    * 通过预置 API、连接器与模板简化 Flink 与 Spark 流处理开发。
* **云原生实时计算平台**
    * 提供覆盖开发、部署、监控与运维的一站式实时计算平台。
* **批流统一**
    * 同时支持 Apache Flink 与 Apache Spark，兼顾流处理与批处理。
* **多引擎、多版本支持**
    * 运行并管理多版本的 Flink/Spark 应用。
* **PyFlink 支持**
    * 运行 PyFlink 作业，由 StreamPark 在控制台构建并发布共享虚拟环境。
* **多环境兼容**
    * 支持 Standalone、YARN（Hadoop 2.x/3.x）与 Kubernetes。
* **丰富的生态**
    * 兼容大数据生态组件（如 Apache Flink/Spark/Paimon/Doris）以及 ML/AI 生态。
* **易于使用**
    * 单服务部署，几分钟内即可从零到运行作业。

<img src="https://streampark.apache.org/image/dashboard-preview.png"/>

## 🚀 快速开始

#### 🐳 使用 Docker 体验 StreamPark

```shell 
  docker run -d -p 10000:10000 apache/streampark:latest
```

---

#### 🖥️ 本地快速安装体验

```shell
  curl -L https://streampark.apache.org/quickstart.sh | sh
```
https://github.com/user-attachments/assets/dd7d5a89-bc28-4ccc-9ad5-258925fc4f34

## 🔨 如何构建

```shell
 ./build.sh
```

🗄 如何[开发](https://streampark.apache.org/docs/development/development)

## ⬇️ 下载

请前往[发布页面](https://streampark.apache.org/download)下载 Apache StreamPark 发行版。

## 📚 文档

[官方文档](https://streampark.apache.org/docs/get-started)

- 本分支文档：[逻辑部署说明](docs/deployment-cn.md) · [功能使用说明](docs/usage-cn.md) · [PyFlink 环境管理](docs/pyflink.md)

## 💋 用户案例

各类公司与组织在科研、生产及商业产品中使用 Apache StreamPark。你也在使用本项目吗？[欢迎登记你的公司](https://github.com/apache/streampark/issues/163)！

![Our users](https://streampark.apache.org/image/users.png?20250214)


## 🤝 参与贡献

[![PRs Welcome](https://img.shields.io/badge/PRs-welcome-brightgreen.svg?style=flat-square)](https://github.com/apache/streampark/pulls)

### 🙋 提交 PR 与 Issue

你可以通过[拉取请求（pull requests）](https://github.com/apache/streampark/pulls)或 [Issue](https://github.com/apache/streampark/issues/new/choose) 提交任何想法。

> 如果你是第一次提交 Issue，建议先阅读 [*提问的智慧*](http://www.catb.org/~esr/faqs/smart-questions.html)（**该指南并不为本项目提供实际的支持服务！**）与[如何有效地报告缺陷](http://www.chiark.greenend.org.uk/~sgtatham/bugs.html)。写得好的缺陷报告能帮助我们更好地帮助你！

### 🍻 如何贡献

我们欢迎你的建议、意见（包括批评）、评论与贡献。参见[如何贡献](https://streampark.apache.org/community/submit_guide/submit_code)与[代码提交指南](https://streampark.apache.org/community/submit_guide/code_style_and_quality_guide)。

感谢所有已经为 Apache StreamPark 做出贡献的人！

## 💬 联系我们

通过以下邮件列表联系我们。

| 名称                                                          | 邮件列表                                                                                                                                                                                   | 
|:--------------------------------------------------------------|:-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [dev@streampark.apache.org](mailto:dev@streampark.apache.org) | [订阅](mailto:dev-subscribe@streampark.apache.org)、[退订](mailto:dev-unsubscribe@streampark.apache.org) 、[归档](http://mail-archives.apache.org/mod_mbox/streampark-dev/) |


## 💿 社交媒体

- [X（原 Twitter）](https://twitter.com/ASFStreamPark)
- [知乎](https://www.zhihu.com/people/streampark)（中文）
- [bilibili](https://space.bilibili.com/455330087)（中文）
- 微信公众号（中文，扫码关注）

<img src="https://streampark.apache.org/image/wx_qr.png" alt="Join the Group" height="300px"><br>


## 📜 许可证

基于 [Apache License, Version 2.0](LICENSE) 授权。
