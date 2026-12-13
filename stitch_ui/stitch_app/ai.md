---
name: "轻旅 AI · 设计系统"
description: "面向移动端优先 AI 智能旅行规划 App 的年轻清新、轻科技感设计系统，以晴空蓝与薄荷青绿为核心，强调高可读性与治愈系旅行情绪价值。"
---

## Overview

**轻旅 AI（QingLv AI）** 是一款面向个人及受邀好友的移动端智能旅行规划与执行应用（首期聚焦中国境内城际及城市内旅游场景）。界面采用 **年轻清新、轻盈柔和、轻科技感（Light Tech & Airy Minimalism）** 的设计语言，整体为高明度浅色主题，通过大面积留白呼吸感、晴空与海风般的色彩情绪、结构化卡片与克制的 AI 流光动效，消除传统旅游工具的繁琐与压迫感。

- **品牌性格**：聪明、友好、轻盈、治愈、克制。
- **目标用户**：独自出行者、好友结伴旅行者、多城市顺路探索者与旅行记录爱好者。
- **核心原则**：少写解释性文案，多用卡片结构、路线节点、状态标签与图形传达信息；移动端单手可操作优先，正常阅读字号以 `16px` 为基准。

## Colors

色彩体系采用 **“晴空蓝 + 薄荷青绿”** 双品牌核心，辅以日光橙与柔和粉紫作为情绪与 AI 氛围点缀。大面积页面背景保持高明度浅灰蓝（`#F6F9FC`），卡片使用纯净白底（`#FFFFFF`）配合轻阴影呈现漂浮感。

- **品牌核心色**：晴空蓝（`sky-blue: #4B8BFF` / 悬停 `#3E7BEB`）与薄荷青绿（`mint-teal: #3FD6BE`）用于品牌识别、AI 渐变与插画点缀；交互主按钮与文本标签采用通过 WCAG AA 4.5:1 对比度校验的语义主色（`primary: #0057C0`、`secondary: #006B5D`）搭配纯白文字，确保小屏强光下的清晰可读。
- **AI 科技渐变**：仅在 AI 首屏氛围层、话筒散光边框与会话头部使用柔和渐变（如 `#69A8FF → #7B8CFF → #65E4D8`），禁止全屏暗色或赛博朋克式高对比荧光堆砌。
- **中性与功能色**：主文本 `#1F2A37`、次文本 `#5B677A`、弱文本 `#8994A3`、分割线 `#E8EDF5`；功能色严格区分语义，错误色（`error: #AD2E41` / `error-brand: #FF6B7A`）仅用于错误提示，不用于吸引注意力。标签统一采用“浅底 + 深字”柔和配色。

```yaml
colors:
  sky-blue: "#4B8BFF"
  sky-blue-hover: "#3E7BEB"
  mint-teal: "#3FD6BE"
  sunlight-orange: "#FFB45A"
  soft-lavender: "#B78CFF"
  text-primary: "#1F2A37"
  text-secondary: "#5B677A"
  text-tertiary: "#8994A3"
  border-subtle: "#E8EDF5"
  surface-card: "#FFFFFF"
  bg-page: "#F6F9FC"
  bg-soft: "#EEF5FF"
  success: "#1A8257"
  success-container: "#C0FFD7"
  on-success-container: "#005233"
  warning: "#946B2D"
  warning-container: "#FFEEDC"
  on-warning-container: "#633F00"
  error-brand: "#FF6B7A"
  info: "#3F75B2"
  info-container: "#EAF1FF"
  on-info-container: "#004880"
  lavender-container: "#F7EDFF"
  on-lavender-container: "#582C9B"
  primary: "#0057C0"
  on-primary: "#FFFFFF"
  primary-container: "#EDF0FF"
  on-primary-container: "#004397"
  secondary: "#006B5D"
  on-secondary: "#FFFFFF"
  secondary-container: "#B6FFEE"
  on-secondary-container: "#005046"
  tertiary: "#845000"
  on-tertiary: "#FFFFFF"
  tertiary-container: "#FFEEDF"
  on-tertiary-container: "#673D00"
  error: "#AD2E41"
  on-error: "#FFFFFF"
  error-container: "#FFEDEC"
  on-error-container: "#8C132B"
  background: "#F6F9FC"
  on-background: "#1F2A37"
  surface: "#F6F9FC"
  surface-dim: "#CEDBF1"
  surface-bright: "#FFFFFF"
  surface-container-lowest: "#FFFFFF"
  surface-container-low: "#EEF5FF"
  surface-container: "#E6EEFF"
  surface-container-high: "#DDE9FF"
  surface-container-highest: "#D7E3FA"
  on-surface: "#1F2A37"
  surface-variant: "#E8EDF5"
  on-surface-variant: "#5B677A"
  outline: "#8994A3"
  outline-variant: "#E8EDF5"
  inverse-surface: "#1F2A37"
  inverse-on-surface: "#F6F9FC"
  inverse-primary: "#AEC6FF"
```

