# 轻旅 · 轻盈漫游 V2

本目录为独立的移动端视觉设计稿，不替换原 stitch_app 或 iOS 实现。基准提交：8ce34270e66e4fd1ce78aac2e2835a0bce5b3484。阅读来源：docs 下 6 份文档与 stitch_app 01–20 功能文本；00 为组合交互原型，不另当独立页面。未复用其旧布局。将 PRD、UI 规范及 V2/V3 扩展场景合并为 50 张独立 SVG。所有页面单列为主；相册使用手机双列图片流。长图完整展示可滚动内容，底部操作在实现时适配安全区。示意地图、插画与数据均为设计资产，非地理、价格、天气或营业时间事实。SVG 是程序绘制可编辑稿，不是图像生成的摄影级 PNG；系统字体依赖查看环境。未执行设备交互、可访问性或浏览器视觉验证。

## 设计基线
- 主色 #2865DA；辅助薄荷 #087D68、暖橙 #B9512A、AI 紫 #7251C2。白与暖白基础；主题色仅表达业务含义。
- 页面宽390逻辑像素，正文15–16，主要标题20–26，间距12–18，触控目标实现时至少44×44；普通图标用线性路径，旅行插画使用原创矢量风景。
- AI 输入与语音可保留光晕；路线卡突出完整城市顺序与价格，地图、预算需明确示意及核实状态；浏览与编辑分离；所有涉及重规划的改动均先预览。
- V2/V3 扩展项仅为设计提案，不代表已经实现。每页为一张独立 SVG，不拼接设备海报。页面中的示例操作不可点击。

