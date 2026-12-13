package com.qinglv.trip.planning.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.planning.domain.entity.KbCityCostProfile;
import com.qinglv.trip.planning.domain.entity.KbDynamicAdvisory;
import com.qinglv.trip.planning.mapper.KbCityCostProfileMapper;
import com.qinglv.trip.planning.mapper.KbDynamicAdvisoryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Manages two dynamic intelligence loops:
 * 1) City daily cost profile cache (admin cold-start + incremental user expense feedback loop)
 * 2) Time-windowed dynamic advisories (renovations, temporary closures, weather/crowd alerts)
 */
@Service
@RequiredArgsConstructor
public class DynamicIntelligenceService {

    private final KbCityCostProfileMapper costProfileMapper;
    private final KbDynamicAdvisoryMapper advisoryMapper;
    private final CityMasterService cityMasterService;

    public KbCityCostProfile getOrDefaultCostProfile(String cityName) {
        String normalized = normalizeCity(cityName);
        KbCityCostProfile found = costProfileMapper.selectOne(new LambdaQueryWrapper<KbCityCostProfile>()
                .eq(KbCityCostProfile::getCityName, normalized)
                .last("LIMIT 1"));
        if (found != null) {
            return found;
        }
        KbCityCostProfile def = new KbCityCostProfile();
        def.setCityName(normalized);
        def.setHotelMin(BigDecimal.valueOf(220));
        def.setHotelMax(BigDecimal.valueOf(380));
        def.setFoodDailyMin(BigDecimal.valueOf(100));
        def.setFoodDailyMax(BigDecimal.valueOf(180));
        def.setTicketDailyMin(BigDecimal.valueOf(60));
        def.setTicketDailyMax(BigDecimal.valueOf(150));
        def.setLocalTransitDaily(BigDecimal.valueOf(35));
        def.setSampleCount(0);
        def.setSource("DEFAULT");
        return def;
    }

    /**
     * Incrementally updates a city's cached daily cost profile using anonymized user actual expenses.
     */
    public KbCityCostProfile recordUserCostSample(String cityName,
                                                  BigDecimal hotelPerNight,
                                                  BigDecimal foodPerDay,
                                                  BigDecimal ticketPerDay) {
        String normalized = normalizeCity(cityName);
        KbCityCostProfile existing = costProfileMapper.selectOne(new LambdaQueryWrapper<KbCityCostProfile>()
                .eq(KbCityCostProfile::getCityName, normalized)
                .last("LIMIT 1"));
        if (existing == null) {
            KbCityCostProfile created = getOrDefaultCostProfile(normalized);
            created.setId(IdGenerator.nextId());
            if (hotelPerNight != null && hotelPerNight.doubleValue() > 40) {
                created.setHotelMin(hotelPerNight.multiply(BigDecimal.valueOf(0.85)).setScale(2, RoundingMode.HALF_UP));
                created.setHotelMax(hotelPerNight.multiply(BigDecimal.valueOf(1.20)).setScale(2, RoundingMode.HALF_UP));
            }
            if (foodPerDay != null && foodPerDay.doubleValue() > 20) {
                created.setFoodDailyMin(foodPerDay.multiply(BigDecimal.valueOf(0.85)).setScale(2, RoundingMode.HALF_UP));
                created.setFoodDailyMax(foodPerDay.multiply(BigDecimal.valueOf(1.20)).setScale(2, RoundingMode.HALF_UP));
            }
            if (ticketPerDay != null && ticketPerDay.doubleValue() >= 0) {
                created.setTicketDailyMin(ticketPerDay.multiply(BigDecimal.valueOf(0.85)).setScale(2, RoundingMode.HALF_UP));
                created.setTicketDailyMax(ticketPerDay.multiply(BigDecimal.valueOf(1.20)).setScale(2, RoundingMode.HALF_UP));
            }
            created.setSampleCount(1);
            created.setSource("USER_AGGREGATED");
            created.setUpdatedAt(Instant.now());
            costProfileMapper.insert(created);
            return created;
        }

        int n = Math.max(1, existing.getSampleCount() == null ? 1 : existing.getSampleCount());
        if (hotelPerNight != null && hotelPerNight.doubleValue() > 40) {
            BigDecimal nextAvg = weightedAvg(existing.getHotelMax(), n, hotelPerNight);
            existing.setHotelMin(nextAvg.multiply(BigDecimal.valueOf(0.75)).setScale(2, RoundingMode.HALF_UP));
            existing.setHotelMax(nextAvg.setScale(2, RoundingMode.HALF_UP));
        }
        if (foodPerDay != null && foodPerDay.doubleValue() > 20) {
            BigDecimal nextAvg = weightedAvg(existing.getFoodDailyMax(), n, foodPerDay);
            existing.setFoodDailyMin(nextAvg.multiply(BigDecimal.valueOf(0.75)).setScale(2, RoundingMode.HALF_UP));
            existing.setFoodDailyMax(nextAvg.setScale(2, RoundingMode.HALF_UP));
        }
        if (ticketPerDay != null && ticketPerDay.doubleValue() >= 0) {
            BigDecimal nextAvg = weightedAvg(existing.getTicketDailyMax(), n, ticketPerDay);
            existing.setTicketDailyMin(nextAvg.multiply(BigDecimal.valueOf(0.75)).setScale(2, RoundingMode.HALF_UP));
            existing.setTicketDailyMax(nextAvg.setScale(2, RoundingMode.HALF_UP));
        }
        existing.setSampleCount(n + 1);
        existing.setSource("USER_AGGREGATED");
        existing.setUpdatedAt(Instant.now());
        costProfileMapper.updateById(existing);
        return existing;
    }

