package com.qinglv.trip.planning.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.mapper.KbCityProfileMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * City-centric master data service backed by kb_city_profile.
 * Serves as the primary authority for city coordinates, adcode, province-to-city decomposition,
 * and city_id resolution for all child knowledge tables.
 */
@Service
@RequiredArgsConstructor
public class CityMasterService {

    private final KbCityProfileMapper cityProfileMapper;

    public List<KbCityProfile> listCities(String province, String keyword) {
        LambdaQueryWrapper<KbCityProfile> wrapper = new LambdaQueryWrapper<KbCityProfile>()
                .orderByDesc(KbCityProfile::getPopularScore)
                .orderByAsc(KbCityProfile::getCityName);
        if (province != null && !province.isBlank()) {
            wrapper.eq(KbCityProfile::getProvince, normalizeProvince(province));
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(KbCityProfile::getCityName, kw)
                    .or().like(KbCityProfile::getProvince, kw)
                    .or().like(KbCityProfile::getCityCode, kw));
        }
        return cityProfileMapper.selectList(wrapper);
    }

    public Optional<KbCityProfile> findById(Long id) {
        return Optional.ofNullable(id == null ? null : cityProfileMapper.selectById(id));
    }

    public Optional<KbCityProfile> findByName(String cityName) {
        if (cityName == null || cityName.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(cityProfileMapper.selectOne(new LambdaQueryWrapper<KbCityProfile>()
                .eq(KbCityProfile::getCityName, normalizeCity(cityName))
                .last("LIMIT 1")));
    }

    public Long resolveCityId(String cityName) {
        return findByName(cityName).map(KbCityProfile::getId).orElse(null);
    }

    public List<KbCityProfile> listAllEnabled() {
        return cityProfileMapper.selectList(new LambdaQueryWrapper<KbCityProfile>()
                .eq(KbCityProfile::getEnabled, true)
                .orderByDesc(KbCityProfile::getPopularScore));
    }

    public List<KbCityProfile> findEnabledByProvince(String province) {
        if (province == null || province.isBlank()) {
            return List.of();
        }
        String norm = normalizeProvince(province);
        return cityProfileMapper.selectList(new LambdaQueryWrapper<KbCityProfile>()
                .eq(KbCityProfile::getProvince, norm)
                .eq(KbCityProfile::getEnabled, true)
                .orderByDesc(KbCityProfile::getPopularScore));
    }

    public KbCityProfile saveOrUpdate(KbCityProfile city) {
        String normName = normalizeCity(city.getCityName());
        city.setCityName(normName);
        if (city.getProvince() != null) {
            city.setProvince(normalizeProvince(city.getProvince()));
        }
        city.setUpdatedAt(Instant.now());

        KbCityProfile existing = city.getId() != null
                ? cityProfileMapper.selectById(city.getId())
                : findByName(normName).orElse(null);

        if (existing != null) {
            city.setId(existing.getId());
            if (city.getCityCode() == null || city.getCityCode().isBlank()) {
                city.setCityCode(existing.getCityCode());
            }
            if (city.getPopularScore() == null) city.setPopularScore(existing.getPopularScore());
            if (city.getCrowdLevel() == null) city.setCrowdLevel(existing.getCrowdLevel());
            if (city.getCityTier() == null) city.setCityTier(existing.getCityTier());
            if (city.getRecommendedDaysMin() == null) city.setRecommendedDaysMin(existing.getRecommendedDaysMin());
            if (city.getRecommendedDaysMax() == null) city.setRecommendedDaysMax(existing.getRecommendedDaysMax());
            if (city.getEnabled() == null) city.setEnabled(existing.getEnabled());
            cityProfileMapper.updateById(city);
            return city;
        }

        city.setId(IdGenerator.nextId());
        if (city.getCityCode() == null || city.getCityCode().isBlank()) {
            city.setCityCode("CN-" + Math.abs(normName.hashCode() % 900000 + 100000));
        }
        if (city.getPopularScore() == null) city.setPopularScore(80);
        if (city.getCrowdLevel() == null || city.getCrowdLevel().isBlank()) city.setCrowdLevel("MEDIUM");
        if (city.getCityTier() == null || city.getCityTier().isBlank()) city.setCityTier("TIER2");
        if (city.getRecommendedDaysMin() == null) city.setRecommendedDaysMin(2);
        if (city.getRecommendedDaysMax() == null) city.setRecommendedDaysMax(4);
        if (city.getEnabled() == null) city.setEnabled(true);
        cityProfileMapper.insert(city);
        return city;
    }

    public void deleteById(Long id) {
        cityProfileMapper.deleteById(id);
    }

    public String normalizeCity(String name) {
        if (name == null) return "";
        String t = name.trim();
        return t.endsWith("市") && t.length() > 2 ? t.substring(0, t.length() - 1) : t;
    }

    public String normalizeProvince(String name) {
        if (name == null) return "";
        return name.trim()
                .replace("省", "")
                .replace("自治区", "")
                .replace("特别行政区", "")
                .replace("市", "");
    }
}
