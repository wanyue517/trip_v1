package com.qinglv.trip.planning.fare;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.planning.domain.entity.KbRouteFareCache;
import com.qinglv.trip.planning.mapper.KbRouteFareCacheMapper;
import com.qinglv.trip.planning.routing.TransportMode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 3-Tier On-Demand Route Fare Resolver:
 *   L2 DB Cache (kb_route_fare_cache, zero manual maintenance)
 *   -> L1 Live Commercial FareProvider (auto-persists to L2 on hit)
 *   -> L3 Graceful empty fallback (handled by MultiModalGraphBuilder estimator)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RouteFareService {

    private static final Duration FLIGHT_TTL = Duration.ofHours(4);
    private static final Duration RAIL_TTL = Duration.ofDays(7);

    private final KbRouteFareCacheMapper cacheMapper;
    private final List<FareProvider> providers;

    @Value("${trip.fare.live-enabled:false}")
    private boolean liveEnabled;

    public Optional<FareQuote> resolveFare(String fromCity, String toCity, TransportMode mode, String travelDate) {
        if (fromCity == null || toCity == null || mode == null) {
            return Optional.empty();
        }
        String normalizedDate = (mode == TransportMode.FLIGHT && travelDate != null) ? travelDate.trim() : "";

        // L2: Check non-expired DB cache first
        try {
            KbRouteFareCache cached = cacheMapper.selectOne(new LambdaQueryWrapper<KbRouteFareCache>()
                    .eq(KbRouteFareCache::getFromCityName, fromCity)
                    .eq(KbRouteFareCache::getToCityName, toCity)
                    .eq(KbRouteFareCache::getTransportMode, mode.code())
                    .eq(KbRouteFareCache::getTravelDate, normalizedDate)
                    .gt(KbRouteFareCache::getExpiresAt, Instant.now())
                    .last("LIMIT 1"));
            if (cached != null) {
                return Optional.of(new FareQuote(
                        cached.getFromStation(),
                        cached.getToStation(),
                        cached.getDurationMinutes(),
                        cached.getPriceMin(),
                        cached.getPriceMax(),
                        cached.getSampleServiceNo(),
                        cached.getProvider(),
                        "CACHED_VERIFIED"
                ));
            }
        } catch (Exception ex) {
            log.debug("Fare cache lookup skipped: {}", ex.getMessage());
        }

        // L1: Query matching configured live FareProvider on-demand (only when trip.fare.live-enabled=true)
        if (liveEnabled) {
            for (FareProvider provider : providers) {
                if (provider.supports(mode) && provider.isConfigured()) {
                    Optional<FareQuote> live = provider.queryLiveFare(fromCity, toCity, mode, normalizedDate);
                    if (live.isPresent()) {
                        upsertCache(fromCity, toCity, mode, normalizedDate, live.get());
                        return live;
                    }
                }
            }
        }

        // L2.5: Stale / Previous-Day DB Fallback when live API is unavailable, timed out, or quota-limited
        try {
            KbRouteFareCache stale = cacheMapper.selectOne(new LambdaQueryWrapper<KbRouteFareCache>()
                    .eq(KbRouteFareCache::getFromCityName, fromCity)
                    .eq(KbRouteFareCache::getToCityName, toCity)
                    .eq(KbRouteFareCache::getTransportMode, mode.code())
                    .orderByDesc(KbRouteFareCache::getUpdatedAt)
                    .last("LIMIT 1"));
            if (stale != null) {
                log.info("Using previous cached fare fallback for {}->{} ({}) from {}",
                        fromCity, toCity, mode.code(), stale.getUpdatedAt());
                return Optional.of(new FareQuote(
                        stale.getFromStation(),
                        stale.getToStation(),
                        stale.getDurationMinutes(),
                        stale.getPriceMin(),
                        stale.getPriceMax(),
                        stale.getSampleServiceNo(),
                        stale.getProvider(),
                        "CACHED_FALLBACK"
                ));
            }
        } catch (Exception ex) {
            log.debug("Stale fare cache fallback skipped: {}", ex.getMessage());
        }

        // L3: Return empty so graph builder uses hub-grounded estimator
        return Optional.empty();
    }

    private void upsertCache(String fromCity, String toCity, TransportMode mode, String travelDate, FareQuote quote) {
        try {
            Instant now = Instant.now();
            Instant expiresAt = now.plus(mode == TransportMode.FLIGHT ? FLIGHT_TTL : RAIL_TTL);

            KbRouteFareCache existing = cacheMapper.selectOne(new LambdaQueryWrapper<KbRouteFareCache>()
                    .eq(KbRouteFareCache::getFromCityName, fromCity)
                    .eq(KbRouteFareCache::getToCityName, toCity)
                    .eq(KbRouteFareCache::getTransportMode, mode.code())
                    .eq(KbRouteFareCache::getTravelDate, travelDate)
                    .last("LIMIT 1"));

            if (existing != null) {
                existing.setFromStation(quote.fromStation());
                existing.setToStation(quote.toStation());
                existing.setDurationMinutes(quote.durationMinutes());
                existing.setPriceMin(quote.priceMin());
                existing.setPriceMax(quote.priceMax());
                existing.setSampleServiceNo(quote.sampleServiceNo());
                existing.setProvider(quote.provider());
                existing.setVerification(quote.verification());
                existing.setExpiresAt(expiresAt);
                existing.setUpdatedAt(now);
                cacheMapper.updateById(existing);
            } else {
                KbRouteFareCache row = new KbRouteFareCache();
                row.setId(IdGenerator.nextId());
                row.setFromCityName(fromCity);
                row.setToCityName(toCity);
                row.setTransportMode(mode.code());
                row.setTravelDate(travelDate);
                row.setFromStation(quote.fromStation());
                row.setToStation(quote.toStation());
                row.setDurationMinutes(quote.durationMinutes());
                row.setPriceMin(quote.priceMin());
                row.setPriceMax(quote.priceMax());
                row.setSampleServiceNo(quote.sampleServiceNo());
                row.setProvider(quote.provider());
                row.setVerification(quote.verification());
                row.setExpiresAt(expiresAt);
                row.setUpdatedAt(now);
                cacheMapper.insert(row);
            }
        } catch (Exception ex) {
            log.warn("Failed to persist fare cache {}->{} ({}): {}", fromCity, toCity, mode.code(), ex.getMessage());
        }
    }
}
