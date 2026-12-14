package com.qinglv.trip.planning.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.entity.KbTripTheme;
import com.qinglv.trip.planning.domain.entity.KbTripThemeCity;
import com.qinglv.trip.planning.mapper.KbTripThemeCityMapper;
import com.qinglv.trip.planning.mapper.KbTripThemeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 5-Level DB-Driven Trip Theme Resolver:
 * L1: Multi-city cultural theme (kb_trip_theme + kb_trip_theme_city, coverage >= 50% & hits >= minMatchCount)
 * L2: Single-city dedicated theme or city-specific illustration/badge
 * L3: Same-province fallback ("<Province>深度游")
 * L4: Same-region fallback ("<Region>漫游")
 * L5: Cross-region universal fallback ("A · B 双城记" or "A至Z 跨城漫游")
 */
@Service
@RequiredArgsConstructor
public class TripThemeResolverService {

    private final KbTripThemeMapper themeMapper;
    private final KbTripThemeCityMapper themeCityMapper;
    private final CityMasterService cityMasterService;

    public record ResolvedTheme(
            String themeCode,
            String themeName,
            String illustrationUrl,
            String coverImageUrl,
            String accentColor,
            String matchLevel
    ) {
    }

    public ResolvedTheme resolveTheme(List<String> visitCityNames) {
        if (visitCityNames == null || visitCityNames.isEmpty()) {
            return new ResolvedTheme("DEFAULT", "轻旅漫游", null, null, "#2865DA", "L5_FALLBACK");
        }

        List<KbCityProfile> profiles = new ArrayList<>();
        for (String name : visitCityNames) {
            cityMasterService.findByName(name).ifPresent(profiles::add);
        }
        Set<Long> cityIds = profiles.stream().map(KbCityProfile::getId).collect(Collectors.toCollection(LinkedHashSet::new));
        KbCityProfile primaryCity = profiles.stream()
                .max(Comparator.comparingInt(c -> c.getPopularScore() == null ? 0 : c.getPopularScore()))
                .orElse(null);

        // L1 / L2: Query DB themes linked to any of these cities
        if (!cityIds.isEmpty()) {
            List<KbTripThemeCity> links = themeCityMapper.selectList(new LambdaQueryWrapper<KbTripThemeCity>()
                    .in(KbTripThemeCity::getCityId, cityIds));
            if (!links.isEmpty()) {
                Map<Long, Long> hitCountByTheme = links.stream()
                        .collect(Collectors.groupingBy(KbTripThemeCity::getThemeId, Collectors.counting()));
                List<KbTripTheme> enabledThemes = themeMapper.selectList(new LambdaQueryWrapper<KbTripTheme>()
                        .in(KbTripTheme::getId, hitCountByTheme.keySet())
                        .eq(KbTripTheme::getEnabled, true)
                        .orderByAsc(KbTripTheme::getPriority));

                KbTripTheme bestTheme = null;
                double bestScore = -1.0;
                for (KbTripTheme t : enabledThemes) {
                    long hits = hitCountByTheme.getOrDefault(t.getId(), 0L);
                    int minReq = t.getMinMatchCount() == null ? 2 : t.getMinMatchCount();
                    double coverage = (double) hits / Math.max(1, visitCityNames.size());
                    if (hits >= minReq && (visitCityNames.size() == 1 || coverage >= 0.5)) {
                        double score = coverage * 100.0 + hits * 10.0 - (t.getPriority() == null ? 100 : t.getPriority()) * 0.1;
                        if (score > bestScore) {
                            bestScore = score;
                            bestTheme = t;
                        }
                    }
                }
                if (bestTheme != null) {
                    String illus = firstNonBlank(bestTheme.getIllustrationUrl(),
                            primaryCity != null ? primaryCity.getIllustrationUrl() : null);
                    String cover = firstNonBlank(bestTheme.getCoverImageUrl(),
                            primaryCity != null ? primaryCity.getCoverImageUrl() : null);
                    String color = firstNonBlank(bestTheme.getAccentColor(),
                            primaryCity != null ? primaryCity.getThemeColorHex() : "#2865DA");
                    String level = visitCityNames.size() == 1 ? "L2_SINGLE_THEME" : "L1_MULTI_THEME";
                    return new ResolvedTheme(bestTheme.getThemeCode(), bestTheme.getThemeName(), illus, cover, color, level);
                }
            }
        }

        // L2 Single-city landmark fallback
        if (visitCityNames.size() == 1) {
            String city = visitCityNames.get(0);
            String illus = primaryCity != null ? primaryCity.getIllustrationUrl() : null;
            String cover = primaryCity != null ? primaryCity.getCoverImageUrl() : null;
            String color = firstNonBlank(primaryCity != null ? primaryCity.getThemeColorHex() : null, "#2865DA");
            return new ResolvedTheme("CITY_" + city, city + "漫游", illus, cover, color, "L2_SINGLE_CITY");
        }

        // L3 Same-province fallback
        Set<String> provinces = profiles.stream()
                .map(KbCityProfile::getProvince)
                .filter(Objects::nonNull)
                .filter(s -> !s.isBlank())
                .collect(Collectors.toSet());
        if (provinces.size() == 1 && profiles.size() == visitCityNames.size()) {
            String prov = provinces.iterator().next();
            String illus = primaryCity != null ? primaryCity.getIllustrationUrl() : null;
            String cover = primaryCity != null ? primaryCity.getCoverImageUrl() : null;
            String color = firstNonBlank(primaryCity != null ? primaryCity.getThemeColorHex() : null, "#087D68");
            return new ResolvedTheme("PROV_" + prov, prov + "深度游", illus, cover, color, "L3_PROVINCE");
        }

        // L4 Same-region fallback
        Set<String> regions = profiles.stream()
                .map(KbCityProfile::getRegion)
                .filter(Objects::nonNull)
                .filter(s -> !s.isBlank())
                .collect(Collectors.toSet());
        if (regions.size() == 1 && profiles.size() == visitCityNames.size()) {
            String region = regions.iterator().next();
            String illus = primaryCity != null ? primaryCity.getIllustrationUrl() : null;
            String cover = primaryCity != null ? primaryCity.getCoverImageUrl() : null;
            String color = firstNonBlank(primaryCity != null ? primaryCity.getThemeColorHex() : null, "#2865DA");
            return new ResolvedTheme("REGION_" + region, region + "漫游", illus, cover, color, "L4_REGION");
        }

        // L5 Universal cross-region fallback
        String title = visitCityNames.size() == 2
                ? visitCityNames.get(0) + " · " + visitCityNames.get(1) + " 双城记"
                : visitCityNames.get(0) + "至" + visitCityNames.get(visitCityNames.size() - 1) + " 跨城漫游";
        String illus = primaryCity != null ? primaryCity.getIllustrationUrl() : null;
        String cover = primaryCity != null ? primaryCity.getCoverImageUrl() : null;
        String color = firstNonBlank(primaryCity != null ? primaryCity.getThemeColorHex() : null, "#7251C2");
        return new ResolvedTheme("CROSS_REGION", title, illus, cover, color, "L5_FALLBACK");
    }

