package com.qinglv.trip.bootstrap;

import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.dto.CreateConversationRequest;
import com.qinglv.trip.planning.dto.SendMessageRequest;
import com.qinglv.trip.planning.service.ChineseDateHolidayResolver;
import com.qinglv.trip.planning.service.ConversationService;
import com.qinglv.trip.planning.service.IntentParseService;
import com.qinglv.trip.planning.skill.AgentSkill;
import com.qinglv.trip.planning.strategy.AiIntentClassifier;
import com.qinglv.trip.planning.strategy.IntentClassification;
import com.qinglv.trip.planning.strategy.IntentMode;
import com.qinglv.trip.planning.strategy.IntentStrategyDispatcher;
import com.qinglv.trip.planning.strategy.QueryDomain;
import com.qinglv.trip.planning.vo.AgentMessageVO;
import com.qinglv.trip.planning.vo.ConversationVO;
import com.qinglv.trip.planning.vo.SendMessageResponseVO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("local")
class KnowledgeToolAndEdgeCaseTest {

    @Autowired
    private ConversationService conversationService;

    @Autowired
    private IntentParseService intentParseService;

    @Autowired
    private ChineseDateHolidayResolver holidayResolver;

    @Autowired
    private AiIntentClassifier intentClassifier;

    @Test
    void testRecentWorthVisitingRoutesToKnowledgeQaWithoutJumpingToPlanning() {
        CreateConversationRequest createReq = new CreateConversationRequest();
        createReq.setTitle("知识库边界测试");
        ConversationVO conv = conversationService.createConversation(1L, createReq);

        SendMessageRequest msgReq = new SendMessageRequest();
        msgReq.setContent("最近哪个城市值得去？");
        msgReq.setCurrentCity("西安");
        SendMessageResponseVO resp = conversationService.sendMessage(1L, Long.valueOf(conv.getConversationId()), msgReq);

        assertNull(resp.getActiveJobId(), "Pure consultation '最近哪个城市值得去？' must NOT trigger route planning job!");
        AgentMessageVO reply = resp.getAssistantMessage();
        assertNotNull(reply);
        assertTrue(reply.getContent().contains("值得") || reply.getContent().contains("爆款") || reply.getContent().contains("临汾") || reply.getContent().contains("淄博"),
                "TrendingDiscoveryTool should return grounded trending cities/POIs, got: " + reply.getContent());
        assertFalse(reply.getContent().contains("动态综合分") || reply.getContent().contains("爆火拉动"),
                "Must never leak internal scores!");
    }

    @Test
    void testIntercityTransportCompareRoutesToKnowledgeQaWithRealPrices() {
        CreateConversationRequest createReq = new CreateConversationRequest();
        createReq.setTitle("两地交通比价测试");
        ConversationVO conv = conversationService.createConversation(1L, createReq);

        SendMessageRequest msgReq = new SendMessageRequest();
        msgReq.setContent("帮我查一下西安到威海票价多少，哪种出行方式最划算？");
        msgReq.setCurrentCity("西安");
        SendMessageResponseVO resp = conversationService.sendMessage(1L, Long.valueOf(conv.getConversationId()), msgReq);

        assertNull(resp.getActiveJobId(), "Transport price query must NOT trigger planning job!");
        String text = resp.getAssistantMessage().getContent();
        assertTrue(text.contains("西安") && text.contains("威海") && text.contains("¥"),
                "TransportCompareTool should return grounded prices for 西安->威海, got: " + text);
    }

    @Test
    void testBudgetEstimateToolQueriesRealCityCostProfile() {
        CreateConversationRequest createReq = new CreateConversationRequest();
        createReq.setTitle("城市预算咨询测试");
        ConversationVO conv = conversationService.createConversation(1L, createReq);

        SendMessageRequest msgReq = new SendMessageRequest();
        msgReq.setContent("去成都玩4天大概花多少钱？");
        msgReq.setCurrentCity("西安");
        SendMessageResponseVO resp = conversationService.sendMessage(1L, Long.valueOf(conv.getConversationId()), msgReq);

        assertNull(resp.getActiveJobId(), "Budget query must NOT trigger route planning!");
        assertTrue(resp.getAssistantMessage().getBlocks().stream()
                        .noneMatch(b -> "REGION_RECOMMEND_LIST".equals(b.getBlockType())),
                "Budget query must NOT return route combo cards!");
        String text = resp.getAssistantMessage().getContent();
        assertTrue(text.contains("成都") && text.contains("¥") && text.contains("住宿"),
                "BudgetEstimateTool should return grounded cost breakdown for 成都, got: " + text);
    }

