package com.qinglv.trip.itinerary.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.dto.BatchImportGuideRequest;
import com.qinglv.trip.itinerary.mapper.KbCityGuideEntryMapper;
import com.qinglv.trip.itinerary.vo.KbCityGuideEntryVO;
import com.qinglv.trip.planning.service.CityMasterService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class KnowledgeBaseService {

    private final KbCityGuideEntryMapper kbMapper;
    private final CityMasterService cityMasterService;

    @Transactional
    public List<KbCityGuideEntryVO> batchImport(BatchImportGuideRequest request) {
        Instant now = Instant.now();
        List<KbCityGuideEntryVO> result = new ArrayList<>();
        int index = 0;
        for (BatchImportGuideRequest.EntryItem item : request.getEntries()) {
            index++;
            String cat = normalizeCategory(item.getCategory());
            KbCityGuideEntry entity = new KbCityGuideEntry();
            entity.setId(IdGenerator.nextId());
            cityMasterService.findByName(item.getCityName().trim()).ifPresent(c -> entity.setCityId(c.getId()));
            entity.setCityCode(item.getCityCode().trim());
            entity.setCityName(item.getCityName().trim());
            entity.setCategory(cat);
            entity.setPoiType("FOOD".equals(cat) ? "FOOD_LANDMARK" : "SCENIC");
            entity.setBestTimeSlot("ANY");
            entity.setBaseScore(BigDecimal.valueOf(96));
            entity.setTitle(item.getTitle().trim());
            entity.setSummary(item.getSummary());
            entity.setPriceRange(item.getPriceRange());
            entity.setTransitConvenience(item.getTransitConvenience());
            entity.setTicketInfo(item.getTicketInfo() != null && !item.getTicketInfo().isBlank()
                    ? item.getTicketInfo().trim() : "票价待核实");
            entity.setOpenHoursStatus(item.getOpenHoursStatus() != null && !item.getOpenHoursStatus().isBlank()
                    ? item.getOpenHoursStatus().trim() : "开放时间待核实");
            entity.setDurationMin(item.getDurationMin() != null && item.getDurationMin() > 0
                    ? item.getDurationMin() : 90);
            entity.setLatitude(item.getLatitude());
            entity.setLongitude(item.getLongitude());
            entity.setRecommended(Boolean.TRUE.equals(item.getRecommended()));
            entity.setSortOrder(item.getSortOrder() != null ? item.getSortOrder() : index * 10);
            entity.setSource("ADMIN_IMPORT");
            entity.setEnabled(true);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            kbMapper.insert(entity);
            result.add(toVO(entity));
        }
        return result;
    }

    public List<KbCityGuideEntryVO> listEntries(String cityCode, String category) {
        LambdaQueryWrapper<KbCityGuideEntry> wrapper = new LambdaQueryWrapper<KbCityGuideEntry>()
                .eq(KbCityGuideEntry::getEnabled, true)
                .orderByAsc(KbCityGuideEntry::getSortOrder);
        if (cityCode != null && !cityCode.isBlank()) {
            wrapper.eq(KbCityGuideEntry::getCityCode, cityCode.trim());
        }
        if (category != null && !category.isBlank()) {
            wrapper.eq(KbCityGuideEntry::getCategory, normalizeCategory(category));
        }
        return kbMapper.selectList(wrapper).stream().map(this::toVO).toList();
    }

    public List<KbCityGuideEntry> findEnabledByCity(String cityCode, String cityName) {
        LambdaQueryWrapper<KbCityGuideEntry> wrapper = new LambdaQueryWrapper<KbCityGuideEntry>()
                .eq(KbCityGuideEntry::getEnabled, true)
                .and(w -> w.eq(KbCityGuideEntry::getCityCode, cityCode)
                        .or()
                        .eq(KbCityGuideEntry::getCityName, cityName))
                .orderByAsc(KbCityGuideEntry::getSortOrder);
        return kbMapper.selectList(wrapper);
    }

    /**
     * Write-through backfill from live MapGateway (Amap) POI fallback into kb_city_guide_entry (source = AMAP_AUTO).
     * Deduplicated by (cityName, title) and anchored to kb_city_profile(id).
     */
    public List<KbCityGuideEntry> backfillFromLivePois(String cityCode, String cityName,
                                                       Double fallbackLat, Double fallbackLng,
                                                       List<PlaceCandidate> livePois) {
        if (livePois == null || livePois.isEmpty() || cityName == null || cityName.isBlank()) {
            return List.of();
        }
        String cleanCity = cityName.trim().replace("市", "");
        Long cityId = cityMasterService.resolveCityId(cleanCity);
        String resolvedCode = cityMasterService.findByName(cleanCity)
                .map(c -> c.getCityCode())
                .orElse(cityCode != null && !cityCode.isBlank() ? cityCode : "CN-AUTO");
        Instant now = Instant.now();
        List<KbCityGuideEntry> result = new ArrayList<>();
        int sort = 10;

        for (PlaceCandidate p : livePois.stream().limit(8).toList()) {
            if (p.getName() == null || p.getName().isBlank()) continue;
            String title = p.getName().trim();
            KbCityGuideEntry existing = kbMapper.selectOne(new LambdaQueryWrapper<KbCityGuideEntry>()
                    .eq(KbCityGuideEntry::getCityName, cleanCity)
                    .eq(KbCityGuideEntry::getTitle, title)
                    .last("LIMIT 1"));
            if (existing != null) {
                result.add(existing);
                continue;
            }
            KbCityGuideEntry e = new KbCityGuideEntry();
            e.setId(IdGenerator.nextId());
            e.setCityId(cityId);
            e.setCityCode(resolvedCode);
            e.setCityName(cleanCity);
            e.setCategory("SPOT");
            e.setPoiType(inferPoiType(title));
            e.setBestTimeSlot("DISTRICT".equals(e.getPoiType()) ? "EVENING" : "ANY");
            e.setBaseScore(BigDecimal.valueOf(62));
            e.setTitle(title);
            e.setSummary(p.getHighlights() != null && !p.getHighlights().isEmpty()
                    ? String.join(" · ", p.getHighlights())
                    : cleanCity + "实景地标");
            e.setTicketInfo("票价以现场或官方渠道为准");
            e.setOpenHoursStatus("建议出行前核实当日开放时间");
            e.setDurationMin(120);
            e.setLatitude(p.getLatitude() != 0.0 ? p.getLatitude() : fallbackLat);
            e.setLongitude(p.getLongitude() != 0.0 ? p.getLongitude() : fallbackLng);
            e.setRecommended(true);
            e.setSortOrder(sort);
            e.setSource("AMAP_AUTO");
            e.setEnabled(true);
            e.setCreatedAt(now);
            e.setUpdatedAt(now);
            sort += 10;
            try {
                kbMapper.insert(e);
            } catch (Exception ignored) {
                // Best-effort write-through
            }
            result.add(e);
        }
        return result;
    }

    private String inferPoiType(String title) {
        if (title.contains("博物") || title.contains("美术馆") || title.contains("纪念馆") || title.contains("科技馆")) return "CULTURE";
        if (title.contains("公园") || title.contains("植物园") || title.contains("湿地") || title.contains("湖")) return "PARK";
        if (title.contains("老街") || title.contains("古镇") || title.contains("步行街") || title.contains("夜市") || title.contains("巷")) return "DISTRICT";
        return "SCENIC";
    }

    @Transactional
    public void deleteEntry(Long entryId) {
        KbCityGuideEntry existing = kbMapper.selectById(entryId);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库条目不存在");
        }
        kbMapper.deleteById(entryId);
    }

    private String normalizeCategory(String raw) {
        String upper = raw == null ? "SPOT" : raw.trim().toUpperCase();
        return switch (upper) {
            case "FOOD", "REST", "HOTEL_ZONE" -> upper;
            default -> "SPOT";
        };
    }

    private KbCityGuideEntryVO toVO(KbCityGuideEntry e) {
        return KbCityGuideEntryVO.builder()
                .entryId(String.valueOf(e.getId()))
                .cityCode(e.getCityCode())
                .cityName(e.getCityName())
                .category(e.getCategory())
                .title(e.getTitle())
                .summary(e.getSummary())
                .priceRange(e.getPriceRange())
                .transitConvenience(e.getTransitConvenience())
                .ticketInfo(e.getTicketInfo())
                .openHoursStatus(e.getOpenHoursStatus())
                .durationMin(e.getDurationMin() == null ? 90 : e.getDurationMin())
                .latitude(e.getLatitude())
                .longitude(e.getLongitude())
                .recommended(Boolean.TRUE.equals(e.getRecommended()))
                .sortOrder(e.getSortOrder() == null ? 100 : e.getSortOrder())
                .source(e.getSource())
                .enabled(Boolean.TRUE.equals(e.getEnabled()))
                .build();
    }
}
