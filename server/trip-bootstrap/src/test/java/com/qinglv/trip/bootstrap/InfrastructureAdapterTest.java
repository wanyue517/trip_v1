package com.qinglv.trip.bootstrap;

import com.qinglv.trip.infrastructure.gateway.impl.OpenAiCompatibleModelGateway;
import com.qinglv.trip.infrastructure.gateway.impl.RoutingMapGateway;
import com.qinglv.trip.infrastructure.gateway.impl.RoutingTransportGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.infrastructure.model.TransportOption;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class InfrastructureAdapterTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OpenAiCompatibleModelGateway modelGateway;

    @Autowired
    private RoutingMapGateway mapGateway;

    @Autowired
    private RoutingTransportGateway transportGateway;

    @Test
    void extractsCleanJsonFromOpenAiCompatibleResponse() {
        String raw = """
                {
                  "choices": [
                    {
                      "message": {
                        "content": "```json\\n{\\"origin\\":\\"武汉\\",\\"mustVisit\\":[\\"成都\\"],\\"days\\":5}\\n```"
                      }
                    }
                  ]
                }
                """;
        Optional<String> extracted = modelGateway.extractAssistantJson(raw);
        assertThat(extracted).isPresent();
        assertThat(extracted.get()).contains("\"origin\":\"武汉\"");
    }

    @Test
    void parsesAmapPoiGeocodeRegeoAndTransportResponses() {
        String poiJson = """
                {
                  "status":"1",
                  "pois":[{"name":"成都大熊猫繁育研究基地","location":"104.1455,30.7377","adcode":"510108","pname":"四川省","cityname":"成都市","address":"熊猫大道1375号","type":"风景名胜"}]
                }
                """;
        List<PlaceCandidate> pois = mapGateway.parseAmapPlaceTextResponse(poiJson);
        assertThat(pois).hasSize(1);
        assertThat(pois.get(0).getName()).isEqualTo("成都大熊猫繁育研究基地");
        assertThat(pois.get(0).getCrs()).isEqualTo("GCJ-02");

        String regeoJson = """
                {
                  "status":"1",
                  "regeocode":{"addressComponent":{"province":"湖北省","city":"武汉市","district":"武昌区","adcode":"420106"}}
                }
                """;
        Optional<PlaceCandidate> regeo = mapGateway.parseAmapRegeoResponse(regeoJson, 30.59, 114.30);
        assertThat(regeo).isPresent();
        assertThat(regeo.get().getName()).isEqualTo("武汉");

        String transitJson = """
                {
                  "status":"1",
                  "route":{"transits":[{"cost":{"duration":"18600","transit_fee":"432.5"}}]}
                }
                """;
        Optional<TransportOption> rail = transportGateway.parseAmapTransitResponse(transitJson, "武汉", "成都");
        assertThat(rail).isPresent();
        assertThat(rail.get().getDurationMinutes()).isEqualTo(310);
        assertThat(rail.get().getProvider()).isEqualTo("AMAP_DIRECTION_V5");
    }

    @Test
    void exposesCapabilitiesAndPrivacySafeReverseGeocodeEndpoint() throws Exception {
        mockMvc.perform(get("/api/v1/system/capabilities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.service").value("qinglv-trip-server"));

        mockMvc.perform(post("/api/v1/places/reverse")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":30.5928,\"longitude\":114.3055,\"crs\":\"WGS84\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("武汉"));
    }
}
