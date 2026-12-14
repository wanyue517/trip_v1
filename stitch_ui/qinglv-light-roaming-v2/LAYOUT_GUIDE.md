# 轻旅 · 轻盈漫游 V2.1｜页面布局与素材保真总则

本目录是开发 AI 的统一输入，不需要到其他设计目录猜测布局。先读 [UI_STANDARD.md](UI_STANDARD.md)、[DESIGN_TOKENS.json](DESIGN_TOKENS.json)、本文件，再打开对应页面 SVG 与同名 MD。业务事实和权限仍以仓库 PRD 为准。50 页全部独立；示例数值和人物仅为设计内容。

## 强制保真规则

1. **禁止静默做减法。** 逐页 MD 指定顺序、素材、图层、特殊结构和验收。对应状态出现时必须实现，不得把横幅、地图、时间轴、曲线、语音光晕、图片卡简化成文字/普通图标。缺图片用本包同语义矢量；缺真实地图用明确降级及完整地点列表；缺业务能力明确未完成。
2. 业务、安全、可访问性与 V2 Token 优先；原 SVG 画板用于参考构图。390 逻辑宽，实际用 16 页边距、44 热区、16 正文、48/52 主按钮、安全区。不得写死截图坐标；不使用整页 SVG/PNG 作为页面。保留图像比例、裁切、图层顺序；横幅多为 354×137 参考，缩略图 92×75 或 88×65，均由实际布局约束。
3. **曲线旅程图 CityRouteFlow（S03、S04、S22）。** 每个方案卡及路线摘要保留抽象路径：城市名在上、出发/晚数/角色在下；中间淡蓝 #A8C9E6、2 宽、dash [5,4] 的柔和交替曲线，彩色实心圆点半径 5–6；相邻节点 x0/x1，以三次曲线控制点 x0+d/3、x0+2d/3，y 偏移交替 ±10。新版 SVG 已采用该曲线。真实节点数驱动；多城市换行蛇形或垂直路径，不截断；价格独立。真实地图路线绝不套用此装饰曲线；足迹无真实轨迹只画点。
4. **城市与每日时间轴（S08、S12、S21）。** 连续左竖线、彩色节点、时间/日期及右侧内容；指定景点和餐饮有右侧缩略图，起点、交通、住宿可无图；城市间交通分段插在节点之间。浏览仅导航/更多，编辑独立。禁止普通白卡列表替代。
5. **插画与图标。** 12 幅独立原创新矢量，使用圆滑曲线、柔和渐变、山水层次、纹理及细节；16 个独立圆角线性功能图标。各页面 MD 逐槽标记精确文件。图标小尺寸为辅助，不替换旅行插画。所有素材均为自制矢量、无外部照片来源；不将其声称为景点实景。使用 aspectFill 居中裁切，极窄容器检查主体；不拉伸。
6. PR 需附页面 S 编号、SVG/MD 链接、不可省略项完成情况、实际素材路径和 360/390/430 截图。偏离要写原因并注明替代；未实现项不可标已验收。文案不得照抄设计交接说明。

## 页面索引

| 编号 | 页面 | 设计图 | 逐页说明 | 插画槽 | 地图槽 |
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
