# 轻旅 AI（TripApp）开发排期与交付计划 V1.0

> 版本：V1.0｜编制日期：2026-12-13  
> 基线文档：《旅行App产品需求文档_V1.0.md》《旅行App_技术架构与开发规范_V1.0.md》《旅行App_UI规范文档_V1.0.md》及 `stitch_ui/stitch_app` 设计稿  
> 技术栈：后端 Java 17 + Spring Boot + MyBatis-Plus + Flyway（Maven 多模块严格 MVC 分层）；客户端 iOS 17+（Swift 6 / SwiftUI + UIKit）

---

## 1. 排期总体策略（大局观优先）

本项目采用**主链路垂直贯通（Vertical Slice First）**策略，而不是先铺满 20 个静态页面或零散表结构：

1. **第一阶段（P0 核心闭环 · 已进入开发）**：打通 **“首页快捷按住说话/输入 → AI 智能体多轮结构化澄清（地图选址/日期选择/偏好胶囊） → 异步 SSE 规划引擎 → 多方案推荐卡片（点击/对比/微调/移除顺路点） → 路线详情 → 确认生成正式旅行计划（Trip）”** 整条端到端链路。
2. **第二阶段（P0 行程执行闭环）**：城市级攻略生成与日程编辑、交通/住宿预订记录与锁定、旅行模式（今日安排/外部导航/前台到达）、双层动态重规划（变更预览与版本 CAS 应用）。
3. **第三阶段（P0 回忆与足迹闭环）**：旅行打卡、私密相册（直传 S3 + EXIF 补录）、足迹地图聚合、个人设置与用量管理。
4. **第四阶段（P1 协作与离线 / P2 原生增强）**：受邀好友共享协作、离线行程包与冲突同步、行前清单、费用台账、P2 原生围栏/灵动岛。

---

## 2. 智能体（AI Agent）交互消息协议专项设计

针对“不能让用户靠大段打字补齐信息”的核心体验要求，AI 会话消息采用**结构化块（Structured Message Blocks）**协议，由后端 `trip-planning` 统一决策下发，iOS `Features/AIChat` 按块类型原生渲染交互组件：

| 消息块类型 (`blockType`) | 触发场景 | 客户端原生交互形式 | 回传机制 |
|---|---|---|---|
| `TEXT` | 常规对话回复、简短引导 | 气泡文本（最多 2-3 行短句） | — |
| `INTENT_SUMMARY` | 每轮意图解析完成后 | 意图胶囊卡片（区分用户明确/系统假设/待确认，支持移除条件） | `PATCH /ai/intents/{id}` |
| `WIDGET_LOCATION_PICKER` | 缺失出发地或目的地存在同名歧义 | **地图地址选择器**（热门城市快捷胶囊 + 交互式地图选点/搜索 + 主动定位按钮） | 选定后以结构化回执提交并自动推进解析 |
| `WIDGET_DATE_PICKER` | 缺失出发日期、结束日期或游玩天数 | **日期范围选择器**（日历区间选择 + “仅选天数/灵活日期”切换 + 快捷周末/3天/5天） | 回传 `startDate/endDate/days` |
| `WIDGET_PREFERENCE_CHIPS` | 缺失预算、人数、交通禁忌或节奏（可选补全） | **轻量化偏好选择器**（人数步进、预算档位、交通方式多选、节奏单选，支持“按默认直接规划”） | 回传结构化偏好 patch |
| `PLANNING_PROGRESS` | 条件充分，进入异步规划 | **SSE 实时阶段进度条**（解析需求 → 核实地点 → 查询交通 → 计算路线 → 整理方案 + 取消按钮） | 订阅 `GET /planning/jobs/{id}/events` |
| `PLAN_CANDIDATE_LIST` | 规划完成（校验通过） | **多套推荐方案卡片流**（直达效率 / 顺路深度 / 预算舒适），支持逐个点击看详情、一键移除顺路城市、横向对比、选定路线 | 点击跳转 `RouteDetail` / `PlanCompare` 或直接 `POST /trips` |
| `FOLLOWUP_SUGGESTIONS` | 方案产出后 | 底部快捷追问胶囊（“预算再降一点”“第二天轻松点”“换个小众城市”），支持继续多轮修改 | 发送新消息并保留历史意图上下文 |

### 首页语音入口规范
- 首页（`HomeView`）底部拇指热区常驻**悬浮 AI 呼吸光晕话筒**，同时支持首页输入卡直接点击进入 AI 对话。
- **按住说话（Press & Hold）**：按下即弹出半透明**实时语音浮窗（VoiceCaptureOverlay）**，展示声波/脉冲状态与实时流式转写文字；松开停止录音，允许直接修改文字或点击「确认并生成路线」无缝带入 AI 会话并自动触发首轮意图解析。

---

## 3. 详细迭代排期表（共 12 周）

### Milestone 1：架构奠基与 AI 规划 → 确定行程主链路（W01 – W04）【当前首期交付】

