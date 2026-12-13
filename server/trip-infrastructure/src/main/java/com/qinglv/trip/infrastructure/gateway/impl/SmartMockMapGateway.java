package com.qinglv.trip.infrastructure.gateway.impl;

import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Component
public class SmartMockMapGateway implements MapGateway {

    private final Map<String, PlaceCandidate> cityCatalog = new LinkedHashMap<>();

    public SmartMockMapGateway() {
        register("420100", "武汉", "湖北省", "华中", 30.5928, 114.3055,
                List.of("黄鹤楼", "东湖绿道", "粮道街过早"), List.of("美食", "历史", "江景"));
        register("510100", "成都", "四川省", "西南", 30.5728, 104.0668,
                List.of("大熊猫繁育研究基地", "人民公园茶馆", "锦里与宽窄巷子"), List.of("美食", "熊猫", "轻松", "人文"));
        register("500100", "重庆", "重庆市", "西南", 29.5630, 106.5516,
                List.of("洪崖洞夜景", "李子坝轻轨", "鹅岭二厂"), List.of("美食", "夜景", "摄影", "城市漫步"));
        register("511100", "乐山", "四川省", "西南", 29.5521, 103.7656,
                List.of("乐山大佛", "张公桥跷脚牛肉", "苏稽古镇"), List.of("美食", "历史", "顺路推荐", "自然"));
        register("510181", "都江堰", "四川省", "西南", 30.9887, 103.6472,
                List.of("都江堰水利工程", "青城山", "南桥蓝眼泪"), List.of("自然", "历史", "轻松"));
        register("610100", "西安", "陕西省", "西北", 34.3416, 108.9398,
                List.of("秦始皇兵马俑", "大唐不夜城", "西安城墙"), List.of("历史", "美食", "人文"));
        register("320100", "南京", "江苏省", "华东", 32.0603, 118.7969,
                List.of("中山陵", "夫子庙秦淮河", "老门东"), List.of("历史", "人文", "美食"));
        register("320500", "苏州", "江苏省", "华东", 31.2989, 120.5853,
                List.of("拙政园", "平江路", "苏州博物馆"), List.of("园林", "人文", "轻松", "摄影"));
        register("330100", "杭州", "浙江省", "华东", 30.2741, 120.1551,
                List.of("西湖十景", "灵隐寺", "龙井村"), List.of("自然", "轻松", "摄影"));
        register("310100", "上海", "上海市", "华东", 31.2304, 121.4737,
                List.of("外滩", "武康路", "豫园"), List.of("都市", "美食", "摄影"));
        register("110100", "北京", "北京市", "华北", 39.9042, 116.4074,
                List.of("故宫博物院", "颐和园", "什刹海"), List.of("历史", "人文", "亲子"));
        register("430100", "长沙", "湖南省", "华中", 28.2282, 112.9388,
                List.of("岳麓山", "橘子洲头", "坡子街"), List.of("美食", "夜景", "轻松"));
        register("532900", "大理", "云南省", "西南", 25.6065, 100.2676,
                List.of("洱海生态廊道", "大理古城", "喜洲古镇"), List.of("自然", "治愈", "摄影", "轻松"));
        register("530700", "丽江", "云南省", "西南", 26.8550, 100.2277,
                List.of("玉龙雪山", "丽江古城", "束河古镇"), List.of("自然", "摄影", "人文"));
        register("530100", "昆明", "云南省", "西南", 25.0389, 102.7183,
                List.of("滇池海埂", "翠湖公园", "斗南花市"), List.of("自然", "轻松", "美食"));
        register("350200", "厦门", "福建省", "华东", 24.4798, 118.0894,
                List.of("鼓浪屿", "环岛路", "沙坡尾"), List.of("海滨", "轻松", "美食", "摄影"));
        register("440100", "广州", "广东省", "华南", 23.1291, 113.2644,
                List.of("沙面岛", "永庆坊", "早茶文化"), List.of("美食", "人文", "轻松"));
        register("321000", "扬州", "江苏省", "华东", 32.3942, 119.4129,
                List.of("瘦西湖", "东关街", "个园"), List.of("美食", "园林", "顺路推荐", "轻松"));
        register("420500", "宜昌", "湖北省", "华中", 30.6919, 111.2865,
                List.of("三峡大坝", "三峡人家", "清江画廊"), List.of("自然", "顺路推荐"));
    }

