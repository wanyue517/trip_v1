package com.qinglv.trip.bootstrap;

import com.qinglv.trip.planning.domain.entity.KbCityCostProfile;
import com.qinglv.trip.planning.domain.entity.KbDynamicAdvisory;
import com.qinglv.trip.planning.domain.model.PlanPayload;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.service.DynamicIntelligenceService;
import com.qinglv.trip.planning.service.RouteOptimizerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class MultiModalAndDynamicAdvisoryTest {

    @Autowired
    private RouteOptimizerService optimizerService;

    @Autowired
    private DynamicIntelligenceService intelligenceService;

    @Test
    void xianToWeihaiSevenDaysGeneratesMultiModalPlansAndUsesCityCostCache() {
        KbCityCostProfile weihaiCost = new KbCityCostProfile();
        weihaiCost.setCityName("威海");
        weihaiCost.setHotelMin(BigDecimal.valueOf(180));
        weihaiCost.setHotelMax(BigDecimal.valueOf(300));
        weihaiCost.setFoodDailyMin(BigDecimal.valueOf(90));
        weihaiCost.setFoodDailyMax(BigDecimal.valueOf(150));
        weihaiCost.setTicketDailyMin(BigDecimal.valueOf(20));
        weihaiCost.setTicketDailyMax(BigDecimal.valueOf(60));
        weihaiCost.setLocalTransitDaily(BigDecimal.valueOf(25));
        intelligenceService.upsertCostProfile(weihaiCost);

        TravelIntent intent = TravelIntent.builder()
                .origin("西安")
                .mustVisit(List.of("威海"))
                .days(7)
                .travelers(1)
                .returnMode("ROUND_TRIP")
                .pace("MODERATE")
                .build();

        List<PlanPayload> plans = optimizerService.generateCandidates(intent, 1);

        assertThat(plans.size()).isGreaterThanOrEqualTo(5);
        Set<String> allTags = plans.stream()
                .filter(p -> p.getFilterTags() != null)
                .flatMap(p -> p.getFilterTags().stream())
                .collect(Collectors.toSet());
        assertThat(allTags).contains("FLIGHT", "HSR", "OVERNIGHT_SLEEPER", "ULTRA_BUDGET");
    }

    @Test
    void provinceDestinationExpandsToCitiesAndDynamicAdvisoryPenalizesRenovationCity() {
        // Record active renovation advisory for 大同古城
        KbDynamicAdvisory adv = new KbDynamicAdvisory();
        adv.setTargetType("POI");
        adv.setCityName("大同");
        adv.setTargetName("大同古城");
        adv.setAdvisoryType("RENOVATION");
        adv.setSeverity("HIGH");
        adv.setScorePenalty(40);
        adv.setSummary("大同古城半年内封城改造，部分景点暂停开放");
        adv.setValidFrom(LocalDate.now().minusDays(1));
        adv.setValidUntil(LocalDate.now().plusDays(180));
        intelligenceService.saveAdvisory(adv);

        TravelIntent intent = TravelIntent.builder()
                .origin("西安")
                .mustVisit(List.of("山西省"))
                .days(7)
                .travelers(1)
                .returnMode("ROUND_TRIP")
                .pace("MODERATE")
                .build();

        List<PlanPayload> plans = optimizerService.generateCandidates(intent, 1);

        assertThat(plans).isNotEmpty();
        // Never outputs literal "山西省" as a city stop
        assertThat(plans).allSatisfy(p -> assertThat(p.getRouteSummary()).doesNotContain("山西省"));

        // Top-ranked plan should avoid 大同 because 大同 has active renovation penalty (-40)
        assertThat(plans.get(0).getRouteSummary()).doesNotContain("大同");

        // Plans containing 大同 must carry the dynamic advisory warning
        PlanPayload datongPlan = plans.stream()
                .filter(p -> p.getRouteSummary().contains("大同"))
                .findFirst()
                .orElseThrow();
        assertThat(datongPlan.getWarnings()).anyMatch(w -> w.contains("大同古城"));
    }
}