| 周次 | 模块 | 核心交付物 | 验收标准 |
|---|---|---|---|
| **W01** | 工程架构与契约 | Maven 多模块后端骨架（Java 17 + Spring Boot + MyBatis-Plus + Flyway）；iOS SwiftUI 工程目录与 DesignSystem Tokens；`agent-message.schema.json` 与 `openapi.yaml` | 后端 `./mvnw test` 通过；H2 local 与 MySQL 8.4 DDL 迁移无报错；设计系统基础组件齐全 |
| **W02** | 认证 + AI 会话与结构化智能体 | `trip-auth`（受邀注册/登录/JWT 刷新/用户偏好）；`trip-planning` 会话管理、意图解析引擎、缺失字段智能反问（下发地址/日期/偏好 Widget 块） | 只说“去成都玩5天”自动返回 `WIDGET_LOCATION_PICKER` + `WIDGET_DATE_PICKER`；多轮条件不丢失（AT-01~03） |
| **W03** | 异步规划引擎与 SSE | `PlanningJob` 数据库任务队列 + 有界线程池 + 租约控制；顺路推荐与评分校验器；SSE 进度推送与断线重放；多方案候选生成 | 提交任务 ≤1s 返回 `jobId`；SSE 推送完整阶段与 `candidate.ready`；支持移除推荐城市重算（AT-05、AT-12） |
| **W04** | 确认行程与 iOS 主链路联调 | `trip-itinerary`（从候选方案幂等创建正式 Trip + TripVersion + CityStop + TransportLeg）；iOS 首页（含按住说话浮窗）→ AI 会话（含地图选址/日期选择/推荐卡片）→ 全部方案/对比/详情 → 确认行程全页面实现 | 完整跑通“语音/文字 → 反问选址选日期 → 推荐卡片 → 选定路线 → 正式行程落地”闭环 |

### Milestone 2：城市攻略、预订与旅行执行（W05 – W08）

| 周次 | 模块 | 核心交付物 | 验收标准 |
|---|---|---|---|
| **W05** | 城市级攻略引擎 | `POST /trips/{id}/city-planning` 异步生成每日时段与景点聚类；iOS `CityGuide` 每日时间轴与拖拽编辑 | 不跨城折返；闭馆/预约未知明确标注；超窗口提示升级重规划 |
| **W06** | 交通/住宿与预订锁定 | `Booking` CRUD、锁定约束、12306/航司/酒店外跳兜底；iOS `Booking` 页面 | 锁定预订不被 AI 自动修改；外跳不自动改预订状态（AT-21） |
| **W07** | 旅行模式与前台到达 | `Execution` 生命周期（开始/暂停/结束）、下一站视图、高德/MapKit 外部导航、前台单次定位到达识别 | 拒绝定位权限仍可手动完成全行程（AT-14~15） |
| **W08** | 双层动态重规划 | `ChangeClassifier`（城内局部 vs 剩余城际）、`change_proposal` 差异预览、`expectedVersion` CAS 原子应用与回退 | 并发修改返回 `40901`；回退不删除历史打卡（AT-09~11、19） |

### Milestone 3：打卡、私密相册与足迹地图（W09 – W10）

| 周次 | 模块 | 核心交付物 | 验收标准 |
|---|---|---|---|
| **W09** | 打卡与私有媒体直传 | `trip-memory` 打卡幂等 API、S3 签名上传、EXIF 解析与隐私剥离、iOS `CheckIn` & `Album` | 无 GPS/时间不伪造；展示图移除 GPS EXIF（AT-16） |
| **W10** | 足迹地图与个人设置 | `GET /footprints` 城市聚合与统计、iOS `Footprints` 地图联动、`Profile` 偏好与用量维护 | 未到访计划节点不点亮；删除/跳过不污染足迹（AT-17） |

### Milestone 4：好友协作、离线同步与发布验收（W11 – W12）

| 周次 | 模块 | 核心交付物 | 验收标准 |
|---|---|---|---|
| **W11** | 协作与离线（P1） | `trip-collaboration` 邀请/角色权限、行前清单、费用台账、SwiftData 离线队列与幂等同步 | 越权与撤销立即生效；弱网打卡联网幂等同步（AT-18~20） |
| **W12** | 集成压测与发布准备 | 真实高德 SDK / LLM 联调、安全扫描、TestFlight 签名分发、Docker Compose 生产部署与备份演练 | 全量 AT-01~22 验收用例通过 |

---

## 4. 后端严格 MVC 与模块化规范

```text
server/
├── pom.xml                        # 父 POM：统一 Java 17、Spring Boot、MyBatis-Plus、Flyway、JJWT 版本
├── trip-common/                   # 通用响应 R<T>、PageResult、ErrorCode、BizException、IdGenerator（无业务依赖）
├── trip-infrastructure/           # 外部能力适配层：ModelGateway(Mock/OpenAI-Compatible)、MapGateway(Mock/Amap)、SSE Broker
├── trip-auth/                     # MVC：AuthController -> AuthService -> UserMapper / SessionMapper / PreferenceMapper
├── trip-planning/                 # MVC：ConversationController / PlanningJobController -> ConversationService / AgentOrchestrator / PlanningJobService -> Mapper
├── trip-itinerary/                # MVC：TripController -> TripService / TripVersionService -> TripMapper / CityStopMapper / TransportLegMapper
├── trip-memory/                   # MVC：Checkin / Photo / Footprint（结构预留，Milestone 3 填充）
├── trip-collaboration/            # MVC：Member / Invitation / Sync（结构预留，Milestone 4 填充）
└── trip-bootstrap/                # 启动类、Security 配置、Flyway SQL 迁移、application.yml / application-local.yml
```

### 强制工程红线
1. **严格 MVC 分层**：`Controller` 仅做参数校验与调用 Service；`Service` 承载业务编排与事务边界；`Mapper/Repository` 仅做数据持久化；DTO/VO 与 Entity 严格隔离，通过独立 `convert` 类映射。
2. **禁止随地定义工具类**：通用无状态工具仅允许收口在 `trip-common/util`，外部服务调用统一收口在 `trip-infrastructure/gateway`，禁止在 Controller 或业务 Service 中散落静态 Helper 或直接拼接 HTTP 请求。
3. **跨模块边界**：模块间通过公开的 `Service` 或 `Port` 接口协作，严禁跨模块直接注入对方 `Mapper`。
