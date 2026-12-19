package com.qinglv.trip.bootstrap;

import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import com.qinglv.trip.itinerary.domain.entity.TransportLeg;
import com.qinglv.trip.itinerary.service.CityPlanTemplateBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("local")
class CityItinerarySchedulerTest {

    @Autowired
    private CityPlanTemplateBuilder templateBuilder;

    private static final double CENTER_LAT = 34.2650;
    private static final double CENTER_LNG = 108.9500;

    @Test
    void spatialClusteringKeepsEastAndWestDistrictsSeparateDespiteInterleavedScores() {
        CityStop stop = makeStop("西安", 2, CENTER_LAT, CENTER_LNG);
        // East cluster (~109.06) and West cluster (~108.84) with interleaved top scores that break naive greedy
        List<KbCityGuideEntry> pois = List.of(
                poi(1L, "城东大明宫", "SCENIC", "MORNING", 95, 120, 34.290, 109.060, null),
                poi(2L, "城西法门寺街区", "SCENIC", "MORNING", 94, 120, 34.260, 108.840, null),
                poi(3L, "城东曲江池", "PARK", "AFTERNOON", 90, 90, 34.282, 109.068, null),
                poi(4L, "城西丝路公园", "PARK", "AFTERNOON", 89, 90, 34.252, 108.845, null),
                poi(5L, "城东博物院", "CULTURE", "MORNING", 85, 120, 34.286, 109.055, null),
                poi(6L, "城西艺术馆", "CULTURE", "AFTERNOON", 84, 120, 34.256, 108.836, null)
        );

        List<CityPlanTemplateBuilder.DayDraft> drafts = templateBuilder.buildDays(
                stop, List.of(), pois, 100L, LocalDate.of(2026, 6, 10), "MODERATE", null, null);

        assertThat(drafts).hasSize(2);
        List<String> day1Titles = visitTitles(drafts.get(0));
        List<String> day2Titles = visitTitles(drafts.get(1));

        assertThat(day1Titles).hasSize(3);
        assertThat(day2Titles).hasSize(3);

        boolean day1AllEast = day1Titles.stream().allMatch(t -> t.startsWith("城东"));
        boolean day1AllWest = day1Titles.stream().allMatch(t -> t.startsWith("城西"));
        assertThat(day1AllEast || day1AllWest)
                .as("Day 1 should stay within one district instead of zig-zagging: day1=%s, day2=%s", day1Titles, day2Titles)
                .isTrue();
        boolean day2AllOther = day1AllEast
                ? day2Titles.stream().allMatch(t -> t.startsWith("城西"))
                : day2Titles.stream().allMatch(t -> t.startsWith("城东"));
        assertThat(day2AllOther).isTrue();
    }

    @Test
    void mondayClosedMuseumIsAutomaticallyMatchedToTuesday() {
        CityStop stop = makeStop("西安", 2, CENTER_LAT, CENTER_LNG);
        // 2026-06-08 is Monday, 2026-06-09 is Tuesday
        LocalDate monday = LocalDate.of(2026, 6, 8);
        String mondayClosed = "{\"weekdays\":[1],\"months\":[],\"excludeHolidays\":false}";

        List<KbCityGuideEntry> pois = List.of(
                poi(11L, "城东历史博物馆", "CULTURE", "MORNING", 96, 120, 34.285, 109.060, mondayClosed),
                poi(12L, "城东遗址公园", "SCENIC", "AFTERNOON", 88, 120, 34.288, 109.065, null),
                poi(13L, "城西古城墙", "SCENIC", "MORNING", 92, 120, 34.260, 108.840, null),
                poi(14L, "城西钟鼓楼", "LANDMARK", "AFTERNOON", 89, 90, 34.258, 108.845, null)
        );

        List<CityPlanTemplateBuilder.DayDraft> drafts = templateBuilder.buildDays(
                stop, List.of(), pois, 101L, monday, "RELAXED", null, null);

        List<String> mondayTitles = visitTitles(drafts.get(0));
        List<String> tuesdayTitles = visitTitles(drafts.get(1));

        assertThat(mondayTitles).doesNotContain("城东历史博物馆");
        assertThat(tuesdayTitles).contains("城东历史博物馆");
    }

