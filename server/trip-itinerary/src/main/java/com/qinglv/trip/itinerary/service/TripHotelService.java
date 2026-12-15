package com.qinglv.trip.itinerary.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.itinerary.convert.TripConvert;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.Trip;
import com.qinglv.trip.itinerary.domain.entity.TripCityHotel;
import com.qinglv.trip.itinerary.domain.entity.TripVersion;
import com.qinglv.trip.itinerary.dto.AddTripHotelRequest;
import com.qinglv.trip.itinerary.mapper.CityStopMapper;
import com.qinglv.trip.itinerary.mapper.TripCityHotelMapper;
import com.qinglv.trip.itinerary.mapper.TripMapper;
import com.qinglv.trip.itinerary.mapper.TripVersionMapper;
import com.qinglv.trip.itinerary.vo.TripCityHotelVO;
import com.qinglv.trip.planning.service.CityMasterService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Multi-hotel memory service per city and trip.
 * Supports recording multiple hotels per city, cross-trip recall by owner+city,
 * and automatically defaulting navigation to the most recently added or used hotel.
 */
@Service
@RequiredArgsConstructor
public class TripHotelService {

    private final TripCityHotelMapper hotelMapper;
    private final TripMapper tripMapper;
    private final TripVersionMapper versionMapper;
    private final CityStopMapper cityStopMapper;
    private final CityMasterService cityMasterService;
    private final TripConvert tripConvert;

    public List<TripCityHotelVO> listHotelsForTrip(Long ownerId, Long tripId, String cityName) {
        requireOwnedTrip(ownerId, tripId);
        LambdaQueryWrapper<TripCityHotel> query = new LambdaQueryWrapper<TripCityHotel>()
                .eq(TripCityHotel::getOwnerId, ownerId)
                .and(w -> w.eq(TripCityHotel::getTripId, tripId).or().isNull(TripCityHotel::getTripId));
        if (cityName != null && !cityName.isBlank()) {
            query.eq(TripCityHotel::getCityName, normalizeCity(cityName));
        }
        query.orderByDesc(TripCityHotel::getLastUsedAt);
        return hotelMapper.selectList(query).stream().map(tripConvert::toHotelVO).toList();
    }

    public List<TripCityHotel> findRawHotelsForTrip(Long ownerId, Long tripId) {
        return hotelMapper.selectList(new LambdaQueryWrapper<TripCityHotel>()
                .eq(TripCityHotel::getOwnerId, ownerId)
                .eq(TripCityHotel::getTripId, tripId)
                .orderByDesc(TripCityHotel::getLastUsedAt));
    }

    @Transactional
    public TripCityHotelVO addHotel(Long ownerId, Long tripId, AddTripHotelRequest request) {
        requireOwnedTrip(ownerId, tripId);
        String city = normalizeCity(request.getCityName());
        Instant now = Instant.now();

        // Clear previous default flag for this trip + city if newly added hotel is default (default = true)
        boolean makeDefault = request.getSetDefault() == null || Boolean.TRUE.equals(request.getSetDefault());
        if (makeDefault) {
            clearDefaultForCity(ownerId, tripId, city);
        }

        Long cityId = cityMasterService.resolveCityId(city);
        Long stopId = parseOptionalLong(request.getCityStopId());

        TripCityHotel entity = new TripCityHotel();
        entity.setId(IdGenerator.nextId());
        entity.setOwnerId(ownerId);
        entity.setTripId(tripId);
        entity.setCityStopId(stopId);
        entity.setCityId(cityId);
        entity.setCityName(city);
        entity.setHotelName(request.getHotelName().trim());
        entity.setAddress(request.getAddress() == null ? null : request.getAddress().trim());
        entity.setLatitude(request.getLatitude() == null ? null : BigDecimal.valueOf(request.getLatitude()));
        entity.setLongitude(request.getLongitude() == null ? null : BigDecimal.valueOf(request.getLongitude()));
        entity.setCheckInDate(parseOptionalDate(request.getCheckInDate()));
        entity.setCheckOutDate(parseOptionalDate(request.getCheckOutDate()));
        entity.setIsDefault(makeDefault);
        entity.setLastUsedAt(now);
        entity.setCreatedAt(now);
        hotelMapper.insert(entity);

        if (makeDefault) {
            syncCustomHotelToCityStop(tripId, stopId, city, entity);
        }
        return tripConvert.toHotelVO(entity);
    }

