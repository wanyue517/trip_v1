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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class KnowledgeBaseAndMemoryFlowTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void adminKbImportDrivesCityGuideAndConfirmedCheckinsDriveFootprints() throws Exception {
        // 1. Login
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"linxia\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        // 2. Admin imports knowledge-base entries for Chengdu (510100)
        String importJson = """
                {
                  "entries": [
                    {
                      "cityCode": "510100",
                      "cityName": "成都",
                      "category": "SPOT",
                      "title": "知识库导入·东郊记忆园区",
                      "summary": "后台知识库导入测试点位",
                      "durationMin": 120,
                      "latitude": 30.6685,
                      "longitude": 104.1225
                    },
                    {
                      "cityCode": "510100",
                      "cityName": "成都",
                      "category": "HOTEL_ZONE",
                      "title": "知识库导入·春熙路地铁枢纽区",
                      "summary": "双地铁换乘便利",
                      "priceRange": "¥300-550/晚",
                      "transitConvenience": "地铁2/3号线直达",
                      "recommended": true
                    }
                  ]
                }
                """;
        mockMvc.perform(post("/api/v1/admin/kb/city-guides/import")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(importJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));

        // 3. Create a formal trip to Chengdu
        MvcResult convRes = mockMvc.perform(post("/api/v1/ai/conversations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"知识库与足迹闭环\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String convId = objectMapper.readTree(convRes.getResponse().getContentAsString())
                .path("data").path("conversationId").asText();

        MvcResult msgRes = mockMvc.perform(post("/api/v1/ai/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"2026-12-20到2026-12-23从武汉出发去成都玩4天\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String jobId = objectMapper.readTree(msgRes.getResponse().getContentAsString())
                .path("data").path("activeJobId").asText();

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
                        .header("Idempotency-Key", "idem_kb_memory_test_001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":\"" + planId + "\",\"title\":\"成都执行与足迹\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode tripData = objectMapper.readTree(tripRes.getResponse().getContentAsString()).path("data");
        String tripId = tripData.path("tripId").asText();
        String chengduNodeKey = null;
        for (JsonNode s : tripData.path("stops")) {
            if ("成都".equals(s.path("displayName").asText())) {
                chengduNodeKey = s.path("nodeKey").asText();
                break;
            }
        }
        assertThat(chengduNodeKey).isNotBlank();

        // 4. Generate city guide -> verifies DB knowledge base entries are used
        MvcResult guideRes = mockMvc.perform(post("/api/v1/trips/" + tripId + "/cities/generate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodeKey\":\"" + chengduNodeKey + "\",\"pace\":\"RELAXED\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String guideBody = guideRes.getResponse().getContentAsString();
        assertThat(guideBody).contains("知识库导入·东郊记忆园区");
        assertThat(guideBody).contains("知识库导入·春熙路地铁枢纽区");

        // 5. Switch trip to ACTIVE (Travel Mode)
        mockMvc.perform(patch("/api/v1/trips/" + tripId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"state\":\"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("ACTIVE"));

        // 6. Create PENDING check-in -> must NOT be counted in footprints yet
        MvcResult checkinRes = mockMvc.perform(post("/api/v1/trips/" + tripId + "/checkins")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "nodeKey": "%s",
                                  "cityCode": "510100",
                                  "cityName": "成都",
                                  "placeName": "东郊记忆园区",
                                  "source": "FOREGROUND_GPS",
                                  "latitude": 30.6685,
                                  "longitude": 104.1225,
                                  "accuracyM": 18.0,
                                  "confirmImmediately": false
                                }
                                """.formatted(chengduNodeKey)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING_CONFIRMATION"))
                .andReturn();
        String checkinId = objectMapper.readTree(checkinRes.getResponse().getContentAsString())
                .path("data").path("checkinId").asText();

        mockMvc.perform(get("/api/v1/footprints")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.confirmedCheckinCount").value(0));

        // 7. Confirm check-in + attach photo -> footprints now reflects 1 city, 1 check-in, 1 photo
        mockMvc.perform(patch("/api/v1/checkins/" + checkinId + "/confirm")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"));

        mockMvc.perform(post("/api/v1/trips/" + tripId + "/photos")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "checkinId": %s,
                                  "cityName": "成都",
                                  "fileUrl": "https://cdn.example.com/trip/chengdu_01.jpg",
                                  "caption": "午后园区打卡"
                                }
                                """.formatted(checkinId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cityName").value("成都"));

        mockMvc.perform(get("/api/v1/footprints")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.visitedCityCount").value(1))
                .andExpect(jsonPath("$.data.confirmedCheckinCount").value(1))
                .andExpect(jsonPath("$.data.photoCount").value(1));

        // 8. Revoke check-in -> footprints drops back to 0 confirmed check-ins
        mockMvc.perform(patch("/api/v1/checkins/" + checkinId + "/revoke")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REVOKED"));

        mockMvc.perform(get("/api/v1/footprints")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.confirmedCheckinCount").value(0));
    }
}
