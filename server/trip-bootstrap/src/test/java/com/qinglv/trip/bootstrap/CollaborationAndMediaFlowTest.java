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

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class CollaborationAndMediaFlowTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void checklistExpenseShareAndMediaUploadFlow() throws Exception {
        // 1. Login
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"linxia\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        // 2. Create a formal trip
        MvcResult convRes = mockMvc.perform(post("/api/v1/ai/conversations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"P1协作测试\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String convId = objectMapper.readTree(convRes.getResponse().getContentAsString())
                .path("data").path("conversationId").asText();

        MvcResult msgRes = mockMvc.perform(post("/api/v1/ai/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"2026-12-20到2026-12-22从武汉出发去成都玩3天\"}"))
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
                        .header("Idempotency-Key", "idem_p1_collab_test_001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":\"" + planId + "\",\"title\":\"成都三日行\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String tripId = objectMapper.readTree(tripRes.getResponse().getContentAsString())
                .path("data").path("tripId").asText();

        // 3. Checklist add -> toggle -> delete
        MvcResult ckAdd = mockMvc.perform(post("/api/v1/trips/" + tripId + "/checklist")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"身份证\",\"category\":\"DOCS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checked").value(false))
                .andReturn();
        String itemId = objectMapper.readTree(ckAdd.getResponse().getContentAsString())
                .path("data").path("itemId").asText();

        mockMvc.perform(patch("/api/v1/trips/" + tripId + "/checklist/" + itemId + "/toggle")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checked").value(true));

        // 4. Expense add -> summary
        mockMvc.perform(post("/api/v1/trips/" + tripId + "/expenses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"高铁票\",\"category\":\"TRANSPORT\",\"amount\":432.50}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/trips/" + tripId + "/expenses")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalSpent").value(432.5));

        // 5. Share invite create -> join
        MvcResult shareRes = mockMvc.perform(post("/api/v1/trips/" + tripId + "/shares")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"EDITOR\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String inviteToken = objectMapper.readTree(shareRes.getResponse().getContentAsString())
                .path("data").path("inviteToken").asText();
        assertThat(inviteToken).startsWith("TRIP-");

        mockMvc.perform(post("/api/v1/shares/" + inviteToken + "/join")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.joined").value(true));

        // 6. Media upload (valid JPEG header) -> public GET fetch
        byte[] fakeJpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10};
        String b64 = Base64.getEncoder().encodeToString(fakeJpeg);
        MvcResult uploadRes = mockMvc.perform(post("/api/v1/media/upload")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"base64Data\":\"" + b64 + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode uploadData = objectMapper.readTree(uploadRes.getResponse().getContentAsString()).path("data");
        String mediaUrl = uploadData.path("url").asText();
        assertThat(mediaUrl).startsWith("/api/v1/media/");

        mockMvc.perform(get(mediaUrl))
                .andExpect(status().isOk());

        // 7. Delete trip cleanly
        mockMvc.perform(delete("/api/v1/trips/" + tripId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }
}
