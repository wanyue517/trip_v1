package com.qinglv.trip.bootstrap;

import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.dto.CreateConversationRequest;
import com.qinglv.trip.planning.dto.SendMessageRequest;
import com.qinglv.trip.planning.service.ChineseDateHolidayResolver;
import com.qinglv.trip.planning.service.ConversationService;
import com.qinglv.trip.planning.service.IntentParseService;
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
}