    private void register(String code, String name, String province, String region,
                          double lat, double lng, List<String> highlights, List<String> tags) {
        cityCatalog.put(name, PlaceCandidate.builder()
                .cityCode(code)
                .name(name)
                .province(province)
                .region(region)
                .latitude(lat)
                .longitude(lng)
                .crs("GCJ-02")
                .source("OFFICIAL_CATALOG")
                .highlights(highlights)
                .tags(tags)
                .build());
    }

    @Override
    public List<PlaceCandidate> searchPlaces(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return listPopularCities();
        }
        String normalized = keyword.trim().toLowerCase(Locale.ROOT);
        List<PlaceCandidate> result = new ArrayList<>();
        for (PlaceCandidate candidate : cityCatalog.values()) {
            if (candidate.getName().toLowerCase(Locale.ROOT).contains(normalized)
                    || candidate.getProvince().toLowerCase(Locale.ROOT).contains(normalized)
                    || candidate.getCityCode().equals(normalized)) {
                result.add(candidate);
            }
        }
        return result;
    }

    @Override
    public Optional<PlaceCandidate> findByNameOrCode(String query) {
        if (query == null || query.isBlank()) {
            return Optional.empty();
        }
        String cleaned = query.trim().replace("市", "");
        if (cityCatalog.containsKey(cleaned)) {
            return Optional.of(cityCatalog.get(cleaned));
        }
        return cityCatalog.values().stream()
                .filter(c -> c.getCityCode().equals(cleaned) || c.getName().contains(cleaned))
                .findFirst();
    }

    @Override
    public List<PlaceCandidate> listPopularCities() {
        List<String> popular = List.of("武汉", "成都", "重庆", "西安", "北京", "上海", "南京", "苏州", "杭州", "长沙", "大理", "厦门");
        List<PlaceCandidate> out = new ArrayList<>();
        for (String name : popular) {
            PlaceCandidate c = cityCatalog.get(name);
            if (c != null) {
                out.add(c);
            }
        }
        return out;
    }

    @Override
    public List<PlaceCandidate> findEnRouteCandidates(String fromCity, String toCity, List<String> excludedCities) {
        Set<String> excluded = excludedCities == null ? Set.of() : Set.copyOf(excludedCities);
        List<String> candidateNames = new ArrayList<>();
        if ((eq(fromCity, "成都") && eq(toCity, "重庆")) || (eq(fromCity, "重庆") && eq(toCity, "成都"))) {
            candidateNames.add("乐山");
            candidateNames.add("都江堰");
        } else if ((eq(fromCity, "武汉") && eq(toCity, "成都")) || (eq(fromCity, "武汉") && eq(toCity, "重庆"))) {
            candidateNames.add("宜昌");
        } else if ((eq(fromCity, "南京") && eq(toCity, "苏州")) || (eq(fromCity, "南京") && eq(toCity, "上海"))) {
            candidateNames.add("扬州");
        } else if ((eq(fromCity, "昆明") && eq(toCity, "丽江")) || (eq(fromCity, "丽江") && eq(toCity, "昆明"))) {
            candidateNames.add("大理");
        } else if (eq(toCity, "成都")) {
            candidateNames.add("乐山");
        }
        List<PlaceCandidate> result = new ArrayList<>();
        for (String name : candidateNames) {
            if (!excluded.contains(name) && !eq(name, fromCity) && !eq(name, toCity)) {
                PlaceCandidate place = cityCatalog.get(name);
                if (place != null) {
                    result.add(place);
                }
            }
        }
        return result;
    }

    private boolean eq(String a, String b) {
        return a != null && b != null && a.replace("市", "").equals(b.replace("市", ""));
    }
}
