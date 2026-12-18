package com.qinglv.trip.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class EndToEndPlanningPipelineTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void fullAiClarificationToConfirmedTripFlow() throws Exception {
        // 1. Login as seeded user
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"linxia\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        String token = objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();
        assertThat(token).isNotBlank();

        // 2. Create AI conversation
        MvcResult convRes = mockMvc.perform(post("/api/v1/ai/conversations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"川渝冬日计划\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String convId = objectMapper.readTree(convRes.getResponse().getContentAsString())
                .path("data").path("conversationId").asText();

        // 3. Turn 1: Incomplete prompt (missing origin & dateRange) -> expects WIDGET_LOCATION_PICKER
        MvcResult turn1 = mockMvc.perform(post("/api/v1/ai/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"想去成都和重庆玩，不坐飞机，想看大熊猫和吃美食\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode turn1Data = objectMapper.readTree(turn1.getResponse().getContentAsString()).path("data");
        assertThat(turn1Data.path("activeJobId").isNull()).isTrue();
        assertThat(turn1Data.path("assistantMessage").path("blocks").toString()).contains("WIDGET_LOCATION_PICKER");

        // 4. Turn 2: Submit structured location picker widget -> expects WIDGET_DATE_PICKER
        MvcResult turn2 = mockMvc.perform(post("/api/v1/ai/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"widgetResponse\":{\"field\":\"origin\",\"value\":\"武汉\"}}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode turn2Data = objectMapper.readTree(turn2.getResponse().getContentAsString()).path("data");
        assertThat(turn2Data.path("assistantMessage").path("blocks").toString()).contains("WIDGET_DATE_PICKER");

        // 5. Turn 3: Submit structured date picker widget -> triggers async planning job
        MvcResult turn3 = mockMvc.perform(post("/api/v1/ai/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"widgetResponse\":{\"field\":\"dateRange\",\"startDate\":\"2026-12-18\",\"endDate\":\"2026-12-22\",\"days\":5}}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode turn3Data = objectMapper.readTree(turn3.getResponse().getContentAsString()).path("data");
        String jobId = turn3Data.path("activeJobId").asText();
        assertThat(jobId).isNotBlank();
        assertThat(turn3Data.path("assistantMessage").path("blocks").toString()).contains("PLANNING_PROGRESS");

        // 6. Poll job until SUCCEEDED
        String jobState = "QUEUED";
        for (int i = 0; i < 30; i++) {
            MvcResult pollRes = mockMvc.perform(get("/api/v1/planning/jobs/" + jobId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            jobState = objectMapper.readTree(pollRes.getResponse().getContentAsString())
                    .path("data").path("state").asText();
            if ("SUCCEEDED".equals(jobState)) {
                break;
            }
            Thread.sleep(100);
        }
        assertThat(jobState).isEqualTo("SUCCEEDED");

        // 7. Verify generated candidate plans (including en-route Leshan recommendation)
        MvcResult plansRes = mockMvc.perform(get("/api/v1/planning/jobs/" + jobId + "/plans")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode plansArray = objectMapper.readTree(plansRes.getResponse().getContentAsString()).path("data");
        assertThat(plansArray.size()).isGreaterThanOrEqualTo(2);
        String chosenPlanId = plansArray.get(0).path("planId").asText();

        // 8. Confirm plan into a formal Trip
        MvcResult tripRes = mockMvc.perform(post("/api/v1/trips")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "idem_test_trip_001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":\"" + chosenPlanId + "\",\"title\":\"川渝冬日漫游\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("川渝冬日漫游"))
                .andExpect(jsonPath("$.data.state").value("READY"))
                .andExpect(jsonPath("$.data.currentVersion").value(1))
                .andReturn();
        JsonNode tripData = objectMapper.readTree(tripRes.getResponse().getContentAsString()).path("data");
        assertThat(tripData.path("stops").size()).isGreaterThanOrEqualTo(3);
        assertThat(tripData.path("legs").size()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void greetingDoesNotForcePickerAndMultiCityRouteIsOptimizedWithoutOriginHighlights() throws Exception {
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
                        .content("{\"title\":\"人性化对话与顺序优化\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String convId = objectMapper.readTree(convRes.getResponse().getContentAsString())
                .path("data").path("conversationId").asText();

        // 1. Casual greeting "你好" must NOT shove a location picker immediately
        MvcResult greetRes = mockMvc.perform(post("/api/v1/ai/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"你好\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String greetBlocks = objectMapper.readTree(greetRes.getResponse().getContentAsString())
                .path("data").path("assistantMessage").path("blocks").toString();
        assertThat(greetBlocks).doesNotContain("WIDGET_LOCATION_PICKER");
        assertThat(greetBlocks).contains("FOLLOWUP_SUGGESTIONS");

        // 2. User lists cities out of geographic order: from Wuhan to Shanghai, Nanjing, Suzhou
        MvcResult planReq = mockMvc.perform(post("/api/v1/ai/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"2026-12-20到2026-12-25从武汉出发去上海、南京、苏州玩6天\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String jobId = objectMapper.readTree(planReq.getResponse().getContentAsString())
                .path("data").path("activeJobId").asText();
        assertThat(jobId).isNotBlank();

        for (int i = 0; i < 30; i++) {
            MvcResult poll = mockMvc.perform(get("/api/v1/planning/jobs/" + jobId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            if ("SUCCEEDED".equals(objectMapper.readTree(poll.getResponse().getContentAsString())
                    .path("data").path("state").asText())) {
                break;
            }
            Thread.sleep(100);
        }

        MvcResult plansRes = mockMvc.perform(get("/api/v1/planning/jobs/" + jobId + "/plans")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode firstPlan = objectMapper.readTree(plansRes.getResponse().getContentAsString())
                .path("data").get(0).path("payload");
        // Geographic order from Wuhan: Nanjing -> Suzhou -> Shanghai -> return to Wuhan (default ROUND_TRIP)
        assertThat(firstPlan.path("routeSummary").asText()).isEqualTo("武汉 → 南京 → 苏州 → 上海 → 武汉");
        // Origin node must NOT have tourist highlights
        JsonNode originNode = firstPlan.path("nodes").get(0);
        assertThat(originNode.path("role").asText()).isEqualTo("ORIGIN");
        assertThat(originNode.path("highlights").size()).isEqualTo(0);
    }
}