## Typography

移动端阅读与触控优先，正常阅读正文严格以 **16px** 为基准，禁止正文普遍低于 `14px`（极少量辅助标注仅允许局部使用 `13px`）。中文采用 **Noto Sans SC**（对应移动端 PingFang SC / HarmonyOS Sans 视觉风格），英文与数字采用 **Inter**（`tabular-nums` 对齐日期、预算与时长数字，便于快速扫读）。

- 标题最多 2 行，超出省略；卡片说明控制在 2~3 行内。
- 同一区块内避免混用过多字号，通过字重（`700 / 600 / 500 / 400`）与行高形成清晰层级。

```yaml
typography:
  headline-lg:
    fontFamily: "Noto Sans SC"
    fontSize: 28px
    fontWeight: 700
    lineHeight: 36px
    letterSpacing: -0.3px
  headline-md:
    fontFamily: "Noto Sans SC"
    fontSize: 22px
    fontWeight: 700
    lineHeight: 30px
    letterSpacing: -0.2px
  title-lg:
    fontFamily: "Noto Sans SC"
    fontSize: 18px
    fontWeight: 600
    lineHeight: 26px
    letterSpacing: 0px
  body-lg:
    fontFamily: "Noto Sans SC"
    fontSize: 16px
    fontWeight: 500
    lineHeight: 24px
    letterSpacing: 0px
  body-md:
    fontFamily: "Noto Sans SC"
    fontSize: 16px
    fontWeight: 400
    lineHeight: 24px
    letterSpacing: 0px
  body-sm:
    fontFamily: "Noto Sans SC"
    fontSize: 14px
    fontWeight: 400
    lineHeight: 20px
    letterSpacing: 0px
  label-lg:
    fontFamily: "Noto Sans SC"
    fontSize: 16px
    fontWeight: 600
    lineHeight: 22px
    letterSpacing: 0px
  label-md:
    fontFamily: "Noto Sans SC"
    fontSize: 14px
    fontWeight: 500
    lineHeight: 20px
    letterSpacing: 0px
  label-sm:
    fontFamily: "Noto Sans SC"
    fontSize: 13px
    fontWeight: 400
    lineHeight: 18px
    letterSpacing: 0px
  mono-md:
    fontFamily: "Inter"
    fontSize: 16px
    fontWeight: 600
    lineHeight: 22px
    letterSpacing: -0.2px
```

## Layout & Spacing

以 **390px** 为移动端设计基准（兼容 `360px ~ 430px`），采用流式单列卡片布局（Fluid Grid），遵循 **4px 基础步长** 体系（`4 / 8 / 12 / 16 / 20 / 24 / 32 / 40`），整体节奏以 `16px / 20px / 24px` 为主。

- **页面结构**：分为顶部沉浸/简洁导航区、主内容卡片流区、底部安全区导航/吸底主操作区，以及 Bottom Sheet 半屏抽屉。
- **触控与安全区**：所有可点击热区不小于 `44px × 44px`，按钮高度 `48px`（大号 `56px`），列表项高度 `56px` 以上；底部导航高度 `72~80px`（含安全区），一级入口固定为 **首页、行程、足迹、我的** 四项，中间不放置悬浮大加号。
- **桌面端适配**：若在宽屏查看，内容区居中并限制最大宽度 `430px`（模拟移动端视口）或采用双栏预览容器。

```yaml
spacing:
  xs: 4px
  sm: 8px
  md: 12px
  lg: 16px
  page-margin: 20px
  xl: 24px
  2xl: 32px
  3xl: 40px
```

## Elevation & Depth

整体强调 **“轻盈漂浮感”** 而非厚重阴影或复杂边框系统：

- **白底 + 无明显描边 + 轻阴影**：标准卡片与常规输入框均采用纯白底色（`#FFFFFF`）配合低透明度冷灰蓝阴影（Shadow S: `0 4px 12px rgba(31, 42, 55, 0.06)`、Shadow M: `0 8px 24px rgba(31, 42, 55, 0.08)`、Shadow L: `0 12px 36px rgba(31, 42, 55, 0.10)`），同屏阴影层级不超过 3 种。
- **AI 散光光晕（Glow AI）**：AI 话筒与核心入口采用半透明渐变散光阴影（`0 0 0 1px rgba(124, 164, 255, 0.18), 0 0 24px rgba(111, 171, 255, 0.28), 0 0 48px rgba(101, 228, 216, 0.18)`），避免硬边发光描边。