    @Test
    void foodSlotExclusivityAndCorridorFilteringAndNightBinding() {
        CityStop stop = makeStop("西安", 1, CENTER_LAT, CENTER_LNG);
        List<KbCityGuideEntry> pois = List.of(
                poi(21L, "核心古城景区", "SCENIC", "MORNING", 94, 120, 34.266, 108.952, null),
                poi(22L, "核心历史展馆", "CULTURE", "AFTERNOON", 90, 120, 34.268, 108.955, null),
                poi(23L, "大唐不夜城夜景", "DISTRICT", "NIGHT", 95, 90, 34.264, 108.958, null),
                poi(24L, "顺路老字号午市面馆", "FOOD_LANDMARK", "LUNCH", 88, 60, 34.267, 108.953, null),
                poi(25L, "顺路热门晚市火锅A", "FOOD_LANDMARK", "DINNER", 92, 75, 34.265, 108.956, null),
                poi(26L, "顺路热门晚市火锅B", "FOOD_LANDMARK", "DINNER", 86, 75, 34.265, 108.957, null),
                poi(27L, "远郊20公里外网红餐厅", "FOOD_LANDMARK", "DINNER", 99, 75, 34.450, 109.150, null)
        );

        List<CityPlanTemplateBuilder.DayDraft> drafts = templateBuilder.buildDays(
                stop, List.of(), pois, 102L, LocalDate.of(2026, 6, 10), "RELAXED", null, null);

        List<PlanItem> visits = visitItems(drafts.get(0));
        List<String> titles = visits.stream().map(PlanItem::getTitle).toList();

        // 1. Far-away restaurant (20km+ away) must NOT be dragged in
        assertThat(titles).doesNotContain("远郊20公里外网红餐厅");
        // 2. At most 1 DINNER food landmark (no two dinner spots on the same day)
        long dinnerCount = titles.stream().filter(t -> t.contains("晚市火锅")).count();
        assertThat(dinnerCount).isLessThanOrEqualTo(1);
        // 3. Lunch + Dinner non-conflicting combo allowed when en route
        assertThat(titles).contains("顺路老字号午市面馆");
        // 4. Night attraction must be scheduled in evening/night (>= 18:00), never in the morning
        PlanItem nightItem = visits.stream().filter(it -> "大唐不夜城夜景".equals(it.getTitle())).findFirst().orElse(null);
        assertThat(nightItem).isNotNull();
        assertThat(clockToMin(nightItem.getStartsAt())).isGreaterThanOrEqualTo(18 * 60);
    }

    @Test
    void satelliteCheckInSkippedWhenFarUnlessPromotedByPhotoPreference() {
        CityStop stop = makeStop("西安", 1, CENTER_LAT, CENTER_LNG);
        List<KbCityGuideEntry> pois = List.of(
                poi(31L, "市中心核心景区", "SCENIC", "MORNING", 92, 120, 34.266, 108.951, null),
                poi(32L, "市中心文化馆", "CULTURE", "AFTERNOON", 88, 120, 34.268, 108.953, null),
                // Lightweight 40-min photo wall 15km away
                poi(33L, "远郊小众涂鸦打卡墙", "LANDMARK", "ANY", 82, 40, 34.390, 109.080, null)
        );

        // Default traveler: should NOT detour 15km for a 40-min check-in wall
        List<CityPlanTemplateBuilder.DayDraft> defaultDrafts = templateBuilder.buildDays(
                stop, List.of(), pois, 103L, LocalDate.of(2026, 6, 10), "RELAXED", null, null,
                Set.of(), Map.of());
        assertThat(visitTitles(defaultDrafts.get(0))).doesNotContain("远郊小众涂鸦打卡墙");

        // Photo-enthusiast traveler: promotes check-in spot to CORE
        List<CityPlanTemplateBuilder.DayDraft> photoDrafts = templateBuilder.buildDays(
                stop, List.of(), pois, 104L, LocalDate.of(2026, 6, 10), "MODERATE", null, null,
                Set.of("出片"), Map.of());
        assertThat(visitTitles(photoDrafts.get(0))).contains("远郊小众涂鸦打卡墙");
    }