    @Test
    void testPoiToCityReverseLookupAndConstraintUnforbidAndRelativeDates() {
        // 1. POI name -> parent city ("想去小西天玩3天" -> "临汾")
        TravelIntent poiIntent = intentParseService.parseAndMerge(null, "想去小西天玩3天", null);
        assertTrue(poiIntent.getMustVisit().contains("临汾"),
                "Mentioning POI 小西天 should reverse-resolve parent city 临汾, got: " + poiIntent.getMustVisit());

        // 2. Constraint un-forbid ("不要飞机" -> "还是看看直飞吧")
        TravelIntent step1 = intentParseService.parseAndMerge(null, "西安去重庆玩4天，不要飞机", null);
        assertTrue(step1.getForbiddenModes().contains("FLIGHT"));
        TravelIntent step2 = intentParseService.parseAndMerge(step1, "算了还是看看直飞吧", null);
        assertFalse(step2.getForbiddenModes().contains("FLIGHT"),
                "Saying '还是看看直飞吧' must clear FLIGHT from forbiddenModes!");

        // 3. Relative weekday date ("下周五出发")
        var resolved = holidayResolver.resolve("我下周五出发去重庆");
        assertTrue(resolved.isPresent(), "Relative weekday '下周五' must resolve to an exact LocalDate");
    }

    @Test
    void testOutboundTravelGuard() {
        CreateConversationRequest createReq = new CreateConversationRequest();
        createReq.setTitle("出境游边界测试");
        ConversationVO conv = conversationService.createConversation(1L, createReq);

        SendMessageRequest msgReq = new SendMessageRequest();
        msgReq.setContent("五一想去日本大阪和京都玩5天");
        msgReq.setCurrentCity("西安");
        SendMessageResponseVO resp = conversationService.sendMessage(1L, Long.valueOf(conv.getConversationId()), msgReq);

        assertNull(resp.getActiveJobId(), "Outbound query must NOT trigger domestic planning job!");
        String text = resp.getAssistantMessage().getContent();
        assertTrue(text.contains("国内") && (text.contains("日本") || text.contains("大阪") || text.contains("京都")),
                "Outbound guard should politely explain domestic focus, got: " + text);
    }

