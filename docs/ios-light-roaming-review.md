# 轻旅 iOS 逐页核对 · 轻盈漫游

分支 `ui/light-roaming-refresh`。范围为 iOS 17 SwiftUI 应用，运营后台及服务端保持原样。

## 验证边界

在 Windows 上核对了 SwiftUI 入口、设计稿、布局说明和资源。以下是源码检查结果。没有 Xcode、iOS SDK 和模拟器，未完成编译、运行时审查、接口联调或截图验收。360、390、430 pt 截图全部待补。无独立页面处保留现有业务范围。

## 首页与逐段交通复核

基线为 `origin/main` 的 `976ff03`。这次只调整 iOS 展示层和文档，规划、会话请求、模型和服务端沿用主分支。

- S02 首页保留问候、出发地、灵感横幅、四个快捷意图、AI 入口、进行中行程、足迹和固定输入。输入后复用现有会话初始消息，空输入下麦克风进入语音会话。
- S03、S04、S06、S22 的 [曲线组件](../apps/ios/DesignSystem/Components/CurvedCityRouteFlow.swift) 在每段两端标城市、角色或住宿晚数，中间显示图标、交通名称、方向、耗时。每行至多两段，宽度不足时逐段显示。续行重复上一行终点，返程按节点标识区分。推荐卡的“分段交通”可展开查看出发站与到达站。
- S08、S12 共用同一交通图标映射。路线详情与全屏地图沿用原始节点和坐标，地图上的图例仅汇总方式，具体每段见路线图。
- [展示数据整理](../apps/ios/DesignSystem/Components/RoutePresentation.swift) 按有序节点的相邻 `key` 配对 `legs[].fromKey / toKey`。缺段、重复匹配、未知方式显示待定，无时长显示破折号。缺失必填字段导致整条响应无法解码的情况仍由原有客户端处理。
- 已在 Windows Swift 6.4.3 下用临时测试验证乱序、多种交通、同城返程、缺段、重复段、站名回退、0–30 个节点的行覆盖和时长格式。未验证 SwiftUI 实际布局。三档截图需重点覆盖长城市名、跨行衔接、连续换乘和无站点数据。

### 后端字段

当前无需新增必传字段。[规划服务](../server/trip-planning/src/main/java/com/qinglv/trip/planning/service/RouteOptimizerService.java) 已提供 `nodes[].key`、`legs[].fromKey/toKey/mode/durationMinutes/fromStation/toStation`。新求解器用 HSR、TRAIN、FLIGHT、DRIVE、BUS，兼容旧 RAIL、SLEEPER、CAR、COACH。卡片全程时长取 `totalTravelMinutes`，新求解器还计入接驳时间，可能大于分段车程之和。

如果一对城市之间还要细分多个交通工具，建议后端为每个 leg 增加有序的 `segments[]`，逐段提供 mode、fromStation、toStation、durationMinutes。当前模型仅有每对城市的主交通方式，不能据此推断换乘或接驳工具。卧铺也需要单段标识，不能将方案级 OVERNIGHT_SLEEPER 标签赋给每一段火车。

## 页面和入口

[布局总则](../stitch_ui/qinglv-light-roaming-v2/LAYOUT_GUIDE.md) · [规范](旅行App_UI规范文档_V2.0.md) · [设计变量](旅行App_DesignTokens_V2.0.json)

每行的布局链接含该页全部指定图标、插画路径和位置。插画列列出设计要求，实际封面优先使用接口图片，动态城市和交通方式使用对应场景，缺少对应场景时用旅程插画。素材来自 [assets](../stitch_ui/qinglv-light-roaming-v2/assets/README.md)，应用内路径为 `apps/ios/Resources/Assets.xcassets/illus_<名称>.imageset/<名称>.svg` 和 `ic_<名称>.imageset/<名称>.svg`。12 张插画、16 个图标已核对。9 张原始插画含错误的 stroke 属性，应用沿用已修正的本地副本。

