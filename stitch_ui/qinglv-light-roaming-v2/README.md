# 轻旅 · 轻盈漫游 V2.1｜统一开发设计包

**开发 AI 只需从本目录开始。** 当前 50 张独立移动端设计图已嵌入独立新版插画，并补齐曲线旅程图和每页布局描述。原有页面功能、图层位置、画布宽度及视觉语言保留；新版素材更柔和细致。设计稿非实际功能验收，不代表所有功能已实现。

## 阅读顺序

1. [UI_STANDARD.md](UI_STANDARD.md) — 统一视觉和交互规范（主 docs 规范的镜像，根 docs 为长期版本源）。
2. [DESIGN_TOKENS.json](DESIGN_TOKENS.json) — 机器可读尺寸、色彩、字体等。
3. [LAYOUT_GUIDE.md](LAYOUT_GUIDE.md) — 50 页索引、不可删减结构、曲线路线、地图及时间轴要求。
4. `screens/Sxx对应文件.svg` + 同名 `.md` — 每页实际布局与精确素材路径。
5. [assets/README.md](assets/README.md) — 12 个旅行插画、16 个功能图标；独立文件可直接使用。
6. [preview.html](preview.html) — 单页切换、素材浏览和布局说明入口；[manifest.json](manifest.json) — 机器可读资源映射。