    @Test
    void testFactualCityAttributeAndRegionAndSnowQuestionsStayInTravelQaWithoutRouteCards() {
        CreateConversationRequest createReq = new CreateConversationRequest();
        createReq.setTitle("事实问答边界测试");
        ConversationVO conv = conversationService.createConversation(1L, createReq);
        Long convId = Long.valueOf(conv.getConversationId());

        // 1. "哪些城市有大熊猫" -> TRAVEL_QA, no REGION_RECOMMEND_LIST, mentions 成都
        SendMessageRequest pandaReq = new SendMessageRequest();
        pandaReq.setContent("哪些城市有大熊猫");
        pandaReq.setCurrentCity("西安");
        SendMessageResponseVO pandaResp = conversationService.sendMessage(1L, convId, pandaReq);
        assertNull(pandaResp.getActiveJobId());
        assertTrue(pandaResp.getAssistantMessage().getBlocks().stream()
                .noneMatch(b -> "REGION_RECOMMEND_LIST".equals(b.getBlockType())),
                "Factual question '哪些城市有大熊猫' must NOT return route combo cards!");
        assertTrue(pandaResp.getAssistantMessage().getContent().contains("成都"),
                "Should mention 成都 for giant pandas, got: " + pandaResp.getAssistantMessage().getContent());

        // 2. "西北有没有推荐的旅游城市" -> TRAVEL_QA, no REGION_RECOMMEND_LIST, never returns 哈尔滨/山东
        SendMessageRequest nwReq = new SendMessageRequest();
        nwReq.setContent("西北有没有推荐的旅游城市");
        nwReq.setCurrentCity("西安");
        SendMessageResponseVO nwResp = conversationService.sendMessage(1L, convId, nwReq);
        assertNull(nwResp.getActiveJobId());
        assertTrue(nwResp.getAssistantMessage().getBlocks().stream()
                .noneMatch(b -> "REGION_RECOMMEND_LIST".equals(b.getBlockType())),
                "Consultation '西北有没有推荐的旅游城市' must NOT return route combo cards!");
        String nwText = nwResp.getAssistantMessage().getContent();
        assertFalse(nwText.contains("哈尔滨") || nwText.contains("山东") || nwText.contains("威海"),
                "Northwest cities must NOT include Heilongjiang/Shandong, got: " + nwText);
        assertFalse(nwText.contains("动态综合分") || nwText.contains("爆火拉动"),
                "Reply must never expose internal system scores, got: " + nwText);

        // 3. "山西有哪些值得去的城市" -> TRAVEL_QA, province city list
        SendMessageRequest sxReq = new SendMessageRequest();
        sxReq.setContent("山西有哪些值得去的城市");
        sxReq.setCurrentCity("西安");
        SendMessageResponseVO sxResp = conversationService.sendMessage(1L, convId, sxReq);
        assertNull(sxResp.getActiveJobId());
        assertTrue(sxResp.getAssistantMessage().getBlocks().stream()
                .noneMatch(b -> "REGION_RECOMMEND_LIST".equals(b.getBlockType())));
        assertTrue(sxResp.getAssistantMessage().getContent().contains("太原")
                || sxResp.getAssistantMessage().getContent().contains("大同")
                || sxResp.getAssistantMessage().getContent().contains("平遥"),
                "Province query should list Shanxi cities, got: " + sxResp.getAssistantMessage().getContent());

        // 4. "最近哪个地方有下雪吗" -> TRAVEL_QA, no REGION_RECOMMEND_LIST
        SendMessageRequest snowReq = new SendMessageRequest();
        snowReq.setContent("最近哪个地方有下雪吗");
        snowReq.setCurrentCity("西安");
        SendMessageResponseVO snowResp = conversationService.sendMessage(1L, convId, snowReq);
        assertNull(snowResp.getActiveJobId());
        assertTrue(snowResp.getAssistantMessage().getBlocks().stream()
                .noneMatch(b -> "REGION_RECOMMEND_LIST".equals(b.getBlockType())),
                "Weather query '最近哪个地方有下雪吗' must NOT return route combo cards!");
    }

