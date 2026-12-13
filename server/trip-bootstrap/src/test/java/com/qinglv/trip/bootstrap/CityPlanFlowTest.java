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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class CityPlanFlowTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void generateAndEditCityGuideWithLockProtection() throws Exception {
        // 1. Login
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"linxia\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        // 2. Create conversation & complete planning to get a formal Trip
        MvcResult convRes = mockMvc.perform(post("/api/v1/ai/conversations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"城市攻略测试\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String convId = objectMapper.readTree(convRes.getResponse().getContentAsString())
                .path("data").path("conversationId").asText();

        MvcResult msgRes = mockMvc.perform(post("/api/v1/ai/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"2026-12-18到2026-12-22从武汉出发去成都玩5天\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String jobId = objectMapper.readTree(msgRes.getResponse().getContentAsString())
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
        String planId = objectMapper.readTree(plansRes.getResponse().getContentAsString())
                .path("data").get(0).path("planId").asText();

        MvcResult tripRes = mockMvc.perform(post("/api/v1/trips")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "idem_city_plan_test_001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":\"" + planId + "\",\"title\":\"成都城市攻略测试\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode tripData = objectMapper.readTree(tripRes.getResponse().getContentAsString()).path("data");
        String tripId = tripData.path("tripId").asText();
        String targetNodeKey = null;
        for (JsonNode stop : tripData.path("stops")) {
            if (!"ORIGIN".equals(stop.path("role").asText())) {
                targetNodeKey = stop.path("nodeKey").asText();
                break;
            }
        }
        assertThat(targetNodeKey).isNotBlank();

        // 3. Generate city guide
        MvcResult genRes = mockMvc.perform(post("/api/v1/trips/" + tripId + "/cities/generate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodeKey\":\"" + targetNodeKey + "\",\"pace\":\"MODERATE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.generated").value(true))
                .andReturn();
        JsonNode guideData = objectMapper.readTree(genRes.getResponse().getContentAsString()).path("data");
        assertThat(guideData.path("days").size()).isGreaterThanOrEqualTo(1);
        assertThat(guideData.path("hotelZones").size()).isGreaterThanOrEqualTo(2);

        String dayPlanId = guideData.path("days").get(0).path("dayPlanId").asText();

        // 4. Fetch persisted guide
        mockMvc.perform(get("/api/v1/trips/" + tripId + "/cities/" + targetNodeKey + "/guide")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.generated").value(true))
                .andExpect(jsonPath("$.data.days[0].dayPlanId").value(dayPlanId));

        // 5. Add custom plan item
        MvcResult addRes = mockMvc.perform(post("/api/v1/trips/" + tripId + "/days/" + dayPlanId + "/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"人民公园喝茶\",\"type\":\"REST\",\"startsAt\":\"15:30\",\"durationMin\":60}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("人民公园喝茶"))
                .andReturn();
        String customItemId = objectMapper.readTree(addRes.getResponse().getContentAsString())
                .path("data").path("itemId").asText();

        // 6. Lock custom item -> delete must be rejected with 422
        mockMvc.perform(patch("/api/v1/trips/" + tripId + "/items/" + customItemId + "/lock")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.locked").value(true));

        mockMvc.perform(delete("/api/v1/trips/" + tripId + "/items/" + customItemId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42202));

        // 7. Reorder: swapping first two unlocked items while keeping locked last item fixed succeeds
        MvcResult refreshed = mockMvc.perform(get("/api/v1/trips/" + tripId + "/cities/" + targetNodeKey + "/guide")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = objectMapper.readTree(refreshed.getResponse().getContentAsString())
                .path("data").path("days").get(0).path("items");
        List<String> ids = new ArrayList<>();
        for (JsonNode it : items) {
            ids.add(it.path("itemId").asText());
        }
        Collections.swap(ids, 0, 1);

        String reorderBody = objectMapper.writeValueAsString(java.util.Map.of("itemIds", ids));
        mockMvc.perform(put("/api/v1/trips/" + tripId + "/days/" + dayPlanId + "/items/reorder")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reorderBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].itemId").value(ids.get(0)));

        // 8. Unlock & delete custom item succeeds
        mockMvc.perform(patch("/api/v1/trips/" + tripId + "/items/" + customItemId + "/lock")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.locked").value(false));

        mockMvc.perform(delete("/api/v1/trips/" + tripId + "/items/" + customItemId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }
}
