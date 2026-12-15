package com.qinglv.trip.bootstrap;

import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.dto.AdminPoiUpsertRequest;
import com.qinglv.trip.itinerary.service.AdminPoiService;
import com.qinglv.trip.itinerary.service.PoiBatchImportService;
import com.qinglv.trip.itinerary.service.scoring.PlanningContext;
import com.qinglv.trip.itinerary.service.scoring.PoiContextScoringEngine;
import com.qinglv.trip.itinerary.vo.AdminPoiVO;
import com.qinglv.trip.itinerary.vo.PoiImportBatchVO;
import com.qinglv.trip.itinerary.vo.PoiImportPreviewVO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("local")
class PoiTagScoringAndImportTest {

    @Autowired
    private PoiContextScoringEngine scoringEngine;

    @Autowired
    private PoiBatchImportService importService;

    @Autowired
    private AdminPoiService adminPoiService;

    @Test
    void testHalfLifeDecayAndPeriodicClosedRules() {
        // 60-day half-life: after 60 days, weight 20.0 -> 10.0
        double decayed = scoringEngine.applyHalfLifeDecay(20.0, 60, Instant.now().minus(60, ChronoUnit.DAYS));
        assertEquals(10.0, decayed, 0.5);

        // Monday closed rule with excludeHolidays = true
        String mondayClosed = "{\"weekdays\":[1],\"months\":[],\"excludeHolidays\":true}";
        LocalDate normalMonday = LocalDate.of(2026, 6, 8); // Monday
        assertTrue(scoringEngine.isClosedByPeriodicRule(mondayClosed, normalMonday, "WORKDAY"));
        assertFalse(scoringEngine.isClosedByPeriodicRule(mondayClosed, normalMonday, "NATIONAL_HOLIDAY"));
        assertFalse(scoringEngine.isClosedByPeriodicRule(mondayClosed, normalMonday.plusDays(1), "WORKDAY"));
    }

    @Test
    void testContextRuleScoringWeatherAndTimeSlot() {
        AdminPoiUpsertRequest req = new AdminPoiUpsertRequest();
        req.setCityName("西安");
        req.setTitle("测试室内博物馆_" + System.currentTimeMillis());
        req.setPoiType("CULTURE");
        req.setBestTimeSlot("MORNING");
        req.setBaseScore(BigDecimal.valueOf(60));
        AdminPoiUpsertRequest.PoiTagBinding indoor = new AdminPoiUpsertRequest.PoiTagBinding();
        indoor.setTagCode("INDOOR");
        req.setTags(List.of(indoor));

        AdminPoiVO created = adminPoiService.createPoi(req);
        try {
            KbCityGuideEntry entity = new KbCityGuideEntry();
            entity.setId(Long.valueOf(created.getId()));
            entity.setBaseScore(BigDecimal.valueOf(60));
            entity.setBestTimeSlot("MORNING");

            PoiContextScoringEngine.TagSnapshot snap = scoringEngine.loadTagSnapshot(List.of(entity));
            PlanningContext clearCtx = new PlanningContext(LocalDate.of(2026, 6, 10), "CLEAR", "MORNING", "WORKDAY", "SUMMER", Set.of());
            PlanningContext rainCtx = new PlanningContext(LocalDate.of(2026, 6, 10), "RAIN", "MORNING", "WORKDAY", "SUMMER", Set.of());

            PoiContextScoringEngine.PoiScoreResult clearScore = scoringEngine.score(entity, snap, clearCtx);
            PoiContextScoringEngine.PoiScoreResult rainScore = scoringEngine.score(entity, snap, rainCtx);

            assertFalse(rainScore.blocked());
            assertTrue(rainScore.score() > clearScore.score() + 20.0, "Rainy day should boost INDOOR POI by +25");
            assertTrue(rainScore.badges().stream().anyMatch(b -> "雨雪优选".equals(b.getLabel())));
        } finally {
            adminPoiService.deletePoi(Long.valueOf(created.getId()));
        }
    }

    @Test
    void testJsonAndExcelBatchImportPreviewCommitAndRollback() {
        // 1. Excel template round-trip preview
        byte[] xlsx = importService.generateExcelTemplate();
        assertTrue(xlsx.length > 200);
        PoiImportPreviewVO xlsxPreview = importService.preview("EXCEL", "template.xlsx", "PATCH", xlsx);
        assertEquals(1, xlsxPreview.getTotalRows());

        // 2. JSON Preview -> Commit -> Rollback
        String uniqueTitle = "批量导入测试景点_" + System.currentTimeMillis();
        String json = """
                {
                  "items": [
                    {
                      "cityName": "西安",
                      "title": "%s",
                      "poiType": "FOOD_LANDMARK",
                      "bestTimeSlot": "DINNER",
                      "addTags": [{"code": "FOOD_CHECKIN"}, {"code": "VIRAL_CHECKIN"}]
                    }
                  ]
                }
                """.formatted(uniqueTitle);

        PoiImportPreviewVO preview = importService.preview("JSON", "batch.json", "PATCH", json.getBytes(StandardCharsets.UTF_8));
        assertEquals(1, preview.getInsertCount());

        PoiImportBatchVO batch = importService.commit(1L, "JSON", "batch.json", "PATCH", json.getBytes(StandardCharsets.UTF_8));
        assertEquals(1, batch.getInsertedCount());
        assertEquals("COMMITTED", batch.getStatus());

        List<AdminPoiVO> found = adminPoiService.listPois(null, "FOOD_LANDMARK", null, null, null, uniqueTitle);
        assertEquals(1, found.size());
        assertEquals(2, found.get(0).getTags().size());

        // Rollback removes the inserted POI cleanly
        PoiImportBatchVO rolledBack = importService.rollbackBatch(Long.valueOf(batch.getId()));
        assertEquals("ROLLED_BACK", rolledBack.getStatus());
        assertTrue(adminPoiService.listPois(null, null, null, null, null, uniqueTitle).isEmpty());
    }
}