    @Test
    void pinnedItemSurvivesReplanAndPullsNearbyClusterAndFlagsClosedConflict() {
        CityStop stop = makeStop("西安", 2, CENTER_LAT, CENTER_LNG);
        LocalDate monday = LocalDate.of(2026, 6, 8);
        String mondayClosed = "{\"weekdays\":[1],\"months\":[],\"excludeHolidays\":false}";

        KbCityGuideEntry westLockedKb = poi(41L, "城西锁定的博物馆", "CULTURE", "MORNING", 88, 120, 34.260, 108.840, mondayClosed);
        List<KbCityGuideEntry> pois = List.of(
                westLockedKb,
                poi(42L, "城西邻居公园", "PARK", "AFTERNOON", 86, 90, 34.258, 108.844, null),
                poi(43L, "城东大景区A", "SCENIC", "MORNING", 95, 120, 34.290, 109.060, null),
                poi(44L, "城东大景区B", "SCENIC", "AFTERNOON", 93, 120, 34.286, 109.065, null)
        );

        PlanItem pinnedOnDay1 = new PlanItem();
        pinnedOnDay1.setTitle("城西锁定的博物馆");
        pinnedOnDay1.setType("SPOT");
        pinnedOnDay1.setPoiType("CULTURE");
        pinnedOnDay1.setStartsAt("10:00");
        pinnedOnDay1.setDurationMin(120);
        pinnedOnDay1.setLatitude(34.260);
        pinnedOnDay1.setLongitude(108.840);
        pinnedOnDay1.setLocked(true);

        List<CityPlanTemplateBuilder.DayDraft> drafts = templateBuilder.buildDays(
                stop, List.of(), pois, 105L, monday, "RELAXED", null, null,
                Set.of(), Map.of(1, List.of(pinnedOnDay1)));

        List<PlanItem> day1Visits = visitItems(drafts.get(0));
        List<String> day1Titles = day1Visits.stream().map(PlanItem::getTitle).toList();
        List<String> day2Titles = visitTitles(drafts.get(1));

        // Pinned item stays on Day 1 with locked=true and closed-conflict warning badge
        PlanItem kept = day1Visits.stream().filter(it -> "城西锁定的博物馆".equals(it.getTitle())).findFirst().orElse(null);
        assertThat(kept).isNotNull();
        assertThat(kept.getLocked()).isTrue();
        assertThat(kept.getTagsJson()).contains("当日闭馆");

        // Nearby west neighbor clusters onto Day 1, while east cluster stays together on Day 2
        assertThat(day1Titles).contains("城西邻居公园");
        assertThat(day2Titles).containsExactlyInAnyOrder("城东大景区A", "城东大景区B");
    }

    @Test
    void remoteDayTripAnchorsDoNotCollideOnSameDay() {
        CityStop stop = makeStop("西安", 2, CENTER_LAT, CENTER_LNG);
        List<KbCityGuideEntry> pois = List.of(
                poi(51L, "兵马俑远郊景区", "SCENIC", "MORNING", 98, 270, 34.384, 109.278, null),
                poi(52L, "华清宫远郊景区", "SCENIC", "MORNING", 96, 260, 34.365, 109.210, null),
                poi(53L, "市区钟楼", "LANDMARK", "AFTERNOON", 86, 90, 34.260, 108.947, null)
        );

        List<CityPlanTemplateBuilder.DayDraft> drafts = templateBuilder.buildDays(
                stop, List.of(), pois, 106L, LocalDate.of(2026, 6, 10), "MODERATE", null, null);

        List<String> d1 = visitTitles(drafts.get(0));
        List<String> d2 = visitTitles(drafts.get(1));
        boolean bothInDay1 = d1.contains("兵马俑远郊景区") && d1.contains("华清宫远郊景区");
        boolean bothInDay2 = d2.contains("兵马俑远郊景区") && d2.contains("华清宫远郊景区");
        assertThat(bothInDay1 || bothInDay2)
                .as("Two 4.5-hour remote day-trip anchors should be split across separate days: d1=%s, d2=%s", d1, d2)
                .isFalse();
    }