    public List<Map<String, Object>> listAllAdminThemes() {
        List<KbTripTheme> themes = themeMapper.selectList(new LambdaQueryWrapper<KbTripTheme>()
                .orderByAsc(KbTripTheme::getPriority, KbTripTheme::getId));
        List<KbTripThemeCity> allLinks = themeCityMapper.selectList(null);
        Map<Long, List<Long>> cityIdsByTheme = allLinks.stream()
                .collect(Collectors.groupingBy(KbTripThemeCity::getThemeId,
                        Collectors.mapping(KbTripThemeCity::getCityId, Collectors.toList())));
        List<Map<String, Object>> out = new ArrayList<>();
        for (KbTripTheme t : themes) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("theme", t);
            row.put("cityIds", cityIdsByTheme.getOrDefault(t.getId(), List.of()));
            out.add(row);
        }
        return out;
    }

    @Transactional
    public KbTripTheme saveTheme(KbTripTheme theme, List<Long> cityIds) {
        if (theme.getId() == null) {
            theme.setId(IdGenerator.nextId());
            if (theme.getCreatedAt() == null) theme.setCreatedAt(Instant.now());
            if (theme.getEnabled() == null) theme.setEnabled(true);
            if (theme.getMinMatchCount() == null) theme.setMinMatchCount(2);
            if (theme.getPriority() == null) theme.setPriority(50);
            if (theme.getAccentColor() == null || theme.getAccentColor().isBlank()) theme.setAccentColor("#2865DA");
            themeMapper.insert(theme);
        } else {
            themeMapper.updateById(theme);
        }
        if (cityIds != null) {
            themeCityMapper.delete(new LambdaQueryWrapper<KbTripThemeCity>().eq(KbTripThemeCity::getThemeId, theme.getId()));
            for (Long cid : cityIds) {
                KbTripThemeCity link = new KbTripThemeCity();
                link.setId(IdGenerator.nextId());
                link.setThemeId(theme.getId());
                link.setCityId(cid);
                themeCityMapper.insert(link);
            }
        }
        return theme;
    }

    @Transactional
    public void deleteTheme(Long id) {
        themeCityMapper.delete(new LambdaQueryWrapper<KbTripThemeCity>().eq(KbTripThemeCity::getThemeId, id));
        themeMapper.deleteById(id);
    }

    private String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) return a;
        return b;
    }
}
