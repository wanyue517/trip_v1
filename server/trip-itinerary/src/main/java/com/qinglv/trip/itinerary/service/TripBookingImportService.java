package com.qinglv.trip.itinerary.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.TransportLeg;
import com.qinglv.trip.itinerary.domain.entity.Trip;
import com.qinglv.trip.itinerary.domain.entity.TripVersion;
import com.qinglv.trip.itinerary.mapper.CityStopMapper;
import com.qinglv.trip.itinerary.mapper.TransportLegMapper;
import com.qinglv.trip.itinerary.mapper.TripMapper;
import com.qinglv.trip.itinerary.mapper.TripVersionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Batch Booking Screenshot OCR Parser, Per-Card Fine-Grained Validator & Trip Re-Planner.
 * - Accepts mixed train tickets, flight tickets, and hotel confirmations in one batch.
 * - Auto-classifies & aligns each item to the exact TransportLeg or CityStop / Day range.
 * - Produces per-card MATCHED / WARNING / INVALID diagnostics (never lumping errors together).
 * - On confirmation, updates transport_leg & city_stop and automatically re-plans affected city itineraries.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TripBookingImportService {

    private static final Pattern RAIL_NO = Pattern.compile("\\b([GDCZTKY]\\d{1,4})\\b");
    private static final Pattern FLIGHT_NO = Pattern.compile("\\b((?:CA|MU|CZ|HU|ZH|MF|3U|SC|HO|9C|GS|FM|KN|EU|GJ|TV|PN|BK|JD|NS|OQ|KY|DZ|DR|QW|8L|G5|UQ|RY|Y8)\\d{3,4})\\b");
    private static final Pattern ISO_DATE = Pattern.compile("(20\\d{2})[-/.年](\\d{1,2})[-/.月](\\d{1,2})日?");
    private static final Pattern CN_MD_DATE = Pattern.compile("(\\d{1,2})月(\\d{1,2})日");
    private static final Pattern CLOCK_TIME = Pattern.compile("\\b([01]\\d|2[0-3]):([0-5]\\d)\\b");
    private static final Pattern STATION_NAME = Pattern.compile("([\\u4e00-\\u9fa5]{2,6}(?:东|西|南|北)?站)");
    private static final Pattern AIRPORT_NAME = Pattern.compile("([\\u4e00-\\u9fa5]{2,8}(?:国际)?机场)");
    private static final Pattern HOTEL_NAME = Pattern.compile("([\\u4e00-\\u9fa5A-Za-z0-9·()（）]{3,28}(?:酒店|宾馆|民宿|客栈|饭店|度假村|公寓|青旅|山庄))");
    private static final Pattern PRICE_PATTERN = Pattern.compile("(?:¥|￥|RMB|票价|实付|实付款|总价|合计|应付)[:：\\s]*(\\d{2,5}(?:\\.\\d{1,2})?)|(\\d{2,5}(?:\\.\\d{1,2})?)\\s*元");

    private final TripMapper tripMapper;
    private final TripVersionMapper versionMapper;
    private final CityStopMapper cityStopMapper;
    private final TransportLegMapper transportLegMapper;
    private final CityPlanService cityPlanService;
    private final MapGateway mapGateway;
    private final ModelGateway modelGateway;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public record BatchItemInput(int imageIndex, String ocrText) {
    }

    public record ParsedBookingCard(
            int imageIndex,
            String kind,              // RAIL_TICKET, FLIGHT_TICKET, HOTEL_BOOKING, UNKNOWN
            String status,            // MATCHED, WARNING, INVALID
            boolean importable,
            String title,
            String summary,
            String message,           // Specific per-card validation / warning / invalid reason
            String matchedLegKey,
            String matchedNodeKey,
            String matchedCityName,
            String serviceNo,
            String fromStation,
            String toStation,
            String travelDate,
            String departureTime,
            String arrivalTime,
            String hotelName,
            Double hotelLat,
            Double hotelLng,
            String checkInDate,
            String checkOutDate,
            List<Integer> coveredDays,
            BigDecimal extractedPrice
    ) {
    }

    public Map<String, Object> parseBatch(Long ownerId, Long tripId, List<BatchItemInput> inputs) {
        Trip trip = requireOwnedTrip(ownerId, tripId);
        TripVersion version = requireCurrentVersion(trip);
        List<CityStop> stops = cityStopMapper.selectList(new LambdaQueryWrapper<CityStop>()
                .eq(CityStop::getTripVersionId, version.getId())
                .orderByAsc(CityStop::getSeq));
        List<TransportLeg> legs = transportLegMapper.selectList(new LambdaQueryWrapper<TransportLeg>()
                .eq(TransportLeg::getTripVersionId, version.getId()));

        LocalDate tripStart = trip.getStartDate() != null ? trip.getStartDate() : LocalDate.now();
        int totalDays = trip.getTotalDays() != null && trip.getTotalDays() > 0 ? trip.getTotalDays() : 5;
        LocalDate tripEnd = trip.getEndDate() != null ? trip.getEndDate() : tripStart.plusDays(Math.max(0, totalDays - 1));

        // Build per-stop date windows
        Map<String, LocalDate[]> stopDateWindows = computeStopDateWindows(stops, tripStart);
        List<ParsedBookingCard> cards = new ArrayList<>();
        Set<Integer> claimedHotelDays = new HashSet<>();
        Set<String> claimedLegs = new HashSet<>();

        int seqFallback = 0;
        for (BatchItemInput input : inputs) {
            int idx = input.imageIndex() > 0 ? input.imageIndex() : (++seqFallback);
            String text = input.ocrText() == null ? "" : input.ocrText().trim();
            if (text.length() < 6) {
                cards.add(invalidCard(idx, "UNKNOWN", "未识别内容",
                        "第 " + idx + " 张：图片文字过少，未能识别出有效车票或酒店订单"));
                continue;
            }
            ParsedBookingCard card = classifyExtractAndValidate(
                    idx, text, stops, legs, stopDateWindows, tripStart, tripEnd, claimedHotelDays, claimedLegs);
            cards.add(card);
        }

        // Build intuitive timeline alignment preview (intercity legs + D1..DN hotel slots)
        List<Map<String, Object>> legTimeline = buildLegTimelinePreview(legs, cards);
        List<Map<String, Object>> dayTimeline = buildDayTimelinePreview(stops, stopDateWindows, totalDays, tripStart, cards);

        long matchedCount = cards.stream().filter(ParsedBookingCard::importable).count();
        long invalidCount = cards.stream().filter(c -> !c.importable()).count();

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("tripId", trip.getId().toString());
        resp.put("tripTitle", trip.getTitle());
        resp.put("startDate", tripStart.toString());
        resp.put("endDate", tripEnd.toString());
        resp.put("matchedCount", matchedCount);
        resp.put("invalidCount", invalidCount);
        resp.put("cards", cards);
        resp.put("legTimeline", legTimeline);
        resp.put("dayTimeline", dayTimeline);
        return resp;
    }

    @Transactional
    public Map<String, Object> confirmImport(Long ownerId, Long tripId, List<ParsedBookingCard> confirmedCards) {
        Trip trip = requireOwnedTrip(ownerId, tripId);
        TripVersion version = requireCurrentVersion(trip);
        List<CityStop> stops = cityStopMapper.selectList(new LambdaQueryWrapper<CityStop>()
                .eq(CityStop::getTripVersionId, version.getId())
                .orderByAsc(CityStop::getSeq));
        List<TransportLeg> legs = transportLegMapper.selectList(new LambdaQueryWrapper<TransportLeg>()
                .eq(TransportLeg::getTripVersionId, version.getId()));

        Map<String, TransportLeg> legByKey = new HashMap<>();
        for (TransportLeg l : legs) legByKey.put(l.getLegKey(), l);
        Map<String, CityStop> stopByKey = new HashMap<>();
        for (CityStop s : stops) stopByKey.put(s.getNodeKey(), s);

        Set<String> affectedNodeKeys = new HashSet<>();
        int updatedLegs = 0;
        int updatedHotels = 0;

        for (ParsedBookingCard card : confirmedCards) {
            if (!card.importable() || "INVALID".equalsIgnoreCase(card.status())) {
                continue;
            }
            if (("RAIL_TICKET".equals(card.kind()) || "FLIGHT_TICKET".equals(card.kind()))
                    && card.matchedLegKey() != null) {
                TransportLeg leg = legByKey.get(card.matchedLegKey());
                if (leg != null) {
                    if (card.serviceNo() != null && !card.serviceNo().isBlank()) leg.setActualCarrierNo(card.serviceNo());
                    if (card.fromStation() != null && !card.fromStation().isBlank()) leg.setFromStation(card.fromStation());
                    if (card.toStation() != null && !card.toStation().isBlank()) leg.setToStation(card.toStation());
                    if (card.departureTime() != null && !card.departureTime().isBlank()) leg.setDepartureTime(card.departureTime());
                    if (card.arrivalTime() != null && !card.arrivalTime().isBlank()) leg.setArrivalTime(card.arrivalTime());
                    leg.setVerification("USER_BOOKING_VERIFIED");
                    transportLegMapper.updateById(leg);
                    recordAnonymizedTicketSample(card, leg);
                    updatedLegs++;
                    if (leg.getFromNodeKey() != null) affectedNodeKeys.add(leg.getFromNodeKey());
                    if (leg.getToNodeKey() != null) affectedNodeKeys.add(leg.getToNodeKey());
                }
            } else if ("HOTEL_BOOKING".equals(card.kind()) && card.matchedNodeKey() != null) {
                CityStop stop = stopByKey.get(card.matchedNodeKey());
                if (stop != null && card.hotelName() != null && !card.hotelName().isBlank()) {
                    stop.setCustomHotelName(card.hotelName());
                    if (card.hotelLat() != null && card.hotelLng() != null) {
                        stop.setCustomHotelLat(card.hotelLat());
                        stop.setCustomHotelLng(card.hotelLng());
                    }
                    cityStopMapper.updateById(stop);
                    recordAnonymizedHotelSample(card, stop);
                    updatedHotels++;
                    affectedNodeKeys.add(stop.getNodeKey());
                }
            }
        }

        // Automatically regenerate day-by-day itineraries for every affected VISIT stop!
        int replannedStops = 0;
        for (String nodeKey : affectedNodeKeys) {
            CityStop stop = stopByKey.get(nodeKey);
            if (stop != null && "VISIT".equalsIgnoreCase(stop.getRole())) {
                try {
                    cityPlanService.generateCityGuide(ownerId, tripId, nodeKey, "MODERATE");
                    replannedStops++;
                } catch (Exception ex) {
                    log.warn("Auto-replan skipped for stop {}: {}", nodeKey, ex.getMessage());
                }
            }
        }

        return Map.of(
                "tripId", trip.getId().toString(),
                "updatedLegs", updatedLegs,
                "updatedHotels", updatedHotels,
                "replannedStops", replannedStops
        );
    }

    private ParsedBookingCard classifyExtractAndValidate(int idx,
                                                         String text,
                                                         List<CityStop> stops,
                                                         List<TransportLeg> legs,
                                                         Map<String, LocalDate[]> stopWindows,
                                                         LocalDate tripStart,
                                                         LocalDate tripEnd,
                                                         Set<Integer> claimedHotelDays,
                                                         Set<String> claimedLegs) {
        String upper = text.toUpperCase();
        Matcher flightM = FLIGHT_NO.matcher(upper);
        Matcher railM = RAIL_NO.matcher(upper);
        boolean looksFlight = flightM.find() || text.contains("航班") || text.contains("登机") || text.contains("航站楼") || text.contains("机场");
        boolean looksRail = !looksFlight && (railM.find() || text.contains("12306") || text.contains("检票口") || text.contains("二等座") || text.contains("硬卧") || text.contains("高铁"));
        boolean looksHotel = !looksFlight && !looksRail && (text.contains("入住") || text.contains("离店") || text.contains("退房")
                || HOTEL_NAME.matcher(text).find());

        if (looksRail || looksFlight) {
            String kind = looksFlight ? "FLIGHT_TICKET" : "RAIL_TICKET";
            String serviceNo = looksFlight ? extractFirst(FLIGHT_NO, upper) : extractFirst(RAIL_NO, upper);
            List<LocalDate> dates = extractDates(text, tripStart.getYear());
            LocalDate travelDate = dates.isEmpty() ? null : dates.get(0);
            List<String> times = extractClocks(text);
            String depTime = times.size() >= 1 ? times.get(0) : null;
            String arrTime = times.size() >= 2 ? times.get(1) : null;

            List<String> stations = looksFlight ? extractAll(AIRPORT_NAME, text) : extractAll(STATION_NAME, text);
            String fromStation = stations.size() >= 1 ? stations.get(0) : null;
            String toStation = stations.size() >= 2 ? stations.get(1) : null;

            // Match against trip's TransportLegs by city names present in OCR text or station names
            TransportLeg matchedLeg = findMatchingLeg(text, fromStation, toStation, legs);
            if (matchedLeg == null) {
                String label = (serviceNo != null ? serviceNo + " " : "") + (fromStation != null && toStation != null ? fromStation + "→" + toStation : "交通票据");
                return invalidCard(idx, kind, label,
                        "第 " + idx + " 张：车次/航班起终点不在本次行程路段内，无法录入");
            }
            if (travelDate != null && (travelDate.isBefore(tripStart.minusDays(1)) || travelDate.isAfter(tripEnd.plusDays(1)))) {
                return invalidCard(idx, kind, (serviceNo != null ? serviceNo : matchedLeg.getFromName() + "→" + matchedLeg.getToName()),
                        "第 " + idx + " 张：出行日期 " + travelDate + " 超出行程范围（" + tripStart + " 至 " + tripEnd + "），不可录入");
            }
            if (!claimedLegs.add(matchedLeg.getLegKey())) {
                return invalidCard(idx, kind, (serviceNo != null ? serviceNo : matchedLeg.getFromName() + "→" + matchedLeg.getToName()),
                        "第 " + idx + " 张：与已上传的 " + matchedLeg.getFromName() + "→" + matchedLeg.getToName() + " 车票重复冲突");
            }

            String effectiveFrom = fromStation != null ? fromStation : matchedLeg.getFromStation();
            String effectiveTo = toStation != null ? toStation : matchedLeg.getToStation();
            boolean stationAdjusted = (fromStation != null && matchedLeg.getFromStation() != null && !fromStation.equals(matchedLeg.getFromStation()))
                    || (toStation != null && matchedLeg.getToStation() != null && !toStation.equals(matchedLeg.getToStation()));

            String status = stationAdjusted ? "WARNING" : "MATCHED";
            String msg = stationAdjusted
                    ? "已匹配 " + matchedLeg.getFromName() + "→" + matchedLeg.getToName() + "（站点将自动更新为 " + effectiveFrom + " → " + effectiveTo + "）"
                    : "已自动对号入座：" + matchedLeg.getFromName() + " → " + matchedLeg.getToName();
            String title = (serviceNo != null ? serviceNo + " · " : "") + effectiveFrom + " → " + effectiveTo;
            String summary = (travelDate != null ? travelDate + " " : "") + (depTime != null ? depTime : "") + (arrTime != null ? "–" + arrTime : "");

            BigDecimal ticketPrice = extractPrice(text, 30, 6000);
            return new ParsedBookingCard(
                    idx, kind, status, true, title, summary.trim(), msg,
                    matchedLeg.getLegKey(), matchedLeg.getToNodeKey(), matchedLeg.getToName(),
                    serviceNo, effectiveFrom, effectiveTo,
                    travelDate != null ? travelDate.toString() : null, depTime, arrTime,
                    null, null, null, null, null, List.of(), ticketPrice
            );
        }

        if (looksHotel) {
            String hotelName = extractFirst(HOTEL_NAME, text);
            if (hotelName == null || hotelName.isBlank()) {
                hotelName = tryLlmExtractHotelName(text);
            }
            if (hotelName == null || hotelName.isBlank()) {
                return invalidCard(idx, "HOTEL_BOOKING", "未识别酒店名",
                        "第 " + idx + " 张：识别为酒店订单但未能读取酒店名称，请重新截图上传");
            }

            List<LocalDate> dates = extractDates(text, tripStart.getYear());
            LocalDate checkIn = dates.size() >= 1 ? dates.get(0) : null;
            LocalDate checkOut = dates.size() >= 2 ? dates.get(1) : (checkIn != null ? checkIn.plusDays(1) : null);

            if (checkIn != null && (checkIn.isBefore(tripStart.minusDays(1)) || checkIn.isAfter(tripEnd))) {
                return invalidCard(idx, "HOTEL_BOOKING", hotelName,
                        "第 " + idx + " 张：入住日期 " + checkIn + " 不在行程日期（" + tripStart + " 至 " + tripEnd + "）内，不可录入");
            }

            // Match hotel to one of the trip's VISIT stops (by text mention OR MapGateway POI grounding)
            CityStop matchedStop = matchHotelStop(text, hotelName, stops);
            Double hotelLat = null;
            Double hotelLng = null;
            if (matchedStop != null) {
                hotelLat = matchedStop.getLatitude();
                hotelLng = matchedStop.getLongitude();
                List<PlaceCandidate> poiHits = mapGateway.searchPlaces(hotelName);
                if (!poiHits.isEmpty() && poiHits.get(0).getLatitude() != 0.0) {
                    hotelLat = poiHits.get(0).getLatitude();
                    hotelLng = poiHits.get(0).getLongitude();
                }
            } else {
                // Check if hotel explicitly mentions another city outside this trip
                return invalidCard(idx, "HOTEL_BOOKING", hotelName,
                        "第 " + idx + " 张：酒店「" + hotelName + "」不在本次行程停靠城市范围内，不可录入");
            }

            // Determine covered days D1..DN
            List<Integer> coveredDays = new ArrayList<>();
            if (checkIn != null && checkOut != null && checkOut.isAfter(checkIn)) {
                long nights = Math.min(10, ChronoUnit.DAYS.between(checkIn, checkOut));
                for (int n = 0; n < nights; n++) {
                    int dayNum = (int) ChronoUnit.DAYS.between(tripStart, checkIn.plusDays(n)) + 1;
                    if (dayNum >= 1 && dayNum <= 30) coveredDays.add(dayNum);
                }
            } else {
                LocalDate[] win = stopWindows.get(matchedStop.getNodeKey());
                if (win != null) {
                    int startD = (int) ChronoUnit.DAYS.between(tripStart, win[0]) + 1;
                    int nights = Math.max(1, matchedStop.getStayNights() != null ? matchedStop.getStayNights() : 1);
                    for (int n = 0; n < nights; n++) coveredDays.add(startD + n);
                }
            }

            // Per-card duplicate night check
            for (Integer d : coveredDays) {
                if (claimedHotelDays.contains(d)) {
                    return invalidCard(idx, "HOTEL_BOOKING", hotelName,
                            "第 " + idx + " 张：酒店「" + hotelName + "」在 D" + d + " 晚与另一张已上传酒店冲突，请保留一张");
                }
            }
            claimedHotelDays.addAll(coveredDays);

            int expectedNights = Math.max(1, matchedStop.getStayNights() != null ? matchedStop.getStayNights() : 1);
            boolean partialCoverage = !coveredDays.isEmpty() && coveredDays.size() < expectedNights;
            String status = partialCoverage ? "WARNING" : "MATCHED";
            String msg = partialCoverage
                    ? "已匹配 " + matchedStop.getDisplayName() + "（仅覆盖 " + coveredDays.size() + " 晚，其余晚数将沿用推荐）"
                    : "已自动对号入座：" + matchedStop.getDisplayName() + "（D" + String.join("/D", coveredDays.stream().map(String::valueOf).toList()) + " 晚）";
            String summary = (checkIn != null ? checkIn.toString() : "") + (checkOut != null ? " 至 " + checkOut : "");

            BigDecimal rawHotelTotal = extractPrice(text, 50, 20000);
            BigDecimal hotelNightPrice = null;
            if (rawHotelTotal != null) {
                int nights = Math.max(1, coveredDays.size());
                BigDecimal perNight = rawHotelTotal.divide(BigDecimal.valueOf(nights), 0, RoundingMode.HALF_UP);
                if (perNight.compareTo(BigDecimal.valueOf(50)) >= 0 && perNight.compareTo(BigDecimal.valueOf(3000)) <= 0) {
                    hotelNightPrice = perNight;
                }
            }
            return new ParsedBookingCard(
                    idx, "HOTEL_BOOKING", status, true, hotelName, summary.trim(), msg,
                    null, matchedStop.getNodeKey(), matchedStop.getDisplayName(),
                    null, null, null, null, null, null,
                    hotelName, hotelLat, hotelLng,
                    checkIn != null ? checkIn.toString() : null,
                    checkOut != null ? checkOut.toString() : null,
                    coveredDays, hotelNightPrice
            );
        }

        return invalidCard(idx, "UNKNOWN", "未识别票据",
                "第 " + idx + " 张：未识别出有效的火车票、机票或酒店订单信息，不可录入");
    }

    private TransportLeg findMatchingLeg(String text, String fromStation, String toStation, List<TransportLeg> legs) {
        for (TransportLeg leg : legs) {
            String fromCore = stripBracketParent(leg.getFromName());
            String toCore = stripBracketParent(leg.getToName());
            boolean hasFrom = (fromStation != null && fromStation.contains(fromCore)) || text.contains(fromCore);
            boolean hasTo = (toStation != null && toStation.contains(toCore)) || text.contains(toCore);
            if (hasFrom && hasTo) {
                return leg;
            }
        }
        return null;
    }

    private CityStop matchHotelStop(String text, String hotelName, List<CityStop> stops) {
        for (CityStop stop : stops) {
            if (!"VISIT".equalsIgnoreCase(stop.getRole())) continue;
            String display = stop.getDisplayName() != null ? stop.getDisplayName() : "";
            String parent = stop.resolvedParentCity();
            if ((!parent.isBlank() && (text.contains(parent) || hotelName.contains(parent)))
                    || (!display.isBlank() && (text.contains(display) || hotelName.contains(display)))) {
                return stop;
            }
        }
        return null;
    }

    private Map<String, LocalDate[]> computeStopDateWindows(List<CityStop> stops, LocalDate tripStart) {
        Map<String, LocalDate[]> map = new LinkedHashMap<>();
        LocalDate cursor = tripStart;
        for (CityStop s : stops) {
            if (!"VISIT".equalsIgnoreCase(s.getRole())) continue;
            int nights = Math.max(1, s.getStayNights() != null ? s.getStayNights() : 1);
            map.put(s.getNodeKey(), new LocalDate[]{cursor, cursor.plusDays(nights)});
            cursor = cursor.plusDays(nights);
        }
        return map;
    }

    private List<Map<String, Object>> buildLegTimelinePreview(List<TransportLeg> legs, List<ParsedBookingCard> cards) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (TransportLeg leg : legs) {
            ParsedBookingCard hit = cards.stream()
                    .filter(c -> c.importable() && leg.getLegKey().equals(c.matchedLegKey()))
                    .findFirst().orElse(null);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("legKey", leg.getLegKey());
            row.put("fromName", leg.getFromName());
            row.put("toName", leg.getToName());
            row.put("mode", leg.getMode());
            row.put("imported", hit != null);
            row.put("carrierNo", hit != null && hit.serviceNo() != null ? hit.serviceNo() : leg.getActualCarrierNo());
            row.put("fromStation", hit != null && hit.fromStation() != null ? hit.fromStation() : leg.getFromStation());
            row.put("toStation", hit != null && hit.toStation() != null ? hit.toStation() : leg.getToStation());
            row.put("timeRange", hit != null && hit.departureTime() != null
                    ? hit.departureTime() + (hit.arrivalTime() != null ? " → " + hit.arrivalTime() : "")
                    : "沿用推荐");
            out.add(row);
        }
        return out;
    }

    private List<Map<String, Object>> buildDayTimelinePreview(List<CityStop> stops,
                                                              Map<String, LocalDate[]> windows,
                                                              int totalDays,
                                                              LocalDate tripStart,
                                                              List<ParsedBookingCard> cards) {
        List<Map<String, Object>> out = new ArrayList<>();
        int nights = Math.max(1, totalDays - 1);
        for (int d = 1; d <= nights; d++) {
            LocalDate date = tripStart.plusDays(d - 1L);
            CityStop stopForDay = null;
            for (CityStop s : stops) {
                LocalDate[] win = windows.get(s.getNodeKey());
                if (win != null && !date.isBefore(win[0]) && date.isBefore(win[1])) {
                    stopForDay = s;
                    break;
                }
            }
            int dayNum = d;
            ParsedBookingCard hotelHit = cards.stream()
                    .filter(c -> c.importable() && "HOTEL_BOOKING".equals(c.kind()) && c.coveredDays().contains(dayNum))
                    .findFirst().orElse(null);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("dayIndex", d);
            row.put("date", date.toString());
            row.put("cityName", stopForDay != null ? stopForDay.getDisplayName() : "");
            row.put("imported", hotelHit != null);
            row.put("hotelName", hotelHit != null ? hotelHit.hotelName()
                    : (stopForDay != null && stopForDay.getCustomHotelName() != null ? stopForDay.getCustomHotelName() : "沿用推荐住宿"));
            out.add(row);
        }
        return out;
    }

    private ParsedBookingCard invalidCard(int idx, String kind, String title, String reason) {
        return new ParsedBookingCard(
                idx, kind, "INVALID", false, title, "", reason,
                null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, List.of(), null
        );
    }

    private BigDecimal extractPrice(String text, double minValid, double maxValid) {
        if (text == null || text.isBlank()) return null;
        Matcher m = PRICE_PATTERN.matcher(text);
        while (m.find()) {
            String raw = m.group(1) != null ? m.group(1) : m.group(2);
            if (raw == null) continue;
            try {
                double val = Double.parseDouble(raw);
                if (val >= minValid && val <= maxValid) {
                    return BigDecimal.valueOf(val).setScale(2, RoundingMode.HALF_UP);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private void recordAnonymizedTicketSample(ParsedBookingCard card, TransportLeg leg) {
        if (card.extractedPrice() == null) return;
        try {
            LocalDate dt = parseDateSafe(card.travelDate());
            int month = dt != null ? dt.getMonthValue() : LocalDate.now().getMonthValue();
            int weekend = (dt != null && (dt.getDayOfWeek() == DayOfWeek.FRIDAY || dt.getDayOfWeek() == DayOfWeek.SATURDAY || dt.getDayOfWeek() == DayOfWeek.SUNDAY)) ? 1 : 0;
            String fromCity = stripBracketParent(leg.getFromName());
            String toCity = stripBracketParent(leg.getToName());
            jdbcTemplate.update("""
                    INSERT INTO kb_crowd_price_sample
                      (id, sample_type, from_city, to_city, travel_month, is_weekend_or_holiday, unit_price_cny, service_hint, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                    """,
                    com.qinglv.trip.common.util.IdGenerator.nextId(),
                    card.kind(),
                    fromCity,
                    toCity,
                    month,
                    weekend,
                    card.extractedPrice(),
                    card.serviceNo());
        } catch (Exception ex) {
            log.debug("Anonymized ticket price sample skipped: {}", ex.getMessage());
        }
    }

    private void recordAnonymizedHotelSample(ParsedBookingCard card, CityStop stop) {
        if (card.extractedPrice() == null) return;
        try {
            String cityName = stop.resolvedParentCity();
            if (cityName == null || cityName.isBlank()) cityName = stripBracketParent(stop.getDisplayName());
            List<Map<String, Object>> cities = jdbcTemplate.queryForList(
                    "SELECT id, city_name FROM kb_city_profile WHERE city_name = ? LIMIT 1", cityName);
            Long cityId = cities.isEmpty() ? null : ((Number) cities.get(0).get("id")).longValue();
            LocalDate dt = parseDateSafe(card.checkInDate());
            int month = dt != null ? dt.getMonthValue() : LocalDate.now().getMonthValue();
            int weekend = (dt != null && (dt.getDayOfWeek() == DayOfWeek.FRIDAY || dt.getDayOfWeek() == DayOfWeek.SATURDAY)) ? 1 : 0;

            jdbcTemplate.update("""
                    INSERT INTO kb_crowd_price_sample
                      (id, sample_type, city_id, city_name, travel_month, is_weekend_or_holiday, unit_price_cny, created_at)
                    VALUES (?, 'HOTEL_NIGHT', ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                    """,
                    com.qinglv.trip.common.util.IdGenerator.nextId(),
                    cityId, cityName, month, weekend, card.extractedPrice());

            // Recalibrate city hotel_min / hotel_max once >= 3 real user samples exist
            if (cityId != null) {
                List<BigDecimal> prices = jdbcTemplate.queryForList("""
                        SELECT unit_price_cny FROM kb_crowd_price_sample
                        WHERE city_id = ? AND sample_type = 'HOTEL_NIGHT'
                        ORDER BY unit_price_cny ASC
                        """, BigDecimal.class, cityId);
                if (prices.size() >= 3) {
                    BigDecimal p25 = prices.get((int) Math.floor((prices.size() - 1) * 0.25)).setScale(0, RoundingMode.HALF_UP);
                    BigDecimal p75 = prices.get((int) Math.floor((prices.size() - 1) * 0.75)).setScale(0, RoundingMode.HALF_UP);
                    jdbcTemplate.update("""
                            UPDATE kb_city_cost_profile
                            SET hotel_min = ?, hotel_max = ?, source = 'USER_AGGREGATED',
                                sample_count = COALESCE(sample_count, 0) + 1, updated_at = CURRENT_TIMESTAMP
                            WHERE city_id = ? OR city_name = ?
                            """, p25, p75.max(p25.add(BigDecimal.valueOf(60))), cityId, cityName);
                }
            }
        } catch (Exception ex) {
            log.debug("Anonymized hotel price sample skipped: {}", ex.getMessage());
        }
    }

    private LocalDate parseDateSafe(String iso) {
        if (iso == null || iso.isBlank()) return null;
        try { return LocalDate.parse(iso.trim()); } catch (Exception e) { return null; }
    }

    private String stripBracketParent(String name) {
        if (name == null) return "";
        int lp = name.indexOf('(');
        int rp = name.lastIndexOf(')');
        if (lp > 0 && rp > lp) return name.substring(lp + 1, rp).trim();
        return name.replace("市", "").trim();
    }

    private List<LocalDate> extractDates(String text, int defaultYear) {
        List<LocalDate> out = new ArrayList<>();
        Matcher m1 = ISO_DATE.matcher(text);
        while (m1.find()) {
            try {
                out.add(LocalDate.of(Integer.parseInt(m1.group(1)), Integer.parseInt(m1.group(2)), Integer.parseInt(m1.group(3))));
            } catch (Exception ignored) {
            }
        }
        if (out.isEmpty()) {
            Matcher m2 = CN_MD_DATE.matcher(text);
            while (m2.find()) {
                try {
                    out.add(LocalDate.of(defaultYear, Integer.parseInt(m2.group(1)), Integer.parseInt(m2.group(2))));
                } catch (Exception ignored) {
                }
            }
        }
        return out;
    }

    private List<String> extractClocks(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = CLOCK_TIME.matcher(text);
        while (m.find()) {
            String c = m.group(1) + ":" + m.group(2);
            if (!out.contains(c)) out.add(c);
        }
        return out;
    }

    private String extractFirst(Pattern p, String text) {
        Matcher m = p.matcher(text);
        return m.find() ? m.group(1).trim() : null;
    }

    private List<String> extractAll(Pattern p, String text) {
        List<String> out = new ArrayList<>();
        Matcher m = p.matcher(text);
        while (m.find()) {
            String s = m.group(1).trim();
            if (!out.contains(s)) out.add(s);
        }
        return out;
    }

    private String tryLlmExtractHotelName(String text) {
        if (!modelGateway.isLiveConfigured()) return null;
        try {
            Optional<String> json = modelGateway.generateJson(
                    "从酒店订单OCR文本中提取酒店名称，只返回JSON：{\"hotelName\":\"...\"}", text);
            if (json.isPresent()) {
                JsonNode n = objectMapper.readTree(json.get());
                String name = n.path("hotelName").asText("").trim();
                return name.isBlank() ? null : name;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private Trip requireOwnedTrip(Long ownerId, Long tripId) {
        Trip trip = tripMapper.selectById(tripId);
        if (trip == null) throw new BizException(ErrorCode.NOT_FOUND, "行程不存在");
        if (!trip.getOwnerId().equals(ownerId)) throw new BizException(ErrorCode.FORBIDDEN);
        return trip;
    }

    private TripVersion requireCurrentVersion(Trip trip) {
        TripVersion ver = versionMapper.selectOne(new LambdaQueryWrapper<TripVersion>()
                .eq(TripVersion::getTripId, trip.getId())
                .eq(TripVersion::getVersionNo, trip.getCurrentVersion()));
        if (ver == null) throw new BizException(ErrorCode.NOT_FOUND, "行程版本不存在");
        return ver;
    }
}