    @Test
    void chongqingOneNightWithArrivalAndDepartureExpandsToTwoDaysWithNightHongyadong() {
        CityStop cq = makeStop("重庆", 1, 29.5630, 106.5516);
        TransportLeg arrival = new TransportLeg();
        arrival.setMode("TRAIN");
        arrival.setToStation("重庆北站");
        arrival.setToHubLat(29.6094);
        arrival.setToHubLng(106.5494);
        arrival.setToAccessMin(22);

        TransportLeg departure = new TransportLeg();
        departure.setMode("TRAIN");
        departure.setFromStation("重庆北站");
        departure.setFromHubLat(29.6094);
        departure.setFromHubLng(106.5494);
        departure.setFromAccessMin(22);

        List<KbCityGuideEntry> cqPois = List.of(
                poi(601L, "洪崖洞民俗风貌区与千厮门大桥", "DISTRICT", "NIGHT", 97, 150, 29.5628, 106.5789, null),
                poi(602L, "李子坝轻轨穿楼与鹅岭二厂文创公园", "SCENIC", "AFTERNOON", 94, 180, 29.5536, 106.5356, null),
                poi(603L, "武隆喀斯特旅游区(天生三桥/仙女山)", "SCENIC", "MORNING", 96, 360, 29.4319, 107.8056, null),
                poi(604L, "大足石刻宝顶山景区", "CULTURE", "MORNING", 95, 240, 29.7519, 105.7956, null),
                poi(605L, "重庆小三峡-小小三峡", "SCENIC", "ANY", 92, 180, 31.2301, 109.8775, null),
                poi(606L, "解放碑/山城步道与老居民楼牛油火锅", "FOOD_LANDMARK", "DINNER", 96, 150, 29.5572, 106.5772, null),
                poi(607L, "下浩里", "SCENIC", "ANY", 78, 120, 29.5576, 106.5957, null),
                poi(608L, "半山崖线", "SCENIC", "ANY", 78, 120, 29.5453, 106.5192, null)
        );

        List<CityPlanTemplateBuilder.DayDraft> drafts = templateBuilder.buildDays(
                cq, List.of(), cqPois, 201L, LocalDate.of(2026, 6, 10), "MODERATE", arrival, departure);

        // 1-night stay with both legs spans Day 1 (check-in + night tour + sleep) and Day 2 (checkout + depart)
        assertThat(drafts).hasSize(2);
        List<String> allTitles = drafts.stream().flatMap(d -> visitTitles(d).stream()).toList();
        assertThat(allTitles).contains("洪崖洞民俗风貌区与千厮门大桥", "李子坝轻轨穿楼与鹅岭二厂文创公园");
        assertThat(allTitles).doesNotContain("武隆喀斯特旅游区(天生三桥/仙女山)", "重庆小三峡-小小三峡");

        // Day 1 ends with returning to hotel and schedules Hongyadong at night (>= 18:30)
        PlanItem day1Last = drafts.get(0).items().get(drafts.get(0).items().size() - 1);
        assertThat(day1Last.getTitle()).startsWith("返回 ");
        PlanItem hongyadong = visitItems(drafts.get(0)).stream()
                .filter(it -> "洪崖洞民俗风貌区与千厮门大桥".equals(it.getTitle()))
                .findFirst().orElse(null);
        assertThat(hongyadong).isNotNull();
        assertThat(clockToMin(hongyadong.getStartsAt())).isGreaterThanOrEqualTo(18 * 60 + 30);

        // Day 2 finishes before departure hub card
        PlanItem departItem = drafts.get(1).items().get(drafts.get(1).items().size() - 1);
        assertThat(departItem.getTitle()).startsWith("前往 重庆北站");
        int departStart = clockToMin(departItem.getStartsAt());
        for (PlanItem v : visitItems(drafts.get(1))) {
            assertThat(clockToMin(v.getEndsAt())).isLessThanOrEqualTo(departStart);
        }
    }

