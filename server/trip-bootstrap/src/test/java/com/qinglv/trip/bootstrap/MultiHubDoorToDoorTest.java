package com.qinglv.trip.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.planning.service.CityHubService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MultiHubDoorToDoorTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CityHubService cityHubService;

    @Test
    void multiHubImportAndDoorToDoorSelectionRejectsExpensiveSuburbHub() throws Exception {
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"linxia\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(reg.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        // 1. Batch import two hubs in 西安: main metro hub vs remote expensive suburb hub
        mockMvc.perform(post("/api/v1/admin/hubs/import")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "hubs", List.of(
                                        Map.ofEntries(
                                                Map.entry("cityCode", "CN-XIY"),
                                                Map.entry("cityName", "西安"),
                                                Map.entry("hubName", "西安北站"),
                                                Map.entry("hubType", "HSR"),
                                                Map.entry("hubTier", "MAIN"),
                                                Map.entry("latitude", 34.3766),
                                                Map.entry("longitude", 108.9389),
                                                Map.entry("distanceToCenterKm", 13.5),
                                                Map.entry("metroLines", "2号线/4号线/14号线"),
                                                Map.entry("metroMinutes", 25),
                                                Map.entry("metroCost", 5),
                                                Map.entry("taxiMinutes", 30),
                                                Map.entry("taxiCost", 40)
                                        ),
                                        Map.ofEntries(
                                                Map.entry("cityCode", "CN-XIY"),
                                                Map.entry("cityName", "西安"),
                                                Map.entry("hubName", "西安远郊站"),
                                                Map.entry("hubType", "HSR"),
                                                Map.entry("hubTier", "SUBURB"),
                                                Map.entry("latitude", 34.5500),
                                                Map.entry("longitude", 109.2500),
                                                Map.entry("distanceToCenterKm", 48.0),
                                                Map.entry("metroLines", ""),
                                                Map.entry("metroMinutes", 90),
                                                Map.entry("metroCost", 15),
                                                Map.entry("taxiMinutes", 75),
                                                Map.entry("taxiCost", 160)
                                        )
                                )
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(2));

        // 2. Verify Admin list endpoint returns seeded + imported hubs
        mockMvc.perform(get("/api/v1/admin/hubs?cityName=西安")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(2)));

        // 3. Door-to-door selector must choose 西安北站 for HSR (never 西安站 or expensive SUBURB hub),
        //    and 太原南站 for 太原 HSR (never 汽车客运东站)!
        CityHubService.ResolvedHub xianHsr = cityHubService.selectBestHub("西安", "RAIL", false, "西安站", 34.26, 108.94);
        CityHubService.ResolvedHub xianBudgetHsr = cityHubService.selectBestHub("西安", "RAIL", true, "西安站", 34.26, 108.94);
        CityHubService.ResolvedHub taiyuanHsr = cityHubService.selectBestHub("太原", "RAIL", false, null, 37.87, 112.55);

        assertThat(xianHsr.hubName()).isEqualTo("西安北站");
        assertThat(xianHsr.latitude()).isEqualTo(34.3766);
        assertThat(xianHsr.longitude()).isEqualTo(108.9389);
        assertThat(xianBudgetHsr.hubName()).isEqualTo("西安北站");
        assertThat(taiyuanHsr.hubName()).isEqualTo("太原南站");
        assertThat(taiyuanHsr.hubName()).doesNotContain("汽车");
    }
}