## Shapes

以柔和圆润的几何语言营造友好治愈感，并通过 **“大模块大圆角、小控件小圆角”** 建立视觉层级，禁止全页面所有元素使用同一圆角值。

- **超大圆角（`28px`）**：AI 主入口大卡、底部抽屉（Bottom Sheet）顶部圆角。
- **大圆角（`24px`）**：标准信息卡片（路线方案卡、城市攻略卡、行程卡）。
- **中圆角（`18px`）**：输入框、搜索栏、轻弹层。
- **小圆角（`14px`）**：按钮、小型操作卡片、分段控制器滑块。
- **微圆角（`10px`）**：紧凑型状态块与缩略图角标；胶囊标签与圆形按钮使用 `9999px`。

```yaml
rounded:
  sm: 10px
  DEFAULT: 14px
  md: 14px
  lg: 18px
  xl: 24px
  2xl: 28px
  full: 9999px
```

## Motion & Micro-interaction

动效服务于清晰反馈与情绪温度，时间控制轻快不拖沓，优先使用 `transform` 与 `opacity`，并严格遵循 `prefers-reduced-motion`。

- **点击反馈（120ms~180ms）**：按钮与卡片按压轻微缩放，响应干脆。
- **卡片入场（220ms~320ms）**：路线与行程卡片淡入上浮，减速曲线自然落位。
- **抽屉弹出（260ms~320ms）**：Bottom Sheet 顺滑升起与收起。
- **AI 呼吸光效（1800ms~2400ms）**：仅用于 AI 话筒外圈静态轻呼吸与聆听态脉冲，连续柔和不闪烁；路线节点支持逐步点亮反馈。

```yaml
motion:
  state-change:
    duration: 150ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  card-enter:
    duration: 260ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  sheet-present:
    duration: 300ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  ai-breathe:
    duration: 2000ms
    delay: 0ms
    timingFunction: ease-in-out
```

## Voice & Content Strategy

界面文案采用 **全中文**，语气 **自然、温和、简练、结果导向**，像一位靠谱的旅行伙伴，而非冷冰冰的后台系统。

- **禁止开发思维式文案**：严禁在界面中出现“系统提示：”“说明：”“该功能可用于”“这是推荐算法结果”等解释性套话；功能意义通过卡片结构、数字、标签与路线节点直接表达。
- **名词统一**：核心概念保持一致——行程（待出发 / 进行中 / 已完成 / 草稿）、必去地点、顺路推荐、交通中转、打卡、足迹。
- **事实与建议分离**：时刻、票价、开放状态需明确区分“已核实参考”“预估区间”与“待核实”，未核实或缺失数据时直接显示“待查询”或“待核实”，不伪装为 0 元或确定结果。
- **动作按钮文案**：使用明确的动词短语命名结果（如“选定这条路线”“开启旅行模式”“记录这次打卡”），避免“确定”“提交”等模糊词。
- **空态与异常态**：空状态搭配轻插画与明确下一步引导（如“还没有行程 · 说出想去的地方，生成第一条路线”）；异常态温和提示并提供重试或手动兜底入口（如“暂时没连上 · 试试缩短条件或手动添加”）。
- **数字与时间**：日期使用 `MM月DD日` 或 `周X`，时长使用 `X小时X分`，金额使用 `¥X,XXX`，并在列表与卡片中保持数字对齐。

## Components

Component implementations live as individual HTML sticker sheet files in
`components/`. Each file contains the canonical, styled HTML components with
`<!-- COMPONENT: name -->` comment markers. Read each file before use.

- **Button** → `@components/button.html` — `button-primary`, `button-icon`, `button-with-icon`
- **Card** → `@components/card.html` — `card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`
- **Chip** → `@components/chip.html` — `chip-action`, `chip-input`, `chip-with-icon`
- **Input Field** → `@components/input-field.html` — `input-field-text`, `input-field-icon`
- **Tabs** → `@components/tabs.html` — `tabs-horizontal`, `tabs-with-icon`
- **Typography** → `@components/typography.html` — `typography-display`, `typography-body`, `typography-label`

## Do's and Don'ts

- **Do**：所有通用控件（Button、Input、Select/Picker、Checkbox、Radio、Card、Tag、Tabs、Bottom Sheet、Toast、Dialog）必须基于本设计系统统一封装；优先使用有图形信息量的 SVG 图标与轻插画表达路线、住宿与足迹。
- **Don't**：禁止裸用系统原生表单控件；禁止正文普遍小于 `16px`；禁止大篇幅使用“单色 icon + 圆角彩色底块”的模板式宫格；禁止使用过暗、过厚重或高对比荧光的工业化科技风；禁止使用复杂重边框。