|编号与设计图|布局|实现入口|源码核对与缺口|设计插画|
|---|---|---|---|---|
|[S01 · 登录](../stitch_ui/qinglv-light-roaming-v2/screens/01_login.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/01_login.md)|[AuthView](../apps/ios/Features/Auth/AuthView.swift)|江南横幅、登录与激活共用表单，保留环境配置弹窗|jiangnan|
|[S02 · 首页](../stitch_ui/qinglv-light-roaming-v2/screens/02_home.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/02_home.md)|[HomeView](../apps/ios/Features/Home/HomeView.swift)|问候与出发地、精选横幅、快捷意图、AI 入口、进行中行程、三项足迹、固定输入与四个 Tab。语音在会话内采集|jiangnan|
|[S03 · AI 会话](../stitch_ui/qinglv-light-roaming-v2/screens/03_ai_chat.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/03_ai_chat.md)|[AIChatView](../apps/ios/Features/AIChat/AIChatView.swift)|列车欢迎图、条件条、对话、票券与曲线城市路线、固定语音输入|train|
|[S04 · 全部规划](../stitch_ui/qinglv-light-roaming-v2/screens/04_all_plans.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/04_all_plans.md)|[AllPlansView](../apps/ios/Features/RoutePlanning/AllPlansView.swift)|复用城际地图与全屏入口，按方案切图。筛选仍在会话中，选择按钮在各票券内|train, plane, jiangnan|
|[S05 · 方案比较](../stitch_ui/qinglv-light-roaming-v2/screens/05_compare.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/05_compare.md)|[AllPlansView](../apps/ios/Features/RoutePlanning/AllPlansView.swift)|对比嵌入全部规划。费用、天数、换乘及耗时可对照，缺双列基准差额和风险对比|—|
|[S06 · 路线详情](../stitch_ui/qinglv-light-roaming-v2/screens/06_route_detail.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/06_route_detail.md)|[RouteDetailView](../apps/ios/Features/RoutePlanning/RouteDetailView.swift)|封面、指标、曲线、地图、城市、交通、预算、固定确认，景点详情沿用弹窗|jiangnan, nanjing, suzhou, shanghai|
|[S07 · 我的行程](../stitch_ui/qinglv-light-roaming-v2/screens/07_trips.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/07_trips.md)|[TripListView](../apps/ios/Features/Trip/TripListView.swift)|搜索、状态筛选、图文行程卡、空态。兼容暂停及进行中两种状态码|jiangnan, shanghai, panda|
|[S08 · 行程总览](../stitch_ui/qinglv-light-roaming-v2/screens/08_trip_overview.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/08_trip_overview.md)|[TripListView](../apps/ios/Features/Trip/TripListView.swift)|TripDetailView 含头图、指标、地图、时间轴、编辑与固定操作。已结束行程主操作改为回顾，重新开启保留在菜单|jiangnan, nanjing, suzhou, shanghai|
|[S09 · 目的地探索](../stitch_ui/qinglv-light-roaming-v2/screens/09_destination_explore.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/09_destination_explore.md)|—|无独立探索页，首页灵感和城市攻略覆盖部分功能|jiangnan, nanjing, suzhou, shanghai|
|[S10 · 交通住宿](../stitch_ui/qinglv-light-roaming-v2/screens/10_transport_stay.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/10_transport_stay.md)|[TravelModeView](../apps/ios/Features/TravelMode/TravelModeView.swift)|车次和酒店分散在旅行模式，缺独立订单总览|hotel, suzhou|
|[S11 · 行前清单](../stitch_ui/qinglv-light-roaming-v2/screens/11_checklist.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/11_checklist.md)|[TripPrepView](../apps/ios/Features/TripPrep/TripPrepView.swift)|列车插画、清单进度、增删与勾选。无独立提醒|train|
|[S12 · 旅行模式](../stitch_ui/qinglv-light-roaming-v2/screens/12_travel_mode.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/12_travel_mode.md)|[TravelModeView](../apps/ios/Features/TravelMode/TravelModeView.swift)|当前城市及酒店地图、车站与住宿导航、景点列表、暂停与结束。缺完整当天时间轴|nanjing, food|
|[S13 · 变更预览](../stitch_ui/qinglv-light-roaming-v2/screens/13_change_preview.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/13_change_preview.md)|—|未发现按变更前后对照的独立预览|nanjing, museum|
|[S14 · 打卡编辑](../stitch_ui/qinglv-light-roaming-v2/screens/14_checkin.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/14_checkin.md)|[FootprintsView](../apps/ios/Features/Footprints/FootprintsView.swift)|补录弹窗支持地点检索和手动补录，缺照片心情及可见性编辑|nanjing, shanghai|
|[S15 · 足迹地图](../stitch_ui/qinglv-light-roaming-v2/screens/15_footprints.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/15_footprints.md)|[FootprintsView](../apps/ios/Features/Footprints/FootprintsView.swift)|地图、相册、时间线区分展示，三指标及城市列表，打卡按时间倒序|jiangnan, panda, nanjing|
|[S16 · 旅行相册](../stitch_ui/qinglv-light-roaming-v2/screens/16_album.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/16_album.md)|[FootprintsView](../apps/ios/Features/Footprints/FootprintsView.swift)|相册为足迹分段，双列照片与图注。无照片导入确认|jiangnan, food, shanghai, suzhou, panda, train|
|[S17 · 我的](../stitch_ui/qinglv-light-roaming-v2/screens/17_profile.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/17_profile.md)|[ProfileView](../apps/ios/Features/Profile/ProfileView.swift)|旅行身份图、统计、行程足迹、偏好和退出。共享及账本在行程内|journey|
|[S18 · 共享管理](../stitch_ui/qinglv-light-roaming-v2/screens/18_share.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/18_share.md)|[TripPrepView](../apps/ios/Features/TripPrep/TripPrepView.swift)|共享分段含邀请、口令与同行信息。无独立权限管理页|journey|
|[S19 · 离线行程](../stitch_ui/qinglv-light-roaming-v2/screens/19_offline.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/19_offline.md)|—|仅有离线存储逻辑，未发现缓存管理页面|—|
|[S20 · 维护额度](../stitch_ui/qinglv-light-roaming-v2/screens/20_maintenance.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/20_maintenance.md)|—|未发现 iOS 维护额度页，后台不在本次范围|—|
|[S21 · 城市攻略](../stitch_ui/qinglv-light-roaming-v2/screens/21_city_guide.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/21_city_guide.md)|[CityGuideView](../apps/ios/Features/CityGuide/CityGuideView.swift)|城市头图、每日地图、关联时间轴、酒店和行程编辑，保留纠错|nanjing, food|
|[S22 · 路线地图](../stitch_ui/qinglv-light-roaming-v2/screens/22_map_overview.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/22_map_overview.md)|[PlanRouteMap](../apps/ios/Features/RoutePlanning/PlanRouteMap.swift)|全部规划与路线详情共用全屏地图、分段线路和曲线节点摘要，无足迹图层切换|nanjing|
|[S23 · 语音采集](../stitch_ui/qinglv-light-roaming-v2/screens/23_voice_capture.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/23_voice_capture.md)|[AIChatView](../apps/ios/Features/AIChat/AIChatView.swift)|输入栏光晕、飞机插画、录音波形与转写，采用按住录音，需真机检查首帧和录音起始|plane|
|[S24 · 历史对话](../stitch_ui/qinglv-light-roaming-v2/screens/24_chat_history.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/24_chat_history.md)|[AIChatView](../apps/ios/Features/AIChat/AIChatView.swift)|历史弹窗新增标题及路线搜索，保留继续与新建|—|
|[S25 · 地点选择](../stitch_ui/qinglv-light-roaming-v2/screens/25_location_picker.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/25_location_picker.md)|[LocationPickerWidget](../apps/ios/Features/AIChat/Widgets/LocationPickerWidget.swift)|地图、候选与定位。首页切换城市用简版搜索列表|—|
|[S26 · 日期选择](../stitch_ui/qinglv-light-roaming-v2/screens/26_date_picker.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/26_date_picker.md)|[DatePickerWidget](../apps/ios/Features/AIChat/Widgets/DatePickerWidget.swift)|日期范围、快捷天数、原生日历与灵活日期，未拆成三种模式|—|
|[S27 · 偏好选择](../stitch_ui/qinglv-light-roaming-v2/screens/27_preferences.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/27_preferences.md)|[ProfileView](../apps/ios/Features/Profile/ProfileView.swift)|偏好弹窗与会话条件分担交通、节奏及预算|—|
|[S28 · 规划进度](../stitch_ui/qinglv-light-roaming-v2/screens/28_planning_progress.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/28_planning_progress.md)|[AIChatV1Widgets](../apps/ios/Features/AIChat/Widgets/AIChatV1Widgets.swift)|列车插画与阶段状态，是否出现取决于服务端进度消息|train|
|[S29 · 区域推荐](../stitch_ui/qinglv-light-roaming-v2/screens/29_region_recommend.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/29_region_recommend.md)|[AIChatV1Widgets](../apps/ios/Features/AIChat/Widgets/AIChatV1Widgets.swift)|区域组合图文选项和确认，未单独设置头图|jiangnan, nanjing, suzhou, shanghai|
|[S30 · 目的地对比](../stitch_ui/qinglv-light-roaming-v2/screens/30_destination_compare.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/30_destination_compare.md)|—|未发现独立目的地双列对比|nanjing, suzhou|
|[S31 · 可行性调整](../stitch_ui/qinglv-light-roaming-v2/screens/31_feasibility.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/31_feasibility.md)|[AIChatView](../apps/ios/Features/AIChat/AIChatView.swift)|复用条件编辑与错误卡，缺结构化冲突方案|—|
|[S32 · 酒店锚点](../stitch_ui/qinglv-light-roaming-v2/screens/32_hotel_anchor.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/32_hotel_anchor.md)|[CityGuideView](../apps/ios/Features/CityGuide/CityGuideView.swift)|酒店搜索结果地图和名称录入，缺锁定前影响预览|—|
|[S33 · POI 选择](../stitch_ui/qinglv-light-roaming-v2/screens/33_poi_picker.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/33_poi_picker.md)|[CityGuideView](../apps/ios/Features/CityGuide/CityGuideView.swift)|替换弹窗增加搜索、候选地图、图文列表，缺筛选标签和确认预览|museum, nanjing, food|
|[S34 · 日程编辑](../stitch_ui/qinglv-light-roaming-v2/screens/34_itinerary_edit.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/34_itinerary_edit.md)|[CityGuideView](../apps/ios/Features/CityGuide/CityGuideView.swift)|锁定、上下移动与添加在日程内，非拖拽排序|—|
|[S35 · 行程操作](../stitch_ui/qinglv-light-roaming-v2/screens/35_item_actions.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/35_item_actions.md)|[CityGuideView](../apps/ios/Features/CityGuide/CityGuideView.swift)|行程项菜单含锁定、替换等，未独立成页|nanjing|
|[S36 · 订单录入](../stitch_ui/qinglv-light-roaming-v2/screens/36_booking_edit.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/36_booking_edit.md)|[TravelModeView](../apps/ios/Features/TravelMode/TravelModeView.swift)|车次、出发时间与实付，未覆盖通用订单凭证|—|
|[S37 · 方案微调](../stitch_ui/qinglv-light-roaming-v2/screens/37_plan_refine.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/37_plan_refine.md)|[AIChatView](../apps/ios/Features/AIChat/AIChatView.swift)|锚定方案及修改条件，缺变更影响预览|—|
|[S38 · 雨天备选](../stitch_ui/qinglv-light-roaming-v2/screens/38_plan_b.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/38_plan_b.md)|[CityGuideView](../apps/ios/Features/CityGuide/CityGuideView.swift)|替换菜单含雨天备选，缺整日预览|museum, food|
|[S39 · 旅行账本](../stitch_ui/qinglv-light-roaming-v2/screens/39_expenses.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/39_expenses.md)|[TripPrepView](../apps/ios/Features/TripPrep/TripPrepView.swift)|账本分段含旅程插画、支出、预算与记账|journey|
|[S40 · AA 结算](../stitch_ui/qinglv-light-roaming-v2/screens/40_aa_settlement.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/40_aa_settlement.md)|[TripPrepView](../apps/ios/Features/TripPrep/TripPrepView.swift)|结算摘要嵌入账本，未增加转账操作|—|
|[S41 · 旅程回顾](../stitch_ui/qinglv-light-roaming-v2/screens/41_trip_recap.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/41_trip_recap.md)|[TripRecapSheet](../apps/ios/Features/TravelMode/TripRecapSheet.swift)|已结束行程和旅行模式共用回顾，旅程图与三指标，失败可重试，缺精选照片|journey, nanjing, shanghai|
|[S42 · 自驾路线](../stitch_ui/qinglv-light-roaming-v2/screens/42_drive_plan.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/42_drive_plan.md)|[PlanCandidateCardView](../apps/ios/Features/AIChat/Widgets/PlanCandidateCardView.swift)|自驾票券使用公路插画，地图复用城际路线，无分项油费页面|road|
|[S43 · 照片补录](../stitch_ui/qinglv-light-roaming-v2/screens/43_photo_import.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/43_photo_import.md)|—|未发现照片批量补录确认页|nanjing, shanghai|
|[S44 · 规划异常](../stitch_ui/qinglv-light-roaming-v2/screens/44_empty_error.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/44_empty_error.md)|[AIChatV1Widgets](../apps/ios/Features/AIChat/Widgets/AIChatV1Widgets.swift)|异常卡含飞机插画及按状态显示的重试|plane|
|[S45 · 意图确认](../stitch_ui/qinglv-light-roaming-v2/screens/45_intent_summary.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/45_intent_summary.md)|[AIChatView](../apps/ios/Features/AIChat/AIChatView.swift)|条件摘要及修改弹窗，未拆为独立确认页|—|
|[S46 · 打卡详情](../stitch_ui/qinglv-light-roaming-v2/screens/46_checkin_detail.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/46_checkin_detail.md)|[FootprintsView](../apps/ios/Features/Footprints/FootprintsView.swift)|时间线展示打卡及纠错，未发现独立详情编辑页|nanjing|
|[S47 · 城市足迹](../stitch_ui/qinglv-light-roaming-v2/screens/47_city_footprint.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/47_city_footprint.md)|[FootprintsView](../apps/ios/Features/Footprints/FootprintsView.swift)|城市记忆卡与总地图，未独立成页|nanjing|
|[S48 · 隐私数据](../stitch_ui/qinglv-light-roaming-v2/screens/48_privacy_settings.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/48_privacy_settings.md)|—|未发现独立隐私与数据管理页|—|
|[S49 · 攻略导入](../stitch_ui/qinglv-light-roaming-v2/screens/49_ai_import.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/49_ai_import.md)|—|未发现攻略文本导入与地点确认页|—|
|[S50 · 下一站导航](../stitch_ui/qinglv-light-roaming-v2/screens/50_navigation.svg)|[布局](../stitch_ui/qinglv-light-roaming-v2/screens/50_navigation.md)|[InAppNavigationView](../apps/ios/Features/Navigation/InAppNavigationView.swift)|原生地图、目的地、步骤与外部导航。缺独立地图应用选择卡|—|

