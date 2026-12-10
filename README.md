# CareContinuo 诊程桥

CareContinuo 面向单院多科室的门诊和出院随访。患者可以从同一工作台处理预约、查看医护确认的随访安排，并在复诊后收到核实结果。医护从草稿回到出院资料原文，核对后再派发。运营可以处理放号、停诊及后续联络。

**本页安装说明对应 [v0.1.6](https://github.com/W205614/CareContinuo/releases/tag/v0.1.6)，镜像平台为 Linux amd64。** 本版本用于个人日常使用、合成演示和合成预生产。

[快速开始](#快速开始) · [完整随访体验](#完整随访体验) · [新版前端实拍](#新版前端实拍) · [架构与代码入口](#架构与代码入口) · [开发与验收](#开发与验收)

## 可以做什么

| 使用者 | 实际能力 |
| --- | --- |
| 患者 | 预约、退改约和签到，查看已派发的随访、检查进展及站内消息。符合要求的复诊时段无号时可申请协助或候补，收到提醒后自行确认预约。 |
| 医生与随访人员 | 完成模拟接诊，登记合成出院资料，手工录入或导入 UTF-8 文本及带文本层的 PDF。起草和审核随访，处理科内转派及院内跨科室交接，查看原文出处、版本差异与受影响的复诊预约。 |
| 运营与管理员 | 按科室放号，预览停诊影响，分派回电、记录联络结果并查看通知补发进度。合成预生产支持维护科室、人员岗位及随访交接。 |

日常启动默认使用人工随访。按下文配置真实模型后，Agent 从本次授权的资料片段提取原文明确写出的复诊安排或待跟进检查，并返回逐字引用。Java 核对资料版本和出处，医护确认后安排才对患者生效。目前使用站内通知和合成医疗数据。 [外部系统接入边界](docs/P2外部系统接入.md)

## 快速开始

### 前置条件

准备 Git、Docker 和支持 `!reset` 与 `up --wait` 的 Docker Compose。公开镜像用于 Linux amd64，已在 Windows x64 的 Docker Desktop（Linux 容器）上验收。ARM64 和 macOS 未单独验收。镜像路线需要能访问 GitHub 与 GHCR。源码构建还需能从 Docker Hub、Alpine 软件源和语言依赖仓库下载构建输入。

| 路线 | 何时使用 |
| --- | --- |
| [拉取 v0.1.6 镜像](#拉取-v016-镜像) | 直接体验固定版本，免去应用镜像构建 |
| [从源码构建](#从源码构建) | 在发布 Tag 上自行构建，或修改检出的源码 |
| [宿主开发](CONTRIBUTING.md#宿主源码开发) | 使用 Vite 热更新、Java 断点或独立调试 Agent |

### 配置

本机合成演示可直接使用默认配置，首次启动自动建库并创建演示账号。两条路线使用独立的数据库卷，默认均监听 `127.0.0.1:18080`。需要改端口时，在运行启动命令的终端设置 `CARE_WEB_PORT`。例如 PowerShell 使用 `$env:CARE_WEB_PORT = '18082'`，POSIX shell 使用 `export CARE_WEB_PORT=18082`。

`CARE_DB_PASSWORD` 和 `CARE_DEMO_PASSWORD` 可在初始化前覆盖本机合成库的数据库密码和演示账号密码。人工随访可直接体验。希望启用 Agent 时，再按[可选真实模型](#可选真实模型)配置密钥文件与模型名。

### 启动

#### 拉取 v0.1.6 镜像

从空目录开始。源码标签固定镜像构建时的源码及 `compose.yaml`。在 Windows PowerShell 中可用 `curl.exe` 执行下载命令。 [v0.1.6 发布页](https://github.com/W205614/CareContinuo/releases/tag/v0.1.6)

```sh
git clone --branch v0.1.6 --depth 1 https://github.com/W205614/CareContinuo.git CareContinuo-v0.1.6
cd CareContinuo-v0.1.6
curl -fL https://github.com/W205614/CareContinuo/releases/download/v0.1.6/compose.release.yaml -o compose.release.yaml
docker compose -p carecontinuo-image -f compose.yaml -f compose.release.yaml pull
docker compose -p carecontinuo-image -f compose.yaml -f compose.release.yaml up --no-build --wait
```

启动服务包括 `web`、`api`、`agent` 和 `postgres`。覆盖文件按摘要固定三个应用镜像及 PostgreSQL 17.12 数据库镜像。数据库镜像从固定摘要的官方 Alpine 镜像构建，更新 OpenSSL 和 libxml2 系统包。API 启动时应用 Flyway V19 及尚未应用的旧迁移。API 内含 Tomcat 11.0.29。 [镜像摘要和第三方材料](https://github.com/W205614/CareContinuo/releases/tag/v0.1.6) · [images.json](https://github.com/W205614/CareContinuo/releases/download/v0.1.6/images.json)

#### 从源码构建

```sh
git clone --branch v0.1.6 --depth 1 https://github.com/W205614/CareContinuo.git CareContinuo
cd CareContinuo
docker compose -p carecontinuo-source up --build --wait
```

Compose 按当前检出的文件构建应用和数据库镜像。本机已有源码改动时，可在相应仓库根目录直接运行最后一行。

### 访问

打开 [http://127.0.0.1:18080](http://127.0.0.1:18080)。[状态接口](http://127.0.0.1:18080/api/v1/status)返回 `{"service":"carecontinuo","status":"ready"}` 后即可登录。新演示库的下列账号共用演示密码 `demo-care-2026`，仅用于本机合成环境。

| 账号 | 界面身份 | 本次任务 |
| --- | --- | --- |
| `operations` | 排班运营 | 为陈医生开放号源 |
| `followup` | 林随访员 | 登记出院资料、起草、送审、核实 |
| `doctor` | 陈医生 | 审核、派发和模拟接诊 |
| `patient-a` | 患者甲 | 收消息、预约复诊、签到、反馈 |

### 首次使用

1. 用 `operations` 登录「排班与放号」，选择陈医生，将开始时间设为一小时后、结束时间设为两小时后，号源数量填 1，点击「开放号源」。
2. 用 `patient-a` 登录，在「预约挂号」找到该时段，点击「预约此时段」。打开「我的预约」，确认状态为「已预约」。
3. 在这条记录点击「取消预约」并确认。记录变为「已取消」，该时段恢复一个号源。完整的出院、审核和复诊流程见下节。

### 常见问题

- **页面打不开。** 如果设置过 `CARE_WEB_PORT`，用该端口访问。镜像路线在检出目录运行 `docker compose -p carecontinuo-image -f compose.yaml -f compose.release.yaml ps`，检查四个服务是否健康。同一命令将 `ps` 换成 `logs api postgres web` 可查看初始化和就绪日志。
- **源码构建卡在下载。** 若 `apk` 获取索引失败，或 Maven 报 `Remote host terminated the handshake`，检查 Docker 构建环境到 Alpine 软件源和 Maven Central 的 TLS 和代理配置。只想体验正式版本时，可使用上面的固定摘要镜像。
- **重启后看不到先前的记录。** 核对项目名和原数据库卷，再按[停止与数据](#停止与数据)操作。

## 完整随访体验

以下以患者甲的**合成出院复诊**为例。完成出院资料登记后即可起草，无需先走一次普通门诊。手工路线无需模型密钥。在不同浏览器会话分别登录角色，或每步切换账号。

1. **运营放号。** 在「排班与放号」选择陈医生（全科门诊），将开始时间设在约 45–60 分钟后，结束时间比开始晚 1 小时，号源数量填 2，点「开放号源」。记下该时段的北京时间日期。系统在开诊前 30 分钟关闭预约入口。
2. **随访员登记出院资料。** 在「随访工作台」展开「登记合成出院记录」，选择全科门诊，填写合成患者编号 `DEMO-A` 和姓名「患者甲」，再填入出院日期及唯一记录编号，例如 `DEMO-REVISIT-001`，然后登记。选中这条诊疗记录，展开「导入和更正资料」，以「合成出院小结」为标题录入「本记录仅用于合成演示。请在约定日期到全科门诊复诊。」，点「保存资料版本」。
3. **提交草稿并审核派发。** 在「新建随访草稿」选择陈医生与「复诊」，填事项标题「合成出院复诊体验」、全科门诊，以及与开放时段同日的复诊起止日期。选择晚于就诊时间的独立完成期限，填写安排内容，勾选刚录入的资料出处，保存并「提交审核」。陈医生从「工作待办」打开该任务，点击「定位原文」核对内容和日期，依次点「审核通过」和「派发随访」。
4. **患者查看通知并预约。** 等后台任务生成站内消息，患者甲从「站内消息」点「查看随访安排」。在随访详情选择符合日期和科室要求的时段，点「预约复诊」。在「复诊预约记录」确认显示「已预约」，也可在「我的预约」查到同一笔。
5. **签到并完成模拟接诊。** 到开诊前 15 分钟至开诊后 15 分钟的签到窗口，患者甲从「我的预约」签到。陈医生在「接诊列表」选择该预约，点「开始接诊」「录入接诊结果」，填写合成记录并「确认完成」。原随访可看到关联接诊完成。
6. **患者反馈，随访员核实。** 患者甲从随访详情点「填写反馈或联系医护」，选「已完成」并提交合成反馈。随访员打开原任务，点「核实结果」，在「核实依据」选择刚完成的接诊，填写处理依据并确认。患者重新打开随访，能看到「医护已核实」和关联复诊接诊记录。

### 可选真实模型

将模型密钥保存在本机文件中。以下命令以只读方式挂载该文件，请求模型时仅使用合成资料。`OPENAI_MODEL` 默认是 `gpt-6.2-sol`，可按账号可用的模型调整。

**发布镜像路线**在拉取镜像的 Tag 目录中执行。保留 `compose.release.yaml` 的固定镜像摘要，追加 `compose.live.yaml` 后，API 接受提取请求，Agent 获得访问模型所需的网络和只读密钥。 [拉取 v0.1.6 镜像](#拉取-v016-镜像)

```powershell
$env:CARE_OPENAI_KEY_FILE = (Resolve-Path "$env:LOCALAPPDATA/CareContinuo/openai-api-key").Path
docker compose -p carecontinuo-image -f compose.yaml -f compose.release.yaml -f compose.live.yaml up --no-build --wait
```

**源码路线**在源码根目录设置同一密钥文件路径，再运行 `docker compose -p carecontinuo-source -f compose.yaml -f compose.live.yaml up --build --wait`。

保存合成出院资料时，在原文中写明具体复诊日期。随访员点击「从当前资料提取」，核对引用和日期后点「填入草稿」。补齐审核医生、复诊科室和独立的完成期限，保存并提交审核。 [v0.1.4 真实模型复验](docs/首版验收记录.md#v014-最终收尾复验)

## 新版前端实拍

以下实拍采集于 **2026-11-22**，界面对应前端改版 `b0f2d91`，已随 **v0.1.1** 发布。截图使用隔离数据库和合成账号采集。 [前端改版提交](https://github.com/W205614/CareContinuo/commit/b0f2d918fb6467d709970aa836744a092bc7824b) · [v0.1.1 发布页](https://github.com/W205614/CareContinuo/releases/tag/v0.1.1) · [v0.1.0 随访实拍](docs/images/revisit-demo.png) · [合成预生产人员管理](docs/images/staff-admin-demo.png)

![新版诊程桥登录页，左侧显示门诊、出院随访和复诊导视，右侧为登录表单](docs/images/workspace-redesign/login.webp)

<details>
<summary>查看患者首页、医护原文定位与核实结果</summary>

患者首页显示刚预约的复诊及待完成随访。

![新版患者工作台显示实际预约、待完成随访和快捷导航](docs/images/workspace-redesign/patient-workspace.webp)

陈医生在派发前打开资料出处，定位合成出院小结的原文。

![医生审核随访草稿时打开原文定位对话框](docs/images/workspace-redesign/staff-source-review.webp)

患者在手机上查看已核实的随访、复诊接诊记录及反馈。

![手机端随访详情显示医护已核实及关联复诊接诊完成](docs/images/workspace-redesign/patient-verified.webp)

</details>

## 架构与代码入口

```mermaid
flowchart LR
  Browser["患者和工作人员"] --> Web["Vue / Nginx"]
  Web --> API["Spring Boot API"]
  Web --> Keycloak["预生产 Keycloak"]
  API --> DB[("PostgreSQL")]
  Worker["后台任务"] --> DB
  Worker --> Agent["FastAPI Agent"]
  Agent --> Model["可选模型接口"]
```

Spring Boot 负责对象授权、号源库存、资料版本和人工审核。通知先由 PostgreSQL Outbox 保存，后台任务校验当前业务状态后生成站内消息。本机演示在 API 进程内运行后台任务。合成预生产独立运行 Worker，API 实例通过 PostgreSQL 共享会话。

| 路径 | 职责 |
| --- | --- |
| [Java 业务模块](src/main/java) · [数据库迁移](src/main/resources/db/migration) | 预约、诊疗资料、随访、通知、授权与 Flyway 迁移 |
| [Web](web/src) · [浏览器验收](web/tests) | 角色工作台与真实接口端到端回归 |
| [Agent](agent/app) | 模型调用、结构化提取和原文核对 |
| [预生产部署](deploy/preprod) | 隔离部署、迁移验证、扫描和恢复 |

## 开发与验收

- **v0.1.6 Agent 评测**包含 32 条合成标注、真实模型对照、逐次 Token 统计、候选采纳记录和 Flyway V19。 [评测与成本](docs/Agent评测与成本.md)
- **v0.1.5 维护验收**覆盖 300 人抢 50 个号、原幂等键重放、通知和数据库恢复，以及真实模型提取与人工审核派发。 [验收记录](docs/首版验收记录.md#v015-预约与-agent-维护验收) · [候选 CI](https://github.com/W205614/CareContinuo/actions/runs/47608359838)
- **v0.1.4 发布验收**覆盖四张 Linux amd64 镜像、空库与既有资料升级、浏览器回归及备份恢复。 [验收记录](docs/首版验收记录.md#v014-镜像安全更新验收) · [候选 CI](https://github.com/W205614/CareContinuo/actions/runs/46818831844)
- **v0.1.3 发布验收**包含院内跨科室随访交接。固定候选镜像通过 32 项浏览器回归和合成预生产。公开镜像匿名拉取后重跑两项 AC-21。日常数据库保留原卷并迁移到 V18。 [GitHub Verify](https://github.com/W205614/CareContinuo/actions/runs/46017321845) · [验收记录](docs/首版验收记录.md#v013-跨科室随访交接验收)
- **v0.1.2 维护验收**在待发布的三张镜像上通过 30 项浏览器回归，覆盖错配拦截、资料更正后结案和停诊分页。合成预生产补验转派后的独立审核。发布后匿名拉取固定摘要，在隔离库验证人工登记、审核、站内通知和复诊预约。日常 V17 数据卷原地升级，备份在独立 PostgreSQL 容器恢复。 [验收记录](docs/首版验收记录.md#v012-个人日常使用维护验收) · [发布记录与校验文件](https://github.com/W205614/CareContinuo/releases/tag/v0.1.2)
- **宿主开发**使用 Java 21、Python 3.13 与 uv、Node.js 24 和独立 PostgreSQL。 [启动与测试命令](CONTRIBUTING.md)
- **历史预生产验收**覆盖 Keycloak 和 OTP、跨科室权限、双 API、双 Worker、迁移与恢复。产品验收还记录了复诊协助、候补、版本对比、停诊回电和通知补发。 [预生产部署与验收](docs/预生产部署与验收.md) · [产品验收复盘](docs/六项产品需求验收与复盘.md)

### 停止与数据

沿用启动时的项目名及编排文件。停止保留数据库卷，镜像和源码路线分别使用 `carecontinuo-image_pgdata` 与 `carecontinuo-source_pgdata`。

```sh
# 镜像路线
docker compose -p carecontinuo-image -f compose.yaml -f compose.release.yaml stop
# 源码路线
docker compose -p carecontinuo-source -f compose.yaml stop
```

启用真实模型后，在对应停止命令的 `stop` 前加上 `-f compose.live.yaml`，并保留 `CARE_OPENAI_KEY_FILE` 的设置。升级前记录旧版本并备份 PostgreSQL。已有日常项目继续使用原项目名和 PostgreSQL 卷。从旧版默认模式升级时，按原编排执行 `down` 后再按新摘要启动，以应用模型网络边界的变更，并保留数据库卷。需要回退时，在独立数据库恢复迁移前备份，核对后再使用兼容版本。 [升级、备份和恢复](docs/预生产部署与验收.md#升级备份和恢复)

[需求文档](CareContinuo-需求文档.md) · [开发交接](AGENTS.md) · [GitHub Issues](https://github.com/W205614/CareContinuo/issues) · [安全政策](SECURITY.md) · [项目 MIT 许可证](LICENSE) · [Maven Wrapper 许可](.mvn/wrapper/LICENSE) · [Maven Wrapper 声明](.mvn/wrapper/NOTICE)
