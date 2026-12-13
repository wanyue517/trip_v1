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
class PluggableSkillAndAdminFlowTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void regionRecommendScopeGuardBannerAndFeedbackAdminFlow() throws Exception {
        // 1. Login
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"linxia\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        // 2. Create conversation & ask province-level trip ("西安到山西七日旅行") -> expects REGION_RECOMMEND_LIST
        MvcResult convRes = mockMvc.perform(post("/api/v1/ai/conversations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"山西7日测试\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String convId = objectMapper.readTree(convRes.getResponse().getContentAsString())
                .path("data").path("conversationId").asText();

        MvcResult shanxiRes = mockMvc.perform(post("/api/v1/ai/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"给我规划一下西安到山西的7日旅行\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String shanxiBlocks = objectMapper.readTree(shanxiRes.getResponse().getContentAsString())
                .path("data").path("assistantMessage").path("blocks").toString();
        assertThat(shanxiBlocks).contains("REGION_RECOMMEND_LIST");
        assertThat(shanxiBlocks).contains("太原");

        // 3. Out-of-scope query -> expects polite ScopeGuardSkill reply without location picker
        MvcResult oosRes = mockMvc.perform(post("/api/v1/ai/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"帮我写一段Python爬虫代码\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String oosBlocks = objectMapper.readTree(oosRes.getResponse().getContentAsString())
                .path("data").path("assistantMessage").path("blocks").toString();
        assertThat(oosBlocks).contains("超出");
        assertThat(oosBlocks).doesNotContain("WIDGET_LOCATION_PICKER");

        // 4. Admin lists skills & creates home banner -> public /app/banners returns it
        mockMvc.perform(get("/api/v1/admin/skills")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(6)));

        mockMvc.perform(post("/api/v1/admin/banners")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"晋善晋美 · 山西古建\",\"subtitle\":\"太原 · 平遥 · 大同 7日\",\"actionPrompt\":\"从西安去山西玩7天\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/app/banners"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].title").value("晋善晋美 · 山西古建"));

        // 5. User submits POI error feedback -> Admin resolves it
        MvcResult fbRes = mockMvc.perform(post("/api/v1/kb/feedback")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cityName\":\"成都\",\"poiTitle\":\"某博物馆\",\"feedbackType\":\"HOURS_WRONG\",\"detail\":\"周一闭馆\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String fbId = objectMapper.readTree(fbRes.getResponse().getContentAsString())
                .path("data").path("id").asText();

        mockMvc.perform(patch("/api/v1/admin/feedback/" + fbId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESOLVED"));
    }
}
