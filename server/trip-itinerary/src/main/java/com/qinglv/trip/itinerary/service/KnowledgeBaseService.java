package com.qinglv.trip.itinerary.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.dto.BatchImportGuideRequest;
import com.qinglv.trip.itinerary.mapper.KbCityGuideEntryMapper;
import com.qinglv.trip.itinerary.vo.KbCityGuideEntryVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class KnowledgeBaseService {

    private final KbCityGuideEntryMapper kbMapper;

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
            entity.setCityCode(item.getCityCode().trim());
            entity.setCityName(item.getCityName().trim());
            entity.setCategory(cat);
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