    @Test
    void testComprehensive30ScenarioStageXDomainRoutingMatrix() {
        // Exhaustive 30+ scenario matrix verifying 2D Stage x Domain classification & Commitment Gate!
        Map<String, QueryDomain> expectedQaDomains = Map.ofEntries(
                // 1. CITY_ATTR
                Map.entry("哪些城市有大熊猫", QueryDomain.CITY_ATTR),
                Map.entry("哪里能看大熊猫", QueryDomain.CITY_ATTR),
                Map.entry("国内哪里可以看海", QueryDomain.CITY_ATTR),
                Map.entry("适合带娃的城市有哪些", QueryDomain.CITY_ATTR),
                Map.entry("适合老人慢游的地方", QueryDomain.CITY_ATTR),
                // 2. REGION_CITIES
                Map.entry("西北有没有推荐的旅游城市", QueryDomain.REGION_CITIES),
                Map.entry("东北有哪些好玩的城市", QueryDomain.REGION_CITIES),
                Map.entry("山西有哪些推荐的旅游城市", QueryDomain.REGION_CITIES),
                Map.entry("云南有哪些城市值得去", QueryDomain.REGION_CITIES),
                // 3. WEATHER_SEASON
                Map.entry("最近哪个地方有下雪吗", QueryDomain.WEATHER_SEASON),
                Map.entry("哈尔滨这周冷不冷", QueryDomain.WEATHER_SEASON),
                Map.entry("下周去成都下雨吗，穿什么", QueryDomain.WEATHER_SEASON),
                Map.entry("几月份去新疆最合适", QueryDomain.WEATHER_SEASON),
                // 4. TRENDING
                Map.entry("最近哪个城市值得去", QueryDomain.TRENDING),
                Map.entry("近期有没有热度升温的景点", QueryDomain.TRENDING),
                Map.entry("最近爆火的小众打卡地", QueryDomain.TRENDING),
                // 5. POI_FACT
                Map.entry("西安有没有推荐的景点", QueryDomain.POI_FACT),
                Map.entry("陕西历史博物馆周一闭馆吗", QueryDomain.POI_FACT),
                Map.entry("兵马俑门票多少钱要预约吗", QueryDomain.POI_FACT),
                Map.entry("小西天在哪个城市", QueryDomain.POI_FACT),
                Map.entry("兵马俑和华清宫顺路吗", QueryDomain.POI_FACT),
                // 6. TRANSPORT
                Map.entry("西安到哈尔滨机票和高铁票价是多少", QueryDomain.TRANSPORT),
                Map.entry("从西安到威海哪种交通最划算", QueryDomain.TRANSPORT),
                Map.entry("西安到成都坐高铁要多久", QueryDomain.TRANSPORT),
                Map.entry("成都重庆西安5天来得及吗", QueryDomain.TRANSPORT),
                // 7. BUDGET
                Map.entry("去三亚玩5天大概花多少钱", QueryDomain.BUDGET),
                Map.entry("成都穷游一天预算多少", QueryDomain.BUDGET),
                // 8. PLAN_COMPARE
                Map.entry("方案1和方案2差在哪", QueryDomain.PLAN_COMPARE),
                // 9. OUTBOUND
                Map.entry("五一想去日本京都玩5天", QueryDomain.OUTBOUND),
                Map.entry("泰国清迈好玩吗", QueryDomain.OUTBOUND)
        );

        for (Map.Entry<String, QueryDomain> entry : expectedQaDomains.entrySet()) {
            AgentSkill.SkillContext ctx = AgentSkill.SkillContext.builder()
                    .latestUserText(entry.getKey())
                    .currentCity("西安")
                    .mergedIntent(TravelIntent.builder().origin("西安").build())
                    .build();
            IntentClassification cls = intentClassifier.classify(ctx);
            assertEquals(IntentMode.TRAVEL_QA, cls.mode(),
                    "Query '" + entry.getKey() + "' must route to TRAVEL_QA, got " + cls);
            assertEquals(entry.getValue(), cls.domain(),
                    "Query '" + entry.getKey() + "' must map to domain " + entry.getValue() + ", got " + cls.domain());
            assertFalse(cls.hasPlanningCommitment(),
                    "Query '" + entry.getKey() + "' must NOT have planning commitment");
        }

        // Verify GUARD (UNSUPPORTED & CASUAL_CHAT)
        assertEquals(IntentMode.UNSUPPORTED, intentClassifier.classify(AgentSkill.SkillContext.builder()
                .latestUserText("帮我写一段Python爬虫代码").build()).mode());
        assertEquals(IntentMode.UNSUPPORTED, intentClassifier.classify(AgentSkill.SkillContext.builder()
                .latestUserText("帮我抢票明天的高铁").build()).mode());
        assertEquals(IntentMode.CASUAL_CHAT, intentClassifier.classify(AgentSkill.SkillContext.builder()
                .latestUserText("你好呀").build()).mode());

        // Verify TRUE PLANNING / DISCOVERY COMMITMENT still triggers planning/discovery!
        IntentClassification selfDrive = intentClassifier.classify(AgentSkill.SkillContext.builder()
                .latestUserText("西安出发4天自驾去哪玩")
                .currentCity("西安")
                .mergedIntent(TravelIntent.builder().origin("西安").days(4).build())
                .build());
        assertEquals(IntentMode.DISCOVER_DESTINATION, selfDrive.mode(),
                "Explicit trip commitment '西安出发4天自驾去哪玩' must route to DISCOVER_DESTINATION");
        assertTrue(selfDrive.hasPlanningCommitment());

        IntentClassification planTrip = intentClassifier.classify(AgentSkill.SkillContext.builder()
                .latestUserText("帮我规划从西安去成都和重庆玩5天")
                .currentCity("西安")
                .mergedIntent(TravelIntent.builder().origin("西安").mustVisit(List.of("成都", "重庆")).days(5).build())
                .build());
        assertEquals(IntentMode.PLAN_OR_REFINE, planTrip.mode(),
                "Explicit trip commitment '帮我规划从西安去成都和重庆玩5天' must route to PLAN_OR_REFINE");
        assertTrue(planTrip.hasPlanningCommitment());

        // Verify Post-Guard score sanitizer
        String leaked = "推荐临汾小西天（动态综合分 98.5，爆火拉动 +32.0），非常值得一去！";
        String cleaned = IntentStrategyDispatcher.sanitizeText(leaked);
        assertFalse(cleaned.contains("动态综合分") || cleaned.contains("爆火拉动"),
                "Post-guard sanitizer must strip internal score leaks, got: " + cleaned);
        assertTrue(cleaned.contains("临汾小西天"));
    }
}
