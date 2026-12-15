package com.qinglv.trip.bootstrap;

import com.qinglv.trip.itinerary.service.AdminPoiService;
import com.qinglv.trip.itinerary.service.PoiBatchImportService;
import com.qinglv.trip.itinerary.vo.AdminPoiVO;
import com.qinglv.trip.itinerary.vo.PoiImportBatchVO;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.model.PlanPayload;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.service.CityMasterService;
import com.qinglv.trip.planning.service.CorridorCityDiscoveryService;
import com.qinglv.trip.planning.service.RouteOptimizerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("local")
class ViralCityAndCorridorDiscoveryTest {

    @Autowired
    private CityMasterService cityMasterService;

    @Autowired
    private PoiBatchImportService importService;

    @Autowired
    private AdminPoiService adminPoiService;

    @Autowired
    private CorridorCityDiscoveryService corridorDiscoveryService;

    @Autowired
    private RouteOptimizerService routeOptimizerService;

    @Test
    void testViralPoiPullsObscureCityIntoProvinceRoute() {
        // 1. Ensure 临汾 exists with low static popularScore (52) in 山西
        KbCityProfile linfen = cityMasterService.findByName("临汾").orElseGet(() -> {
            KbCityProfile c = new KbCityProfile();
            c.setCityCode("CN-141000");
            c.setCityName("临汾");
            c.setProvince("山西");
            c.setRegion("华北");
            c.setLatitude(36.0880);
            c.setLongitude(111.5190);
            c.setPopularScore(52);
            c.setEnabled(true);
            return cityMasterService.saveOrUpdate(c);
        });
        assertNotNull(linfen.getId());

        // 2. Import 小西天 via simplified 3-field heat-list JSON (no manual score!)
        String heatJson = """
                {
                  "items": [
                    {
                      "cityName": "临汾",
                      "title": "隰县小西天",
                      "poiType": "CULTURE",
                      "trendTier": "S",
                      "trendNote": "黑神话取景地爆火"
                    }
                  ]
                }
                """;
        PoiImportBatchVO batch = importService.commit(1L, "JSON", "viral.json", "PATCH", heatJson.getBytes(StandardCharsets.UTF_8));
        try {
            assertEquals(1, batch.getInsertedCount() + batch.getUpdatedCount());

            // 3. Plan 山西 5-day trip from 西安 -> Exploration track must surface 临汾!
            TravelIntent intent = new TravelIntent();
            intent.setOrigin("西安");
            intent.setMustVisit(List.of("山西"));
            intent.setDays(5);
            intent.setReturnMode("ROUND_TRIP");
            intent.setTravelers(2);

            List<PlanPayload> plans = routeOptimizerService.generateCandidates(intent, 1);
            boolean includesLinfen = plans.stream().anyMatch(p ->
                    p.getNodes().stream().anyMatch(n -> "临汾".equals(n.getName())));
            assertTrue(includesLinfen, "Viral POI 小西天 (tier S) should pull obscure city 临汾 into 山西 route candidates!");
        } finally {
            importService.rollbackBatch(Long.valueOf(batch.getId()));
        }
    }

    @Test
    void testTrendingCorridorCitySurfacesOnLongHaulRoute() {
        // 1. Ensure 淄博 exists in kb_city_profile on the 西安 -> 威海 corridor with low static popularScore (54)
        KbCityProfile zibo = cityMasterService.findByName("淄博").orElseGet(() -> {
            KbCityProfile c = new KbCityProfile();
            c.setCityCode("CN-370300");
            c.setCityName("淄博");
            c.setProvince("山东");
            c.setRegion("华东");
            c.setLatitude(36.8135);
            c.setLongitude(118.0550);
            c.setPopularScore(54);
            c.setEnabled(true);
            return cityMasterService.saveOrUpdate(c);
        });
        assertNotNull(zibo.getId());

        String json = """
                {
                  "items": [
                    {
                      "cityName": "淄博",
                      "title": "八大局便民市场",
                      "poiType": "FOOD_LANDMARK",
                      "heatIndex": 98,
                      "trendNote": "烧烤夜市爆火"
                    }
                  ]
                }
                """;
        PoiImportBatchVO batch = importService.commit(1L, "JSON", "zibo.json", "PATCH", json.getBytes(StandardCharsets.UTF_8));
        try {
            List<AdminPoiVO> pois = adminPoiService.listPois(zibo.getId(), null, null, null, null, "八大局");
            assertEquals(1, pois.size());
            assertEquals("S", pois.get(0).getTrendTier(), "heatIndex=98 should auto-map to S tier");

            List<CorridorCityDiscoveryService.CorridorCandidate> corridor =
                    corridorDiscoveryService.discoverCorridorCities("西安", "威海", Set.of(), 3);
            assertTrue(corridor.stream().anyMatch(c -> "淄博".equals(c.city().getCityName())),
                    "Trending 淄博 inside the <=18% 西安->威海 ellipse should be discovered automatically!");
        } finally {
            importService.rollbackBatch(Long.valueOf(batch.getId()));
        }
    }
}