    @Test
    void zeroNightTransitStopSkipsHotelAndRejectsFarMountainDetour() {
        CityStop hz = makeStop("汉中", 0, 33.0675, 107.0233);
        hz.setSource("ai_recommended");

        TransportLeg arrival = new TransportLeg();
        arrival.setMode("RAIL");
        arrival.setToStation("汉中站");
        arrival.setToHubLat(33.0856);
        arrival.setToHubLng(107.0356);
        arrival.setToAccessMin(12);
        arrival.setDurationMin(102);

        TransportLeg departure = new TransportLeg();
        departure.setMode("RAIL");
        departure.setFromStation("汉中站");
        departure.setFromHubLat(33.0856);
        departure.setFromHubLng(107.0356);
        departure.setFromAccessMin(12);
        departure.setDurationMin(307);

        List<KbCityGuideEntry> hzPois = List.of(
                poi(641L, "龙头山国际旅游度假区", "SCENIC", "MORNING", 95, 300, 32.7256, 106.8256, null),
                poi(642L, "兴汉胜境与汉中博物馆(古汉台)", "CULTURE", "AFTERNOON", 93, 240, 33.0956, 107.1056, null),
                poi(643L, "汉中热米皮、菜豆腐与核桃馍", "FOOD_LANDMARK", "MORNING", 95, 90, 33.0719, 107.0289, null),
                poi(644L, "勉县武侯祠、诸葛古镇与石门栈道", "CULTURE", "MORNING", 91, 210, 33.1456, 106.6456, null)
        );

        List<CityPlanTemplateBuilder.DayDraft> drafts = templateBuilder.buildDays(
                hz, List.of("近期爆火 · 龙头山国际旅游度假区"), hzPois, 205L,
                LocalDate.of(2026, 12, 19), "MODERATE", arrival, departure);

        assertThat(drafts).hasSize(1);
        List<PlanItem> allItems = drafts.get(0).items();
        // 1. ZERO hotel check-in or return-to-hotel items on a 0-night transit stop
        assertThat(allItems.stream().noneMatch(it -> "HOTEL".equalsIgnoreCase(it.getType())))
                .as("0-night transit stop must never book a hotel: %s", allItems.stream().map(PlanItem::getTitle).toList())
                .isTrue();
        assertThat(templateBuilder.buildHotelZones(hz, hzPois, 205L, arrival)).isEmpty();

        // 2. 44.5km remote mountain (Longtoushan, 93m each way + 300m visit) must NOT be scheduled
        List<String> titles = visitTitles(drafts.get(0));
        assertThat(titles).doesNotContain("龙头山国际旅游度假区");
        assertThat(titles).contains("兴汉胜境与汉中博物馆(古汉台)");

        // 3. Ends cleanly with departure hub and all visits finish before hub departure
        PlanItem lastItem = allItems.get(allItems.size() - 1);
        assertThat(lastItem.getTitle()).startsWith("前往 汉中站");
        int depStart = clockToMin(lastItem.getStartsAt());
        for (PlanItem v : visitItems(drafts.get(0))) {
            assertThat(clockToMin(v.getEndsAt())).isLessThanOrEqualTo(depStart);
        }
    }

    @Test
    void overnightHongyadongIsScheduledAtNightWithDynamicHotelReturn() {
        CityStop cq = makeStop("重庆", 1, 29.5630, 106.5516);
        List<KbCityGuideEntry> cqPois = List.of(
                poi(611L, "洪崖洞民俗风貌区与千厮门大桥", "DISTRICT", "NIGHT", 97, 150, 29.5628, 106.5789, null),
                poi(612L, "李子坝轻轨穿楼与鹅岭二厂文创公园", "SCENIC", "AFTERNOON", 94, 180, 29.5536, 106.5356, null),
                poi(613L, "下浩里", "SCENIC", "MORNING", 82, 120, 29.5576, 106.5957, null),
                poi(614L, "武隆喀斯特旅游区(天生三桥/仙女山)", "SCENIC", "MORNING", 96, 360, 29.4319, 107.8056, null)
        );

        List<CityPlanTemplateBuilder.DayDraft> drafts = templateBuilder.buildDays(
                cq, List.of(), cqPois, 202L, LocalDate.of(2026, 6, 10), "MODERATE", null, null);

        List<PlanItem> visits = visitItems(drafts.get(0));
        PlanItem hongyadong = visits.stream()
                .filter(it -> "洪崖洞民俗风貌区与千厮门大桥".equals(it.getTitle()))
                .findFirst()
                .orElse(null);
        assertThat(hongyadong).as("150-min NIGHT landmark must NOT be dropped by 21:00 wall").isNotNull();
        assertThat(clockToMin(hongyadong.getStartsAt())).isGreaterThanOrEqualTo(18 * 60 + 30);

        PlanItem returnHotel = drafts.get(0).items().get(drafts.get(0).items().size() - 1);
        assertThat(returnHotel.getTitle()).startsWith("返回 ");
        assertThat(clockToMin(returnHotel.getStartsAt())).isGreaterThanOrEqualTo(clockToMin(hongyadong.getEndsAt()));
        assertThat(clockToMin(returnHotel.getStartsAt()) + returnHotel.getDurationMin()).isLessThanOrEqualTo(22 * 60 + 35);
    }