    public List<KbDynamicAdvisory> findActiveAdvisories(String cityName, LocalDate travelDate) {
        if (cityName == null || cityName.isBlank()) {
            return List.of();
        }
        LocalDate refDate = travelDate != null ? travelDate : LocalDate.now();
        return advisoryMapper.selectList(new LambdaQueryWrapper<KbDynamicAdvisory>()
                .eq(KbDynamicAdvisory::getCityName, normalizeCity(cityName))
                .eq(KbDynamicAdvisory::getEnabled, true)
                .le(KbDynamicAdvisory::getValidFrom, refDate)
                .ge(KbDynamicAdvisory::getValidUntil, refDate)
                .orderByDesc(KbDynamicAdvisory::getScorePenalty));
    }

    public List<KbCityCostProfile> listAllCostProfiles() {
        return costProfileMapper.selectList(new LambdaQueryWrapper<KbCityCostProfile>()
                .orderByAsc(KbCityCostProfile::getCityName));
    }

    public KbCityCostProfile upsertCostProfile(KbCityCostProfile profile) {
        String normalized = normalizeCity(profile.getCityName());
        profile.setCityName(normalized);
        if (profile.getCityId() == null) {
            profile.setCityId(cityMasterService.resolveCityId(normalized));
        }
        profile.setUpdatedAt(Instant.now());
        KbCityCostProfile existing = costProfileMapper.selectOne(new LambdaQueryWrapper<KbCityCostProfile>()
                .eq(KbCityCostProfile::getCityName, normalized)
                .last("LIMIT 1"));
        if (existing != null) {
            profile.setId(existing.getId());
            if (profile.getSampleCount() == null) {
                profile.setSampleCount(existing.getSampleCount());
            }
            costProfileMapper.updateById(profile);
            return profile;
        }
        if (profile.getId() == null) {
            profile.setId(IdGenerator.nextId());
        }
        if (profile.getSampleCount() == null) {
            profile.setSampleCount(1);
        }
        if (profile.getSource() == null || profile.getSource().isBlank()) {
            profile.setSource("ADMIN");
        }
        costProfileMapper.insert(profile);
        return profile;
    }

    public void deleteCostProfile(Long id) {
        costProfileMapper.deleteById(id);
    }

    public List<KbDynamicAdvisory> listAllAdvisories(String cityName) {
        LambdaQueryWrapper<KbDynamicAdvisory> wrapper = new LambdaQueryWrapper<KbDynamicAdvisory>()
                .orderByDesc(KbDynamicAdvisory::getCreatedAt);
        if (cityName != null && !cityName.isBlank()) {
            wrapper.eq(KbDynamicAdvisory::getCityName, normalizeCity(cityName));
        }
        return advisoryMapper.selectList(wrapper);
    }

    public KbDynamicAdvisory saveAdvisory(KbDynamicAdvisory adv) {
        adv.setCityName(normalizeCity(adv.getCityName()));
        if (adv.getCityId() == null) {
            adv.setCityId(cityMasterService.resolveCityId(adv.getCityName()));
        }
        if (adv.getId() == null) {
            adv.setId(IdGenerator.nextId());
        }
        if (adv.getTargetType() == null || adv.getTargetType().isBlank()) {
            adv.setTargetType("CITY");
        }
        if (adv.getSeverity() == null || adv.getSeverity().isBlank()) {
            adv.setSeverity("MEDIUM");
        }
        if (adv.getScorePenalty() == null) {
            adv.setScorePenalty("HIGH".equalsIgnoreCase(adv.getSeverity()) ? 35 : 20);
        }
        if (adv.getSource() == null || adv.getSource().isBlank()) {
            adv.setSource("ADMIN");
        }
        if (adv.getValidFrom() == null) {
            adv.setValidFrom(LocalDate.now());
        }
        if (adv.getValidUntil() == null) {
            adv.setValidUntil(LocalDate.now().plusDays(90));
        }
        if (adv.getEnabled() == null) {
            adv.setEnabled(true);
        }
        if (adv.getCreatedAt() == null) {
            adv.setCreatedAt(Instant.now());
        }
        advisoryMapper.insert(adv);
        return adv;
    }

    public void deleteAdvisory(Long id) {
        advisoryMapper.deleteById(id);
    }

    private BigDecimal weightedAvg(BigDecimal prev, int n, BigDecimal sample) {
        BigDecimal safePrev = prev != null ? prev : sample;
        return safePrev.multiply(BigDecimal.valueOf(n)).add(sample)
                .divide(BigDecimal.valueOf(n + 1), 2, RoundingMode.HALF_UP);
    }

    private String normalizeCity(String name) {
        if (name == null) return "";
        String t = name.trim();
        return t.endsWith("市") && t.length() > 2 ? t.substring(0, t.length() - 1) : t;
    }
}