## 接口核对

- S02、S25 的城市搜索从 `q` 改为服务端 [PlaceController](../server/trip-planning/src/main/java/com/qinglv/trip/planning/controller/PlaceController.java) 已定义的 `keyword`，空查询走 `GET /api/v1/places/popular`。生产会话缺少城市列表时不再填充演示城市。原有离线演示引擎未改。
- S06、S08、S12、S50 只展示返回的时长和位置。车站、酒店和景点缺坐标时不能提供精确导航。行程总览缺枢纽坐标时保留按城市名导航。需要核对线上枢纽坐标覆盖率。
- S13、S31、S37 的差异预览需要明确原方案、变更项与影响。S16、S41、S43 需要确认照片关联、访问权限与导入状态。本轮未增加接口或假数据。

## 运行验收待办

1. 在三档宽度核对登录、首页无横幅与有横幅、无行程与进行中、城市搜索和键盘遮挡。
2. 验证会话轻触输入、长按、取消、拒绝权限、历史搜索、空筛选、多段路线换行、方案地图切换与全屏关闭。
3. 检查行程启停、返程站无景点、攻略替换与酒店地图、清单进度、账本共享、缺失坐标、已完成行程回顾及失败重试。
4. 验证足迹三种视图、补录失败、个人偏好、动态字体、VoiceOver、44 pt 触控范围与安全区。