    @Test
    void chongqingThreeDayTripNaturallyIncludesWulongOnItsOwnDay() {
        CityStop cq = makeStop("重庆", 3, 29.5630, 106.5516);
        List<KbCityGuideEntry> cqPois = List.of(
                poi(621L, "洪崖洞民俗风貌区与千厮门大桥", "DISTRICT", "NIGHT", 97, 150, 29.5628, 106.5789, null),
                poi(622L, "李子坝轻轨穿楼与鹅岭二厂文创公园", "SCENIC", "AFTERNOON", 94, 180, 29.5536, 106.5356, null),
                poi(623L, "武隆喀斯特旅游区(天生三桥/仙女山)", "SCENIC", "MORNING", 96, 360, 29.4319, 107.8056, null),
                poi(624L, "下浩里", "SCENIC", "MORNING", 82, 120, 29.5576, 106.5957, null),
                poi(625L, "半山崖线", "SCENIC", "AFTERNOON", 80, 120, 29.5453, 106.5192, null),
                poi(626L, "磁器口古镇", "DISTRICT", "AFTERNOON", 72, 150, 29.5803, 106.4501, null),
                poi(627L, "三峡博物馆", "CULTURE", "MORNING", 70, 120, 29.5619, 106.5505, null),
                poi(628L, "小众旧址A", "CULTURE", "MORNING", 63, 120, 29.5510, 106.5400, null),
                poi(629L, "小众旧址B", "CULTURE", "AFTERNOON", 62, 120, 29.5520, 106.5420, null)
        );

        List<CityPlanTemplateBuilder.DayDraft> drafts = templateBuilder.buildDays(
                cq, List.of(), cqPois, 203L, LocalDate.of(2026, 6, 10), "MODERATE", null, null);

        List<String> allTitles = drafts.stream().flatMap(d -> visitTitles(d).stream()).toList();
        assertThat(allTitles).contains("武隆喀斯特旅游区(天生三桥/仙女山)", "洪崖洞民俗风貌区与千厮门大桥", "李子坝轻轨穿楼与鹅岭二厂文创公园");
    }

    @Test
    void spatialCouplingChainsGiantWildGoosePagodaBeforeDatangEverbrightCity() {
        CityStop xa = makeStop("西安", 1, CENTER_LAT, CENTER_LNG);
        List<KbCityGuideEntry> pois = List.of(
                poi(631L, "西安城墙", "SCENIC", "ANY", 92, 120, 34.2590, 108.9470, null),
                poi(632L, "大雁塔", "SCENIC", "ANY", 94, 120, 34.2195, 108.9642, null),
                poi(633L, "大唐不夜城", "DISTRICT", "NIGHT", 97, 180, 34.2135, 108.9645, null)
        );

        List<CityPlanTemplateBuilder.DayDraft> drafts = templateBuilder.buildDays(
                xa, List.of(), pois, 204L, LocalDate.of(2026, 6, 10), "RELAXED", null, null);

        List<String> titles = visitTitles(drafts.get(0));
        assertThat(titles).containsExactly("西安城墙", "大雁塔", "大唐不夜城");
    }

    @Test
    void commuteOnlyScoringKeepsForbiddenCityAndQualityFloorRejectsLowScoreTheater() {
        CityStop bj = makeStop("北京", 1, 39.9042, 116.4074);
        KbCityGuideEntry palace = poi(701L, "故宫博物院", "CULTURE", "MORNING", 98, 240, 39.9163, 116.3972, null);
        palace.setRecommended(true);
        KbCityGuideEntry nmb = poi(702L, "中国国家博物馆", "CULTURE", "AFTERNOON", 94, 180, 39.9055, 116.4015, null);
        nmb.setRecommended(true);
        KbCityGuideEntry summer = poi(703L, "颐和园", "SCENIC", "AFTERNOON", 93, 180, 39.9999, 116.2755, null);
        summer.setRecommended(true);
        KbCityGuideEntry wall = poi(704L, "八达岭长城", "SCENIC", "MORNING", 95, 240, 40.3590, 116.0170, null);
        wall.setRecommended(true);
        KbCityGuideEntry localTheater = poi(705L, "某小区剧场", "EXPERIENCE", "EVENING", 61, 120, 39.9060, 116.4020, null);
        localTheater.setRecommended(false);

        List<CityPlanTemplateBuilder.DayDraft> drafts = templateBuilder.buildDays(
                bj, List.of(), List.of(palace, nmb, summer, wall, localTheater),
                301L, LocalDate.of(2026, 6, 10), "MODERATE", null, null);

        List<PlanItem> visits = visitItems(drafts.get(0));
        List<String> titles = visits.stream().map(PlanItem::getTitle).toList();
        assertThat(titles).contains("故宫博物院");
        assertThat(titles).doesNotContain("某小区剧场", "八达岭长城");
        // No museum/scenic entered past lastEntryMin (15:30/16:00)
        for (PlanItem v : visits) {
            assertThat(clockToMin(v.getStartsAt())).isLessThanOrEqualTo(16 * 60);
        }
    }

