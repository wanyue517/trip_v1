# Project Development Standards (Mandatory)

## 1. Zero Explanatory / Meta UI Copy (Strictly Enforced)
- **NEVER** write explanatory, instructional, meta, or developer-mindset copy anywhere in the UI or AI system responses.
- **Forbidden examples** (never include text like these):
  - `"如果信息不全我会弹出地图或日历卡片让你点选，不用打一大段字"`
  - `"正在聆听 · 松开填入输入框"` / `"上滑取消"` / `"松开手指，取消语音输入"`
  - `"说出想法，AI 为你排好顺路城际与每日日程"` / `"告诉 AI 想去的城市与天数，快速生成可比较的路线方案"`
  - `"点击地图标点或下方城市快捷选定"` / `"支持锁定与拖拽排序"`
  - `"仅主动前台定位或手动确认的打卡才会点亮足迹地图，途经中转不误计"`
  - `"仅限个人与受邀好友使用 · 登录即代表同意..."`
- **Required principle**:
  - Communicate meaning through **UI layout, icons, color states, visual hierarchy, and interactive controls** — never through paragraphs of explanation.
  - Keep titles, labels, and button text crisp and action-oriented (2–6 characters where possible).
  - Keep AI chat messages natural and human-like, without explaining how the UI widgets work.

## 2. Backend & Data Architecture
- Strict MVC modular structure (`controller` / `service` / `mapper` / `domain` / `dto` / `vo` / `convert`).
- **City-Centric Master-Detail Architecture (Strictly Enforced)**: `kb_city_profile` is the single authoritative City Master table (`id`, `adcode`, `city_code`, `city_name`, `province`, `latitude`, `longitude`, `popular_score`). All city-scoped knowledge tables (`kb_city_hub`, `kb_city_guide_entry`, `kb_city_cost_profile`, `kb_dynamic_advisory`, `kb_user_feedback`) MUST link to it via `city_id`. Province-to-city decomposition and future city-level extensions MUST build on `kb_city_profile` rather than standalone "wild" tables or hardcoded Java maps.
- **DB-First / Grounded AI (Strictly Enforced)**: All city facts, transport hubs (`kb_city_hub`), POIs/landmarks (`kb_city_guide_entry`), city cost profiles (`kb_city_cost_profile`), and dynamic advisories (`kb_dynamic_advisory`) MUST come from the database or live Map/Amap POI gateways. **NEVER** let LLM hallucinate or fabricate city names, stations, attractions, or coordinates directly in output; AI acts strictly as the intent/constraint reasoning & tool-orchestration layer over grounded DB/gateway data.
- Origin (`ORIGIN`) and return (`RETURN`) stops never display tourist attractions.

## 3. Interaction Performance
- Touch interactions (especially hold-to-speak) must update UI on the first touch frame (0ms main-thread block); heavy audio/speech engine initialization must run off the main thread.

## 4. Current UI Design Standard (Mandatory)
- Follow [UI Design & Development V2.0](docs/旅行App_UI规范文档_V2.0.md) and [Design Tokens V2.0](docs/旅行App_DesignTokens_V2.0.json) for all new and refactored UI. V1.0 is archived and must not be used as the current standard.
- Reuse DesignSystem components; do not hardcode repeated visual tokens or use full-screen SVG/PNG as runtime UI. Design draft data are illustrative; preserve AGENTS.md data and copy rules.

## 5. Unified UI Design Handoff & Layout Fidelity (Mandatory)
- Start all UI work from [the unified design pack](stitch_ui/qinglv-light-roaming-v2/README.md): read UI_STANDARD.md, DESIGN_TOKENS.json, LAYOUT_GUIDE.md, then the matching screen SVG and same-name Markdown. Use exact referenced illustration/icon files in assets/.
- Preserve section order and required visual structures: curved CityRouteFlow, linked timelines, map slots, illustration placement, voice glow, fixed action bars. Do not silently reduce them to generic cards, text, or icons. Use native responsive UI and real business data. For missing data/assets, use documented equivalent fallback and explicitly record deviation.
- For every UI PR, list screen ID, layout specification, mandatory elements verified, asset paths, screenshots at 360/390/430 and any unfinished items. Never label incomplete implementation as complete.

## 6. Critical Pushback & Engineering Honesty (Mandatory Iron Rule)
- **NEVER** blindly execute a user instruction if it introduces architectural flaws, brittle patch/regex workarounds, data/logic inconsistencies, performance/cost traps, or degraded UX.
- Even when the user gives an explicit command, proactively **challenge and push back** based on actual codebase facts and engineering judgment: clearly state the concrete risk/flaw, propose a cleaner alternative, and wait for the user's decision before proceeding.

## 7. Reports & Documentation Location (Mandatory)
- Always save all analysis reports, audit reports, benchmarks, and architecture/design documents directly under `docs/` in the repository root (not only in temporary brain/artifact folders).
