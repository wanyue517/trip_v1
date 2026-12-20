package com.qinglv.trip.bootstrap;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.planning.automation.service.PoiSemanticEnrichmentService;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PoiSemanticEnrichmentServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private ModelGateway stubGateway(String jsonResponse) {
        return new ModelGateway() {
            @Override public boolean isLiveConfigured() { return true; }
            @Override public String providerName() { return "stub"; }
            @Override public String modelName() { return "stub-model"; }
            @Override public Optional<String> generateJson(String systemPrompt, String userPrompt) {
                return Optional.of(jsonResponse);
            }
        };
    }

    @Test
    void guardrail1_amapEarlyCloseVetoesNightFlagAndHonorsMondayClosure() {
        String llmJson = """
                {
                  "poiType": "CULTURE",
                  "bestTimeSlot": "NIGHT",
                  "daytimeViability": "NIGHT_ONLY",
                  "durationMin": 155,
                  "closedWeekdays": "",
                  "reservationRequired": true,
                  "bookingLeadDays": 7,
                  "pitfallWarning": "需提前预约",
                  "summary": "馆藏丰富值得一看",
                  "confidence": 88,
                  "highRiskConfidence": 90
                }
                """;
        PoiSemanticEnrichmentService svc = new PoiSemanticEnrichmentService(stubGateway(llmJson), objectMapper);
        var res = svc.enrich(new PoiSemanticEnrichmentService.PoiContextInput(
                "西安", "陕西历史博物馆", "博物馆", "小寨东路91号", "08:30-17:30; 周一闭馆", 4.9, null, Set.of()
        ));

        assertTrue(res.enriched());
        assertEquals("DAY_ONLY", res.fields().get("daytimeViability"), "Amap <=18:30 close must veto NIGHT_ONLY");
        assertEquals("MORNING", res.fields().get("bestTimeSlot"), "Amap <=18:30 close must veto NIGHT slot");
        assertEquals("1", res.fields().get("closedWeekdays"), "Amap explicit Monday closure must be honored");
        assertEquals(150, res.fields().get("durationMin"), "durationMin rounded to 15-min grid");
        assertEquals(true, res.fields().get("reservationRequired"));
        assertEquals(7, res.fields().get("bookingLeadDays"));
    }

    @Test
    void guardrail2_lowHighRiskConfidenceStripsClosureAndReservationFields() {
        String llmJson = """
                {
                  "poiType": "SCENIC",
                  "bestTimeSlot": "AFTERNOON",
                  "daytimeViability": "ALL_DAY",
                  "durationMin": 90,
                  "closedWeekdays": "2",
                  "reservationRequired": true,
                  "bookingLeadDays": 5,
                  "pitfallWarning": "猜测的避坑提示",
                  "summary": "城市热门打卡地标",
                  "confidence": 82,
                  "highRiskConfidence": 65
                }
                """;
        PoiSemanticEnrichmentService svc = new PoiSemanticEnrichmentService(stubGateway(llmJson), objectMapper);
        var res = svc.enrich(new PoiSemanticEnrichmentService.PoiContextInput(
                "重庆", "洪崖洞", "风景名胜", "嘉陵江滨江路", "全天开放", 4.7, null, Set.of()
        ));

        assertTrue(res.enriched());
        assertEquals("ALL_DAY", res.fields().get("daytimeViability"));
        assertNull(res.fields().get("closedWeekdays"), "Low highRiskConfidence must drop closedWeekdays");
        assertNull(res.fields().get("reservationRequired"), "Low highRiskConfidence must drop reservationRequired");
        assertNull(res.fields().get("bookingLeadDays"), "Low highRiskConfidence must drop bookingLeadDays");
        assertNull(res.fields().get("pitfallWarning"), "Low highRiskConfidence must drop pitfallWarning");
    }

    @Test
    void guardrail3_lockedFieldsAreStrictlyStripped() {
        String llmJson = """
                {
                  "poiType": "SCENIC",
                  "bestTimeSlot": "NIGHT",
                  "daytimeViability": "NIGHT_BONUS",
                  "durationMin": 120,
                  "summary": "夜景震撼的江景地标",
                  "confidence": 92,
                  "highRiskConfidence": 88
                }
                """;
        PoiSemanticEnrichmentService svc = new PoiSemanticEnrichmentService(stubGateway(llmJson), objectMapper);
        var res = svc.enrich(new PoiSemanticEnrichmentService.PoiContextInput(
                "重庆", "洪崖洞", "风景名胜", "嘉陵江滨江路", "全天开放", 4.7, null,
                Set.of("daytimeViability", "durationMin")
        ));

        assertTrue(res.enriched());
        assertFalse(res.fields().containsKey("daytimeViability"), "Locked daytimeViability must not be overwritten");
        assertFalse(res.fields().containsKey("durationMin"), "Locked durationMin must not be overwritten");
        assertEquals("NIGHT", res.fields().get("bestTimeSlot"));
    }
}