    /**
     * Marks a hotel as used (e.g., user tapped "Navigate to hotel" or selected it as active),
     * updating last_used_at and promoting it to the default hotel for that city.
     */
    @Transactional
    public TripCityHotelVO markHotelUsed(Long ownerId, Long tripId, Long hotelId) {
        requireOwnedTrip(ownerId, tripId);
        TripCityHotel entity = hotelMapper.selectById(hotelId);
        if (entity == null || !entity.getOwnerId().equals(ownerId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "酒店记录不存在");
        }
        clearDefaultForCity(ownerId, tripId, entity.getCityName());
        entity.setTripId(tripId);
        entity.setIsDefault(true);
        entity.setLastUsedAt(Instant.now());
        hotelMapper.updateById(entity);

        syncCustomHotelToCityStop(tripId, entity.getCityStopId(), entity.getCityName(), entity);
        return tripConvert.toHotelVO(entity);
    }

    @Transactional
    public void deleteHotel(Long ownerId, Long tripId, Long hotelId) {
        requireOwnedTrip(ownerId, tripId);
        TripCityHotel entity = hotelMapper.selectById(hotelId);
        if (entity == null || !entity.getOwnerId().equals(ownerId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "酒店记录不存在");
        }
        String city = entity.getCityName();
        hotelMapper.deleteById(hotelId);

        // Promote next most recently used hotel if any remains
        List<TripCityHotel> remaining = hotelMapper.selectList(new LambdaQueryWrapper<TripCityHotel>()
                .eq(TripCityHotel::getOwnerId, ownerId)
                .eq(TripCityHotel::getTripId, tripId)
                .eq(TripCityHotel::getCityName, city)
                .orderByDesc(TripCityHotel::getLastUsedAt));
        if (!remaining.isEmpty()) {
            TripCityHotel nextDefault = remaining.get(0);
            nextDefault.setIsDefault(true);
            hotelMapper.updateById(nextDefault);
            syncCustomHotelToCityStop(tripId, nextDefault.getCityStopId(), city, nextDefault);
        }
    }

    private void clearDefaultForCity(Long ownerId, Long tripId, String city) {
        List<TripCityHotel> existing = hotelMapper.selectList(new LambdaQueryWrapper<TripCityHotel>()
                .eq(TripCityHotel::getOwnerId, ownerId)
                .eq(TripCityHotel::getTripId, tripId)
                .eq(TripCityHotel::getCityName, city)
                .eq(TripCityHotel::getIsDefault, true));
        for (TripCityHotel h : existing) {
            h.setIsDefault(false);
            hotelMapper.updateById(h);
        }
    }

    private void syncCustomHotelToCityStop(Long tripId, Long stopId, String cityName, TripCityHotel hotel) {
        CityStop target = null;
        if (stopId != null) {
            target = cityStopMapper.selectById(stopId);
        }
        if (target == null) {
            Trip trip = tripMapper.selectById(tripId);
            if (trip != null) {
                TripVersion ver = versionMapper.selectOne(new LambdaQueryWrapper<TripVersion>()
                        .eq(TripVersion::getTripId, tripId)
                        .eq(TripVersion::getVersionNo, trip.getCurrentVersion()));
                if (ver != null) {
                    List<CityStop> stops = cityStopMapper.selectList(new LambdaQueryWrapper<CityStop>()
                            .eq(CityStop::getTripVersionId, ver.getId()));
                    for (CityStop s : stops) {
                        if (normalizeCity(s.getDisplayName()).equals(cityName)) {
                            target = s;
                            break;
                        }
                    }
                }
            }
        }
        if (target != null) {
            target.setCustomHotelName(hotel.getHotelName());
            target.setCustomHotelLat(hotel.getLatitude() == null ? null : hotel.getLatitude().doubleValue());
            target.setCustomHotelLng(hotel.getLongitude() == null ? null : hotel.getLongitude().doubleValue());
            cityStopMapper.updateById(target);
        }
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

    private String normalizeCity(String raw) {
        return raw == null ? "" : raw.trim().replace("市", "");
    }

    private Long parseOptionalLong(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private LocalDate parseOptionalDate(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim());
        } catch (Exception ex) {
            return null;
        }
    }
}