## 页面索引
| 文件 | 页面 | 来源 | 画布 | 设计图 |
|---|---|---|---|---|
| 01_login | 轻旅 | stitch_ui/stitch_app/01_login | 390×844 | [SVG](screens/01_login.svg) |
| 02_home | 早安，林夏 | PRD UI-01 / stitch_ui/stitch_app/02_home / AI V2 | 390×936 | [SVG](screens/02_home.svg) |
| 03_ai_chat | 轻旅 AI 规划 | PRD UI-02 / stitch_ui/stitch_app/03_aichat_ai | 390×844 | [SVG](screens/03_ai_chat.svg) |
| 04_all_plans | 全部规划 | PRD UI-03 / stitch_ui/stitch_app/04_allplans | 390×1117 | [SVG](screens/04_all_plans.svg) |
| 05_compare | 方案比较 | PRD UI-04 / stitch_ui/stitch_app/05_plancompare | 390×882 | [SVG](screens/05_compare.svg) |
| 06_route_detail | 路线详情 | PRD UI-05 / stitch_ui/stitch_app/06_routedetail | 390×1362 | [SVG](screens/06_route_detail.svg) |
| 07_trips | 我的行程 | PRD UI-06 / stitch_ui/stitch_app/07_trips | 390×844 | [SVG](screens/07_trips.svg) |
| 08_trip_overview | 行程总览 | PRD UI-07 / stitch_ui/stitch_app/08_tripdetail | 390×1312 | [SVG](screens/08_trip_overview.svg) |
| 09_destination_explore | 目的地探索 | stitch_ui/stitch_app/09_destinationexplore | 390×923 | [SVG](screens/09_destination_explore.svg) |
| 10_transport_stay | 交通与住宿 | PRD UI-09 / stitch_ui/stitch_app/10_transportstay / V3 | 390×948 | [SVG](screens/10_transport_stay.svg) |
| 11_checklist | 行前清单 | PRD UI-16 / stitch_ui/stitch_app/11_packingchecklist | 390×946 | [SVG](screens/11_checklist.svg) |
| 12_travel_mode | 今日行程 | PRD UI-10 / stitch_ui/stitch_app/12_travelmode / V3 | 390×1211 | [SVG](screens/12_travel_mode.svg) |
| 13_change_preview | 变更预览 | PRD UI-11 / stitch_ui/stitch_app/13_changepreview | 390×1003 | [SVG](screens/13_change_preview.svg) |
| 14_checkin | 记录这次打卡 | PRD UI-12 / stitch_ui/stitch_app/14_checkinedit | 390×921 | [SVG](screens/14_checkin.svg) |
| 15_footprints | 旅行足迹 | PRD UI-13 / stitch_ui/stitch_app/15_footprints | 390×926 | [SVG](screens/15_footprints.svg) |
| 16_album | 旅行相册 | PRD UI-14 / stitch_ui/stitch_app/16_travelalbum | 390×1046 | [SVG](screens/16_album.svg) |
| 17_profile | 我的 | PRD UI-17 / stitch_ui/stitch_app/17_profile | 390×1189 | [SVG](screens/17_profile.svg) |
| 18_share | 共享管理 | PRD UI-15 / stitch_ui/stitch_app/18_sharemanage | 390×940 | [SVG](screens/18_share.svg) |
| 19_offline | 离线行程 | PRD UI-18 / stitch_ui/stitch_app/19_offlinetrips / V3 | 390×844 | [SVG](screens/19_offline.svg) |
| 20_maintenance | 系统维护与额度 | PRD UI-19 / stitch_ui/stitch_app/20_maintenance | 390×898 | [SVG](screens/20_maintenance.svg) |
| 21_city_guide | 南京 · 城市攻略 | PRD UI-08 / UI规范9.5 / V3 | 390×1618 | [SVG](screens/21_city_guide.svg) |
| 22_map_overview | 路线地图 | UI规范9.7 | 390×844 | [SVG](screens/22_map_overview.svg) |
| 23_voice_capture | 说说你的旅行想法 | AI V2 / 排期消息协议 | 390×844 | [SVG](screens/23_voice_capture.svg) |
| 24_chat_history | 历史对话 | PRD UI-02 / FR-AI-01 | 390×844 | [SVG](screens/24_chat_history.svg) |
| 25_location_picker | 选择出发地 | AI V2 / 排期消息协议 | 390×844 | [SVG](screens/25_location_picker.svg) |
| 26_date_picker | 旅行日期 | AI V2 / 排期消息协议 | 390×844 | [SVG](screens/26_date_picker.svg) |
| 27_preferences | 完善旅行偏好 | AI V2 / 排期消息协议 | 390×844 | [SVG](screens/27_preferences.svg) |
| 28_planning_progress | 正在规划旅行 | AI V2 / 排期消息协议 | 390×844 | [SVG](screens/28_planning_progress.svg) |
| 29_region_recommend | 发现目的地 | AI V2 / 排期消息协议 | 390×844 | [SVG](screens/29_region_recommend.svg) |
| 30_destination_compare | 想去哪一站？ | AI V2 / 排期消息协议 | 390×844 | [SVG](screens/30_destination_compare.svg) |
| 31_feasibility | 调整旅行条件 | AI V2 / 排期消息协议 | 390×844 | [SVG](screens/31_feasibility.svg) |
| 32_hotel_anchor | 设定我的酒店 | 全链路 V3 / FR-CITY-03 | 390×844 | [SVG](screens/32_hotel_anchor.svg) |
| 33_poi_picker | 替换或添加景点 | 全链路 V3 | 390×844 | [SVG](screens/33_poi_picker.svg) |
| 34_itinerary_edit | 编辑第1天行程 | PRD UI-08 / FR-CITY-02 | 390×844 | [SVG](screens/34_itinerary_edit.svg) |
| 35_item_actions | 行程操作 | PRD UI-08 / FR-CITY-02 | 390×844 | [SVG](screens/35_item_actions.svg) |
| 36_booking_edit | 记录实际订单 | 全链路 V3 / FR-TRIP-03 | 390×844 | [SVG](screens/36_booking_edit.svg) |
| 37_plan_refine | 调整当前方案 | 全链路 V3 / AI V2 | 390×844 | [SVG](screens/37_plan_refine.svg) |
| 38_plan_b | 雨天备选方案 | 全链路 V3 / FR-EXEC-05 | 390×844 | [SVG](screens/38_plan_b.svg) |
| 39_expenses | 旅行账本 | 全链路 V3 / FR-TRIP-03 | 390×844 | [SVG](screens/39_expenses.svg) |
| 40_aa_settlement | AA 结算 | 全链路 V3 | 390×844 | [SVG](screens/40_aa_settlement.svg) |
| 41_trip_recap | 旅程回顾 | 全链路 V3 | 390×906 | [SVG](screens/41_trip_recap.svg) |
| 42_drive_plan | 自驾路线 | 全链路 V3 | 390×917 | [SVG](screens/42_drive_plan.svg) |
| 43_photo_import | 确认照片信息 | PRD UI-14 / FR-MEMORY-02 | 390×844 | [SVG](screens/43_photo_import.svg) |
| 44_empty_error | 暂时无法完成规划 | UI规范10 / FR-AI-03 | 390×844 | [SVG](screens/44_empty_error.svg) |
| 45_intent_summary | 确认旅行条件 | PRD UI-02 / FR-AI-02 | 390×844 | [SVG](screens/45_intent_summary.svg) |
| 46_checkin_detail | 打卡详情 | PRD UI-12 / FR-MEMORY-01 | 390×844 | [SVG](screens/46_checkin_detail.svg) |
| 47_city_footprint | 南京 · 城市足迹 | PRD UI-13 / FR-MEMORY-03 | 390×901 | [SVG](screens/47_city_footprint.svg) |
| 48_privacy_settings | 隐私与数据 | PRD UI-17 / FR-SHARE-03 | 390×844 | [SVG](screens/48_privacy_settings.svg) |
| 49_ai_import | 导入旅行攻略 | AI V2 / 排期消息协议 | 390×844 | [SVG](screens/49_ai_import.svg) |
| 50_navigation | 前往下一站 | PRD UI-10 / FR-EXEC-03 | 390×844 | [SVG](screens/50_navigation.svg) |

## 使用
打开 preview.html 可按页查看 SVG，或解压 qinglv-light-roaming-v2.zip。源文件可导入支持 SVG 的矢量编辑器。原文档中的角色、数据安全、锁定预订、离线许可边界继续生效。