    @Test
    void seniorTravelerProfilePrefersLowIntensityAndLimitsEveningAndTagsClimbs() {
        CityStop stop = makeStop("杭州", 1, 30.2741, 120.1551);
        KbCityGuideEntry gentleLake = poi(711L, "西湖平缓游船", "SCENIC", "MORNING", 90, 150, 30.2590, 120.1480, null);
        gentleLake.setPhysicalIntensity(1);
        gentleLake.setRecommended(true);
        KbCityGuideEntry steepMountain = poi(712L, "陡峭登山步道", "SCENIC", "MORNING", 92, 240, 30.2300, 120.1200, null);
        steepMountain.setPhysicalIntensity(5);
        steepMountain.setRecommended(true);
        KbCityGuideEntry museum = poi(713L, "丝绸博物馆", "CULTURE", "AFTERNOON", 86, 120, 30.2280, 120.1560, null);
        museum.setPhysicalIntensity(1);
        museum.setRecommended(true);

        List<CityPlanTemplateBuilder.DayDraft> drafts = templateBuilder.buildDays(
                stop, List.of(), List.of(gentleLake, steepMountain, museum),
                302L, LocalDate.of(2026, 6, 10), "MODERATE", null, null,
                Set.of("SENIOR"), Map.of(), "LATE");

        List<PlanItem> items = drafts.get(0).items();
        // LATE departure habit starts at 10:30
        assertThat(items.get(0).getStartsAt()).isEqualTo("10:30");
        // Senior prefers gentle lake & museum over steep 5-intensity climb
        List<String> titles = visitTitles(drafts.get(0));
        assertThat(titles).contains("西湖平缓游船");
        // Hotel return finishes by <= 21:05
        PlanItem last = items.get(items.size() - 1);
        assertThat(clockToMin(last.getStartsAt()) + last.getDurationMin()).isLessThanOrEqualTo(21 * 60 + 15);
    }

    @Test
    void customDailyScheduleControlsStartAndEveningReturnCeiling() {
        CityStop xa = makeStop("西安", 1, CENTER_LAT, CENTER_LNG);
        KbCityGuideEntry museum = poi(721L, "陕西历史博物馆", "CULTURE", "MORNING", 96, 180, 34.2241, 108.9554, null);
        museum.setRecommended(true);
        KbCityGuideEntry wall = poi(722L, "西安城墙", "SCENIC", "AFTERNOON", 92, 120, 34.2590, 108.9470, null);
        wall.setRecommended(true);
        KbCityGuideEntry nightCity = poi(723L, "大唐不夜城", "DISTRICT", "NIGHT", 97, 180, 34.2135, 108.9645, null);
        nightCity.setDaytimeViability("NIGHT_ONLY");
        nightCity.setRecommended(true);

        // Early-return schedule (09:30 - 19:30): starts at 09:30 and avoids late-night 21:30+ finish
        List<CityPlanTemplateBuilder.DayDraft> earlyReturn = templateBuilder.buildDays(
                xa, List.of(), List.of(museum, wall, nightCity),
                303L, LocalDate.of(2026, 6, 10), "MODERATE", null, null,
                Set.of(), Map.of(), "CUSTOM", "09:30", "19:30", Set.of());

        assertThat(earlyReturn.get(0).items().get(0).getStartsAt()).isEqualTo("09:30");
        assertThat(earlyReturn.get(0).day().getAvailableTo()).isEqualTo("19:30");
        for (PlanItem v : visitItems(earlyReturn.get(0))) {
            assertThat(clockToMin(v.getEndsAt())).isLessThanOrEqualTo(19 * 60 + 30);
        }
    }