[下载整包](qinglv-light-roaming-v2.zip)（ZIP 不包含自身）。[Figma 草稿](https://www.figma.com/design/mYpDSH3kITAEsfmpNTBVNF) 仅是之前已转换的部分页面，未同步本次资产更新；本目录是本轮交付依据。

## 目录

```
UI_STANDARD.md
DESIGN_TOKENS.json
LAYOUT_GUIDE.md
screens/        # 50 SVG + 50 同名 MD
assets/         # illustrations、icons、README、manifest
manifest.json
preview.html
qinglv-light-roaming-v2.zip
```

## 页面索引

| 编号 | 页面 | 设计图 | 布局与素材说明 | 插画槽 | 地图槽 |
|---|---|---|---|---:|---:|
| S01 | 登录 | [设计图](screens/01_login.svg) | [布局和素材](screens/01_login.md) | 1 | 0 |
| S02 | 首页 | [设计图](screens/02_home.svg) | [布局和素材](screens/02_home.md) | 1 | 0 |
| S03 | AI 会话 | [设计图](screens/03_ai_chat.svg) | [布局和素材](screens/03_ai_chat.md) | 1 | 0 |
| S04 | 全部规划 | [设计图](screens/04_all_plans.svg) | [布局和素材](screens/04_all_plans.md) | 3 | 1 |
| S05 | 方案比较 | [设计图](screens/05_compare.svg) | [布局和素材](screens/05_compare.md) | 0 | 0 |
| S06 | 路线详情 | [设计图](screens/06_route_detail.svg) | [布局和素材](screens/06_route_detail.md) | 4 | 1 |
| S07 | 我的行程 | [设计图](screens/07_trips.svg) | [布局和素材](screens/07_trips.md) | 3 | 0 |
| S08 | 行程总览 | [设计图](screens/08_trip_overview.svg) | [布局和素材](screens/08_trip_overview.md) | 4 | 1 |
| S09 | 目的地探索 | [设计图](screens/09_destination_explore.svg) | [布局和素材](screens/09_destination_explore.md) | 4 | 0 |
| S10 | 交通住宿 | [设计图](screens/10_transport_stay.svg) | [布局和素材](screens/10_transport_stay.md) | 2 | 0 |
| S11 | 行前清单 | [设计图](screens/11_checklist.svg) | [布局和素材](screens/11_checklist.md) | 1 | 0 |
| S12 | 旅行模式 | [设计图](screens/12_travel_mode.svg) | [布局和素材](screens/12_travel_mode.md) | 4 | 1 |
| S13 | 变更预览 | [设计图](screens/13_change_preview.svg) | [布局和素材](screens/13_change_preview.md) | 3 | 0 |
| S14 | 打卡编辑 | [设计图](screens/14_checkin.svg) | [布局和素材](screens/14_checkin.md) | 3 | 0 |
| S15 | 足迹地图 | [设计图](screens/15_footprints.svg) | [布局和素材](screens/15_footprints.md) | 3 | 1 |
| S16 | 旅行相册 | [设计图](screens/16_album.svg) | [布局和素材](screens/16_album.md) | 7 | 0 |
| S17 | 我的 | [设计图](screens/17_profile.svg) | [布局和素材](screens/17_profile.md) | 1 | 0 |
| S18 | 共享管理 | [设计图](screens/18_share.svg) | [布局和素材](screens/18_share.md) | 1 | 0 |
| S19 | 离线行程 | [设计图](screens/19_offline.svg) | [布局和素材](screens/19_offline.md) | 0 | 0 |
| S20 | 维护额度 | [设计图](screens/20_maintenance.svg) | [布局和素材](screens/20_maintenance.md) | 0 | 0 |
| S21 | 城市攻略 | [设计图](screens/21_city_guide.svg) | [布局和素材](screens/21_city_guide.md) | 5 | 1 |
| S22 | 路线地图 | [设计图](screens/22_map_overview.svg) | [布局和素材](screens/22_map_overview.md) | 1 | 1 |
| S23 | 语音采集 | [设计图](screens/23_voice_capture.svg) | [布局和素材](screens/23_voice_capture.md) | 1 | 0 |
| S24 | 历史对话 | [设计图](screens/24_chat_history.svg) | [布局和素材](screens/24_chat_history.md) | 0 | 0 |
| S25 | 地点选择 | [设计图](screens/25_location_picker.svg) | [布局和素材](screens/25_location_picker.md) | 0 | 1 |
| S26 | 日期选择 | [设计图](screens/26_date_picker.svg) | [布局和素材](screens/26_date_picker.md) | 0 | 0 |
| S27 | 偏好选择 | [设计图](screens/27_preferences.svg) | [布局和素材](screens/27_preferences.md) | 0 | 0 |
| S28 | 规划进度 | [设计图](screens/28_planning_progress.svg) | [布局和素材](screens/28_planning_progress.md) | 1 | 0 |
| S29 | 区域推荐 | [设计图](screens/29_region_recommend.svg) | [布局和素材](screens/29_region_recommend.md) | 4 | 0 |
| S30 | 目的地对比 | [设计图](screens/30_destination_compare.svg) | [布局和素材](screens/30_destination_compare.md) | 2 | 0 |
| S31 | 可行性调整 | [设计图](screens/31_feasibility.svg) | [布局和素材](screens/31_feasibility.md) | 0 | 0 |
| S32 | 酒店锚点 | [设计图](screens/32_hotel_anchor.svg) | [布局和素材](screens/32_hotel_anchor.md) | 0 | 1 |
| S33 | POI 选择 | [设计图](screens/33_poi_picker.svg) | [布局和素材](screens/33_poi_picker.md) | 3 | 1 |
| S34 | 日程编辑 | [设计图](screens/34_itinerary_edit.svg) | [布局和素材](screens/34_itinerary_edit.md) | 0 | 0 |
| S35 | 行程操作 | [设计图](screens/35_item_actions.svg) | [布局和素材](screens/35_item_actions.md) | 1 | 0 |
| S36 | 订单录入 | [设计图](screens/36_booking_edit.svg) | [布局和素材](screens/36_booking_edit.md) | 0 | 0 |
| S37 | 方案微调 | [设计图](screens/37_plan_refine.svg) | [布局和素材](screens/37_plan_refine.md) | 0 | 0 |
| S38 | 雨天备选 | [设计图](screens/38_plan_b.svg) | [布局和素材](screens/38_plan_b.md) | 2 | 0 |
| S39 | 旅行账本 | [设计图](screens/39_expenses.svg) | [布局和素材](screens/39_expenses.md) | 1 | 0 |
| S40 | AA 结算 | [设计图](screens/40_aa_settlement.svg) | [布局和素材](screens/40_aa_settlement.md) | 0 | 0 |
| S41 | 旅程回顾 | [设计图](screens/41_trip_recap.svg) | [布局和素材](screens/41_trip_recap.md) | 3 | 0 |
| S42 | 自驾路线 | [设计图](screens/42_drive_plan.svg) | [布局和素材](screens/42_drive_plan.md) | 1 | 1 |
| S43 | 照片补录 | [设计图](screens/43_photo_import.svg) | [布局和素材](screens/43_photo_import.md) | 2 | 0 |
| S44 | 规划异常 | [设计图](screens/44_empty_error.svg) | [布局和素材](screens/44_empty_error.md) | 1 | 0 |
| S45 | 意图确认 | [设计图](screens/45_intent_summary.svg) | [布局和素材](screens/45_intent_summary.md) | 0 | 0 |
| S46 | 打卡详情 | [设计图](screens/46_checkin_detail.svg) | [布局和素材](screens/46_checkin_detail.md) | 2 | 0 |
| S47 | 城市足迹 | [设计图](screens/47_city_footprint.svg) | [布局和素材](screens/47_city_footprint.md) | 3 | 1 |
| S48 | 隐私数据 | [设计图](screens/48_privacy_settings.svg) | [布局和素材](screens/48_privacy_settings.md) | 0 | 0 |
| S49 | 攻略导入 | [设计图](screens/49_ai_import.svg) | [布局和素材](screens/49_ai_import.md) | 0 | 0 |
| S50 | 下一站导航 | [设计图](screens/50_navigation.svg) | [布局和素材](screens/50_navigation.md) | 0 | 1 |

## 交付边界

插画是自制矢量，不是实拍或地图；示意数据不直接上线。SVG 已按源图坐标重建图层、更新曲线，但未逐屏进行实际设备/浏览器视觉验收；Figma 原生组件化未完成。本提交不改变 SwiftUI 业务代码。当前版本号为设计包 V2.1，基础视觉 Token 仍 V2.0。
