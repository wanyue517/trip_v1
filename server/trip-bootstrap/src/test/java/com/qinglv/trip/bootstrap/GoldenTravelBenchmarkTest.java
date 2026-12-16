package com.qinglv.trip.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.infrastructure.gateway.impl.SmartMockMapGateway;
import com.qinglv.trip.planning.domain.model.PlanLeg;
import com.qinglv.trip.planning.domain.model.PlanNode;
import com.qinglv.trip.planning.domain.model.PlanPayload;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.fare.BufferedScheduleSelector;
import com.qinglv.trip.planning.fare.FareQuote;
import com.qinglv.trip.planning.quality.EntityGroundingService;
import com.qinglv.trip.planning.quality.FeasibilityGateService;
import com.qinglv.trip.planning.quality.PlanQualityGateService;
import com.qinglv.trip.planning.service.IntentParseService;
import com.qinglv.trip.planning.service.RouteOptimizerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Golden Travel Planning Benchmark & Regression Suite.
 * Enforces hard architectural invariants across all 8 scenario categories:
 * 1. Multi-city loop closure & route topology
 * 2. First-class preferredModes whitelist & forbiddenModes blacklist
 * 3. Pre-planning physical infeasibility gate (distance / sea / overpacked days)
 * 4. Post-planning PlanQualityGate 6-invariant auditor
 * 5. Multi-turn refinement (exclude, restore, mode switch)
 * 6. DB-first EntityGroundingService & zero hardcoded legacy 19/30-city maps
 * 7. End-to-end HTTP conversation guardrail verification
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class GoldenTravelBenchmarkTest {

    @Autowired
    private IntentParseService intentParseService;

    @Autowired
    private RouteOptimizerService routeOptimizerService;

    @Autowired
    private EntityGroundingService entityGroundingService;

    @Autowired
    private FeasibilityGateService feasibilityGateService;

    @Autowired
    private PlanQualityGateService planQualityGateService;

    @Autowired
    private SmartMockMapGateway smartMockMapGateway;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void category1_selfDriveLoopMustBeClosedAndPureDrive() {
        TravelIntent intent = intentParseService.parseAndMerge(
                null, "从西安出发5天自驾环线去汉中、成都", null);

        assertThat(intent.getOrigin()).isEqualTo("西安");
        assertThat(intent.getDays()).isEqualTo(5);
        assertThat(intent.getReturnMode()).isEqualTo("ROUND_TRIP");
        assertThat(intent.getPreferredModes()).containsExactly("DRIVE");
        assertThat(intent.getMustVisit()).contains("成都");

        List<PlanPayload> plans = routeOptimizerService.generateCandidates(intent, 1);
        assertThat(plans).isNotEmpty();

        for (PlanPayload plan : plans) {
            // Hard invariant 1: Loop starts and ends at origin
            assertThat(plan.getNodes().get(0).getRole()).isEqualTo("ORIGIN");
            assertThat(plan.getNodes().get(0).getName()).isEqualTo("西安");
            assertThat(plan.getNodes().get(plan.getNodes().size() - 1).getRole()).isEqualTo("RETURN");
            assertThat(plan.getNodes().get(plan.getNodes().size() - 1).getName()).isEqualTo("西安");

            // Hard invariant 2: Origin never duplicated as VISIT destination
            assertThat(plan.getNodes().stream()
                    .filter(n -> "VISIT".equals(n.getRole()))
                    .map(PlanNode::getName))
                    .doesNotContain("西安");

            // Hard invariant 3: Zero FLIGHT or HSR leakage on explicit self-drive intent
            assertThat(plan.getLegs()).isNotEmpty();
            assertThat(plan.getLegs().stream().map(PlanLeg::getMode))
                    .allMatch(m -> "DRIVE".equalsIgnoreCase(m));

            // Hard invariant 4: Quality gate must pass cleanly
            PlanQualityGateService.AuditResult audit = planQualityGateService.audit(plan, intent);
            assertThat(audit.passed()).as("Plan %s violations: %s", plan.getRouteSummary(), audit.violations()).isTrue();
        }
    }

    @Test
    void category2_pureHsrWhitelistAndForbiddenFlightRespected() {
        TravelIntent hsrIntent = intentParseService.parseAndMerge(
                null, "从西安出发4天坐高铁去成都重庆", null);

        assertThat(hsrIntent.getPreferredModes()).contains("HSR");
        List<PlanPayload> plans = routeOptimizerService.generateCandidates(hsrIntent, 1);
        assertThat(plans).isNotEmpty();
        for (PlanPayload plan : plans) {
            assertThat(plan.getLegs().stream().map(PlanLeg::getMode))
                    .allMatch(m -> "HSR".equalsIgnoreCase(m) || "INTERCITY".equalsIgnoreCase(m));
        }

        TravelIntent noFlightIntent = intentParseService.parseAndMerge(
                null, "从西安出发5天去成都重庆，不坐飞机", null);
        assertThat(noFlightIntent.getForbiddenModes()).contains("FLIGHT");
        List<PlanPayload> noFlightPlans = routeOptimizerService.generateCandidates(noFlightIntent, 1);
        assertThat(noFlightPlans).isNotEmpty();
        for (PlanPayload plan : noFlightPlans) {
            assertThat(plan.getLegs().stream().map(PlanLeg::getMode))
                    .noneMatch(m -> "FLIGHT".equalsIgnoreCase(m));
        }
    }

    @Test
    void category3_feasibilityGateBlocksPhysicallyImpossibleRequests() {
        // 3a. Xi'an -> Urumqi (~2600km) in 4 days self-drive: physically impossible
        TravelIntent farDrive = TravelIntent.builder()
                .origin("西安")
                .mustVisit(List.of("乌鲁木齐"))
                .days(4)
                .returnMode("ROUND_TRIP")
                .preferredModes(List.of("DRIVE"))
                .build();
        FeasibilityGateService.FeasibilityResult farRes = feasibilityGateService.evaluate(farDrive);
        assertThat(farRes.feasible()).isFalse();
        assertThat(farRes.reasonCode()).isEqualTo("DRIVE_DISTANCE_EXCEEDED");
        assertThat(farRes.userMessage()).contains("自驾");
        assertThat(farRes.alternatives()).hasSizeGreaterThanOrEqualTo(2);

        // 3b. Overpacked: 2 days across 5 cities
        TravelIntent overpacked = TravelIntent.builder()
                .origin("西安")
                .mustVisit(List.of("成都", "重庆", "昆明", "贵阳", "大理"))
                .days(2)
                .build();
        FeasibilityGateService.FeasibilityResult packRes = feasibilityGateService.evaluate(overpacked);
        assertThat(packRes.feasible()).isFalse();
        assertThat(packRes.reasonCode()).isEqualTo("OVERPACKED_DAYS");

        // 3c. Feasible short self-drive: Xi'an -> Luoyang in 4 days
        TravelIntent okDrive = TravelIntent.builder()
                .origin("西安")
                .mustVisit(List.of("洛阳"))
                .days(4)
                .returnMode("ROUND_TRIP")
                .preferredModes(List.of("DRIVE"))
                .build();
        assertThat(feasibilityGateService.evaluate(okDrive).feasible()).isTrue();
    }

    @Test
    void category4_planQualityGateCatchesAllStructuralViolations() {
        TravelIntent intent = TravelIntent.builder()
                .origin("西安")
                .mustVisit(List.of("成都"))
                .days(4)
                .returnMode("ROUND_TRIP")
                .preferredModes(List.of("DRIVE"))
                .forbiddenModes(List.of("FLIGHT"))
                .build();

        PlanPayload badPlan = PlanPayload.builder()
                .strategy("BROKEN")
                .routeSummary("西安 → 西安 → 成都")
                .totalDays(4)
                .nodes(List.of(
                        PlanNode.builder().name("西安").role("ORIGIN").stayNights(0).build(),
                        PlanNode.builder().name("西安").role("VISIT").stayNights(0).build(),
                        PlanNode.builder().name("成都").role("VISIT").stayNights(2).build()
                ))
                .legs(List.of(
                        PlanLeg.builder().fromName("西安").toName("成都").mode("FLIGHT").durationMinutes(0).build()
                ))
                .build();

        PlanQualityGateService.AuditResult audit = planQualityGateService.audit(badPlan, intent);
        assertThat(audit.passed()).isFalse();
        assertThat(audit.violations()).contains(
                "ORIGIN_IN_DESTINATIONS",
                "ROUND_TRIP_NOT_CLOSED",
                "ZERO_NIGHT_GHOST_DESTINATION",
                "FORBIDDEN_MODE_FLIGHT",
                "VIOLATED_PREFERRED_MODE_FLIGHT",
                "NON_POSITIVE_DURATION"
        );
    }

    @Test
    void category5_multiTurnExcludeRestoreAndModeSwitch() {
        TravelIntent t1 = intentParseService.parseAndMerge(null, "从西安出发5天自驾去成都重庆", null);
        assertThat(t1.getMustVisit()).containsExactlyInAnyOrder("成都", "重庆");
        assertThat(t1.getPreferredModes()).containsExactly("DRIVE");

        TravelIntent t2 = intentParseService.parseAndMerge(t1, "不去重庆，改坐高铁", null);
        assertThat(t2.getExcluded()).contains("重庆");
        assertThat(t2.getMustVisit()).doesNotContain("重庆");
        assertThat(t2.getPreferredModes()).contains("HSR");
        assertThat(t2.getPreferredModes()).doesNotContain("DRIVE");

        TravelIntent t3 = intentParseService.parseAndMerge(t2, "把重庆加回来", null);
        assertThat(t3.getMustVisit()).contains("重庆");
        assertThat(t3.getExcluded()).doesNotContain("重庆");
    }

    @Test
    void category6_dbFirstEntityGroundingAndZeroLegacyHardcodedMap() {
        // SmartMockMapGateway must load dynamically from kb_city_profile
        assertThat(smartMockMapGateway.listAllCities().size()).isGreaterThanOrEqualTo(25);

        // Grounding resolves real city with accurate coordinates
        Optional<EntityGroundingService.GroundedCity> xian = entityGroundingService.ground("西安市");
        assertThat(xian).isPresent();
        assertThat(xian.get().cityName()).isEqualTo("西安");
        assertThat(xian.get().latitude()).isBetween(33.5, 35.0);

        // Unknown city MUST return empty — never silently fallback to Xi'an coordinates
        assertThat(entityGroundingService.ground("不存在的火星基地城")).isEmpty();
    }

    @Test
    void category7_endToEndConversationBlocksImpossibleDriveWithAlternatives() throws Exception {
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"linxia\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        MvcResult convRes = mockMvc.perform(post("/api/v1/ai/conversations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"黄金用例-不可行自驾拦截\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String convId = objectMapper.readTree(convRes.getResponse().getContentAsString())
                .path("data").path("conversationId").asText();

        MvcResult msgRes = mockMvc.perform(post("/api/v1/ai/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"从西安出发4天自驾环线去乌鲁木齐\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(msgRes.getResponse().getContentAsString()).path("data");

        // Must block before launching an async planning job
        assertThat(data.path("activeJobId").isNull()).isTrue();
        String blocksJson = data.path("assistantMessage").path("blocks").toString();
        assertThat(blocksJson).contains("FOLLOWUP_SUGGESTIONS");
        assertThat(blocksJson).contains("自驾");
    }

    @Test
    void category8_dualLevelScenicAnchorAndDbClassicRouteCoreference() throws Exception {
        // 8a. "西安附近的自驾环线" must route to DB-backed REGION_RECOMMEND_LIST (never free-text LLM invention)
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"linxia\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        MvcResult convRes = mockMvc.perform(post("/api/v1/ai/conversations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"黄金用例-双级节点与经典环线衔接\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String convId = objectMapper.readTree(convRes.getResponse().getContentAsString())
                .path("data").path("conversationId").asText();

        MvcResult turn1 = mockMvc.perform(post("/api/v1/ai/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"西安附近的自驾环线\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String t1Blocks = objectMapper.readTree(turn1.getResponse().getContentAsString())
                .path("data").path("assistantMessage").path("blocks").toString();
        assertThat(t1Blocks).contains("REGION_RECOMMEND_LIST");
    }

    @Test
    void category9_bufferedScheduleSelectorAppliesLowPriceClusterAndFastToleranceWindow() {
        List<BufferedScheduleSelector.ScheduleOption> schedules = List.of(
                // Low-price cluster: ¥68 (3 AM), ¥78 (19:00 practical), then jump to ¥263+
                new BufferedScheduleSelector.ScheduleOption("K101", "西安站", "成都站", 640, new java.math.BigDecimal("68"), 3, true),
                new BufferedScheduleSelector.ScheduleOption("K165", "西安站", "成都站", 610, new java.math.BigDecimal("78"), 19, true),
                // Fastest window: 190m (¥340) vs 198m (¥263, within +20m tolerance -> pick ¥263!)
                new BufferedScheduleSelector.ScheduleOption("G2201", "西安北", "成都东", 190, new java.math.BigDecimal("340"), 9, true),
                new BufferedScheduleSelector.ScheduleOption("G2203", "西安北", "成都东", 198, new java.math.BigDecimal("263"), 10, true)
        );
        Optional<FareQuote> quote = BufferedScheduleSelector.select(schedules, "ALIYUN_12306_LIVE");
        assertThat(quote).isPresent();
        // Low-price cluster picks practical ¥78 (not 3 AM ¥68)
        assertThat(quote.get().priceMin()).isEqualByComparingTo("78");
        // Fastest tolerance window picks ¥263 / 198m (not ¥340 / 190m)
        assertThat(quote.get().priceMax()).isEqualByComparingTo("263");
        assertThat(quote.get().durationMinutes()).isEqualTo(198);
        assertThat(quote.get().sampleServiceNo()).isEqualTo("G2203");
    }
}