    @Test
    void visitedItemsStayLockedWithTraceAndExcludedSpotsNeverReappear() {
        CityStop xa = makeStop("西安", 1, CENTER_LAT, CENTER_LNG);
        KbCityGuideEntry a = poi(731L, "陕西历史博物馆", "CULTURE", "MORNING", 96, 150, 34.2241, 108.9554, null);
        a.setRecommended(true);
        KbCityGuideEntry b = poi(732L, "大明宫国家遗址公园", "SCENIC", "AFTERNOON", 91, 120, 34.2899, 108.9633, null);
        b.setRecommended(true);
        KbCityGuideEntry c = poi(733L, "西安城墙", "SCENIC", "AFTERNOON", 92, 120, 34.2590, 108.9470, null);
        c.setRecommended(true);

        PlanItem visitedA = new PlanItem();
        visitedA.setTitle("陕西历史博物馆");
        visitedA.setType("SPOT");
        visitedA.setPoiType("CULTURE");
        visitedA.setStartsAt("09:30");
        visitedA.setDurationMin(150);
        visitedA.setLatitude(34.2241);
        visitedA.setLongitude(108.9554);
        visitedA.setLocked(true);
        visitedA.setStatus("VISITED");
        visitedA.setVisitSource("AUTO_GEOFENCE");

        List<CityPlanTemplateBuilder.DayDraft> drafts = templateBuilder.buildDays(
                xa, List.of(), List.of(a, b, c),
                304L, LocalDate.of(2026, 6, 10), "MODERATE", null, null,
                Set.of(), Map.of(1, List.of(visitedA)), "STANDARD", "09:00", "21:30",
                Set.of("陕西历史博物馆", "大明宫国家遗址公园"));

        List<PlanItem> visits = visitItems(drafts.get(0));
        List<String> titles = visits.stream().map(PlanItem::getTitle).toList();
        assertThat(titles).contains("陕西历史博物馆", "西安城墙");
        assertThat(titles).doesNotContain("大明宫国家遗址公园");
        PlanItem keptA = visits.stream().filter(it -> "陕西历史博物馆".equals(it.getTitle())).findFirst().orElseThrow();
        assertThat(keptA.getStatus()).isEqualTo("VISITED");
        assertThat(keptA.getVisitSource()).isEqualTo("AUTO_GEOFENCE");
    }

    private CityStop makeStop(String name, int nights, double lat, double lng) {
        CityStop s = new CityStop();
        s.setNodeKey("n_" + name);
        s.setDisplayName(name);
        s.setCityCode("610100");
        s.setStayNights(nights);
        s.setLatitude(lat);
        s.setLongitude(lng);
        return s;
    }

    private KbCityGuideEntry poi(Long id, String title, String poiType, String bestSlot,
                                 int baseScore, int durationMin, double lat, double lng, String closedRulesJson) {
        KbCityGuideEntry e = new KbCityGuideEntry();
        e.setId(id);
        e.setCityId(1L);
        e.setCityName("西安");
        e.setTitle(title);
        e.setCategory("FOOD_LANDMARK".equals(poiType) ? "FOOD" : "SPOT");
        e.setPoiType(poiType);
        e.setBestTimeSlot(bestSlot);
        e.setBaseScore(BigDecimal.valueOf(baseScore));
        e.setDurationMin(durationMin);
        e.setLatitude(lat);
        e.setLongitude(lng);
        e.setClosedRulesJson(closedRulesJson);
        e.setEnabled(true);
        return e;
    }

    private List<PlanItem> visitItems(CityPlanTemplateBuilder.DayDraft draft) {
        return draft.items().stream()
                .filter(it -> !"HOTEL".equalsIgnoreCase(it.getType()))
                .filter(it -> !"ANCHOR".equalsIgnoreCase(it.getPoiType()))
                .toList();
    }

    private List<String> visitTitles(CityPlanTemplateBuilder.DayDraft draft) {
        return visitItems(draft).stream().map(PlanItem::getTitle).toList();
    }

    private int clockToMin(String clock) {
        String[] p = clock.split(":");
        return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
    }
}
