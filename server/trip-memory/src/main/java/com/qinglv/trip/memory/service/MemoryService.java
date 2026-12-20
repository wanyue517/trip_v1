package com.qinglv.trip.memory.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.itinerary.domain.entity.Trip;
import com.qinglv.trip.itinerary.mapper.TripMapper;
import com.qinglv.trip.memory.convert.MemoryConvert;
import com.qinglv.trip.memory.domain.entity.CheckinRecord;
import com.qinglv.trip.memory.domain.entity.TravelPhoto;
import com.qinglv.trip.memory.dto.AutoVisitRequest;
import com.qinglv.trip.memory.dto.CreateCheckinRequest;
import com.qinglv.trip.memory.dto.CreatePhotoRequest;
import com.qinglv.trip.memory.dto.ManualFootprintRequest;
import com.qinglv.trip.memory.mapper.CheckinRecordMapper;
import com.qinglv.trip.memory.mapper.TravelPhotoMapper;
import com.qinglv.trip.memory.vo.CheckinRecordVO;
import com.qinglv.trip.memory.vo.FootprintSummaryVO;
import com.qinglv.trip.memory.vo.TravelPhotoVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class MemoryService {

    private final TripMapper tripMapper;
    private final CheckinRecordMapper checkinMapper;
    private final TravelPhotoMapper photoMapper;
    private final MemoryConvert convert;

    @Transactional
    public CheckinRecordVO createCheckin(Long ownerId, Long tripId, CreateCheckinRequest request) {
        requireOwnedTrip(ownerId, tripId);
        Instant now = Instant.now();
        boolean confirmNow = Boolean.TRUE.equals(request.getConfirmImmediately());

        CheckinRecord record = new CheckinRecord();
        record.setId(IdGenerator.nextId());
        record.setTripId(tripId);
        record.setOwnerId(ownerId);
        record.setNodeKey(request.getNodeKey().trim());
        record.setCityCode(request.getCityCode());
        record.setCityName(request.getCityName().trim());
        record.setPlanItemId(request.getPlanItemId());
        record.setPlaceName(request.getPlaceName().trim());
        record.setStatus(confirmNow ? "CONFIRMED" : "PENDING_CONFIRMATION");
        record.setSource(normalizeSource(request.getSource()));
        record.setLatitude(request.getLatitude());
        record.setLongitude(request.getLongitude());
        record.setAccuracyM(request.getAccuracyM());
        record.setNote(request.getNote());
        record.setArrivedAt(now);
        record.setConfirmedAt(confirmNow ? now : null);
        record.setCreatedAt(now);
        checkinMapper.insert(record);
        return convert.toCheckinVO(record);
    }

    @Transactional
    public CheckinRecordVO recordAutoVisit(Long ownerId, AutoVisitRequest request) {
        int dwell = request.getDwellMinutes() == null ? 0 : request.getDwellMinutes();
        if (dwell < 25) {
            // Ignore short pass-through / transit stops (< 25 min)
            return null;
        }
        String city = request.getCityName() == null ? "" : request.getCityName().trim().replace("市", "");
        if (city.isBlank()) {
            return null;
        }
        Instant now = Instant.now();
        Instant sixHoursAgo = now.minusSeconds(6 * 3600);
        // Deduplicate same city within 6 hours (pending or confirmed)
        CheckinRecord recent = checkinMapper.selectOne(new LambdaQueryWrapper<CheckinRecord>()
                .eq(CheckinRecord::getOwnerId, ownerId)
                .eq(CheckinRecord::getCityName, city)
                .in(CheckinRecord::getStatus, java.util.List.of("PENDING", "CONFIRMED"))
                .ge(CheckinRecord::getCreatedAt, sixHoursAgo)
                .last("LIMIT 1"));
        if (recent != null) {
            if (recent.getDwellMinutes() == null || dwell > recent.getDwellMinutes()) {
                recent.setDwellMinutes(dwell);
                checkinMapper.updateById(recent);
            }
            return convert.toCheckinVO(recent);
        }

        CheckinRecord record = new CheckinRecord();
        record.setId(IdGenerator.nextId());
        record.setTripId(request.getTripId());
        record.setOwnerId(ownerId);
        record.setNodeKey("auto_" + city);
        record.setCityName(city);
        record.setPlaceName(request.getPlaceName() != null && !request.getPlaceName().isBlank()
                ? request.getPlaceName().trim() : city);
        record.setStatus("PENDING");
        record.setSource("AUTO_VISIT");
        record.setDwellMinutes(dwell);
        record.setLatitude(request.getLatitude());
        record.setLongitude(request.getLongitude());
        record.setArrivedAt(now.minusSeconds(dwell * 60L));
        record.setCreatedAt(now);
        checkinMapper.insert(record);
        return convert.toCheckinVO(record);
    }

    @Transactional
    public CheckinRecordVO addManualFootprint(Long ownerId, ManualFootprintRequest request) {
        String city = request.getCityName().trim().replace("市", "");
        Instant now = Instant.now();
        CheckinRecord record = new CheckinRecord();
        record.setId(IdGenerator.nextId());
        record.setOwnerId(ownerId);
        record.setNodeKey("manual_" + city);
        record.setCityName(city);
        record.setPlaceName(request.getPlaceName() != null && !request.getPlaceName().isBlank()
                ? request.getPlaceName().trim() : city);
        record.setStatus("CONFIRMED");
        record.setSource("MANUAL_ADD");
        record.setDwellMinutes(0);
        record.setLatitude(request.getLatitude());
        record.setLongitude(request.getLongitude());
        record.setNote(request.getNote());
        record.setArrivedAt(now);
        record.setConfirmedAt(now);
        record.setCreatedAt(now);
        checkinMapper.insert(record);
        return convert.toCheckinVO(record);
    }

    @Transactional
    public CheckinRecordVO confirmCheckin(Long ownerId, Long checkinId) {
        CheckinRecord record = requireOwnedCheckin(ownerId, checkinId);
        record.setStatus("CONFIRMED");
        record.setConfirmedAt(Instant.now());
        checkinMapper.updateById(record);
        return convert.toCheckinVO(record);
    }

    @Transactional
    public CheckinRecordVO revokeCheckin(Long ownerId, Long checkinId) {
        CheckinRecord record = requireOwnedCheckin(ownerId, checkinId);
        record.setStatus("REVOKED");
        checkinMapper.updateById(record);
        return convert.toCheckinVO(record);
    }

    public List<CheckinRecordVO> listTripCheckins(Long ownerId, Long tripId) {
        requireOwnedTrip(ownerId, tripId);
        return checkinMapper.selectList(new LambdaQueryWrapper<CheckinRecord>()
                        .eq(CheckinRecord::getTripId, tripId)
                        .eq(CheckinRecord::getOwnerId, ownerId)
                        .orderByDesc(CheckinRecord::getCreatedAt))
                .stream()
                .map(convert::toCheckinVO)
                .toList();
    }

    @Transactional
    public TravelPhotoVO addPhoto(Long ownerId, Long tripId, CreatePhotoRequest request) {
        requireOwnedTrip(ownerId, tripId);
        Instant now = Instant.now();
        TravelPhoto photo = new TravelPhoto();
        photo.setId(IdGenerator.nextId());
        photo.setTripId(tripId);
        photo.setOwnerId(ownerId);
        photo.setCheckinId(request.getCheckinId());
        photo.setCityName(request.getCityName().trim());
        photo.setFileUrl(request.getFileUrl().trim());
        photo.setThumbnailUrl(request.getThumbnailUrl());
        photo.setCaption(request.getCaption());
        photo.setTakenAt(now);
        photo.setLatitude(request.getLatitude());
        photo.setLongitude(request.getLongitude());
        photo.setCreatedAt(now);
        photoMapper.insert(photo);
        return convert.toPhotoVO(photo);
    }

    public List<TravelPhotoVO> listTripPhotos(Long ownerId, Long tripId) {
        requireOwnedTrip(ownerId, tripId);
        return photoMapper.selectList(new LambdaQueryWrapper<TravelPhoto>()
                        .eq(TravelPhoto::getTripId, tripId)
                        .eq(TravelPhoto::getOwnerId, ownerId)
                        .orderByDesc(TravelPhoto::getCreatedAt))
                .stream()
                .map(convert::toPhotoVO)
                .toList();
    }

    /**
     * Strictly aggregates ONLY CONFIRMED check-in records (never PENDING or REVOKED).
     */
    public FootprintSummaryVO getFootprints(Long ownerId) {
        List<CheckinRecord> confirmed = checkinMapper.selectList(new LambdaQueryWrapper<CheckinRecord>()
                .eq(CheckinRecord::getOwnerId, ownerId)
                .eq(CheckinRecord::getStatus, "CONFIRMED")
                .orderByDesc(CheckinRecord::getConfirmedAt));

        List<TravelPhoto> photos = photoMapper.selectList(new LambdaQueryWrapper<TravelPhoto>()
                .eq(TravelPhoto::getOwnerId, ownerId)
                .orderByDesc(TravelPhoto::getCreatedAt));

        Map<String, List<CheckinRecord>> byCity = new LinkedHashMap<>();
        for (CheckinRecord r : confirmed) {
            byCity.computeIfAbsent(r.getCityName(), k -> new ArrayList<>()).add(r);
        }

        List<FootprintSummaryVO.FootprintCityVO> cities = byCity.entrySet().stream().map(entry -> {
            CheckinRecord latest = entry.getValue().get(0);
            return FootprintSummaryVO.FootprintCityVO.builder()
                    .cityCode(latest.getCityCode())
                    .cityName(entry.getKey())
                    .checkinCount(entry.getValue().size())
                    .latitude(latest.getLatitude())
                    .longitude(latest.getLongitude())
                    .lastVisitedAt(latest.getConfirmedAt() != null ? latest.getConfirmedAt() : latest.getArrivedAt())
                    .build();
        }).toList();

        return FootprintSummaryVO.builder()
                .visitedCityCount(cities.size())
                .confirmedCheckinCount(confirmed.size())
                .photoCount(photos.size())
                .cities(cities)
                .recentCheckins(confirmed.stream().limit(20).map(convert::toCheckinVO).toList())
                .recentPhotos(photos.stream().limit(20).map(convert::toPhotoVO).toList())
                .build();
    }

    private Trip requireOwnedTrip(Long ownerId, Long tripId) {
        Trip trip = tripMapper.selectById(tripId);
        if (trip == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "行程不存在");
        }
        if (!trip.getOwnerId().equals(ownerId)) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return trip;
    }

    private CheckinRecord requireOwnedCheckin(Long ownerId, Long checkinId) {
        CheckinRecord record = checkinMapper.selectById(checkinId);
        if (record == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "打卡记录不存在");
        }
        if (!record.getOwnerId().equals(ownerId)) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return record;
    }

    private String normalizeSource(String raw) {
        return "FOREGROUND_GPS".equalsIgnoreCase(raw) ? "FOREGROUND_GPS" : "MANUAL";
    }
}
