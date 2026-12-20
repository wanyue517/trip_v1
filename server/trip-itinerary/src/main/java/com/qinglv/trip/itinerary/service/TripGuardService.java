package com.qinglv.trip.itinerary.service;

import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.DayPlan;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import com.qinglv.trip.itinerary.domain.entity.Trip;
import com.qinglv.trip.itinerary.vo.PlanItemVO;
import com.qinglv.trip.itinerary.vo.TripAlertVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * V3.0 Hard-Constraint Guardian:
 * - Builds structured constraint snapshots (reservation, booking lead days, closed weekdays, night lighting, pitfall tips)
 * - Detects closed-day conflicts against actual DayPlan.localDate
 * - Aggregates crisp high-priority alerts for CityGuideView and TripListView headers
 */
@Service
@RequiredArgsConstructor
public class TripGuardService {

    private final JsonCodec jsonCodec;

    public PlanItemVO.ItemConstraintVO buildConstraint(KbCityGuideEntry entry, LocalDate dayDate) {
        if (entry == null) {
            return null;
        }
        boolean resReq = Boolean.TRUE.equals(entry.getReservationRequired());
        Integer leadDays = entry.getBookingLeadDays() != null && entry.getBookingLeadDays() > 0
                ? entry.getBookingLeadDays() : null;
        String closed = entry.getClosedWeekdays() != null && !entry.getClosedWeekdays().isBlank()
                ? entry.getClosedWeekdays().trim().toUpperCase(Locale.ROOT) : null;
        String pitfall = entry.getPitfallWarning() != null && !entry.getPitfallWarning().isBlank()
                ? entry.getPitfallWarning().trim() : null;
        String bestSlot = entry.getBestTimeSlot() != null && !entry.getBestTimeSlot().isBlank()
                ? entry.getBestTimeSlot().trim().toUpperCase(Locale.ROOT) : null;
        String channel = entry.getBookingChannel() != null && !entry.getBookingChannel().isBlank()
                ? entry.getBookingChannel().trim() : null;
        String diff = entry.getBookingDifficulty() != null && !entry.getBookingDifficulty().isBlank()
                ? entry.getBookingDifficulty().trim().toUpperCase(Locale.ROOT) : null;

        boolean closedConflict = isClosedOnDate(dayDate, closed);
        if (!resReq && leadDays == null && closed == null && pitfall == null
                && !("NIGHT".equals(bestSlot) || "EVENING".equals(bestSlot))) {
            return null;
        }

        return PlanItemVO.ItemConstraintVO.builder()
                .reservationRequired(resReq)
                .bookingLeadDays(leadDays)
                .bookingDifficulty(diff)
                .bookingChannel(channel)
                .closedWeekdays(closed)
                .closedConflict(closedConflict)
                .bestTimeSlot(bestSlot)
                .pitfallWarning(pitfall)
                .build();
    }

    public String serializeConstraint(KbCityGuideEntry entry) {
        PlanItemVO.ItemConstraintVO vo = buildConstraint(entry, null);
        return vo == null ? null : jsonCodec.toJson(vo);
    }

    public PlanItemVO.ItemConstraintVO parseConstraint(String constraintJson, KbCityGuideEntry fallbackEntry, LocalDate dayDate) {
        PlanItemVO.ItemConstraintVO vo = null;
        if (constraintJson != null && !constraintJson.isBlank()) {
            try {
                vo = jsonCodec.fromJson(constraintJson, PlanItemVO.ItemConstraintVO.class);
            } catch (Exception ignored) {
            }
        }
        if (vo == null && fallbackEntry != null) {
            vo = buildConstraint(fallbackEntry, dayDate);
        }
        if (vo != null) {
            vo.setClosedConflict(isClosedOnDate(dayDate, vo.getClosedWeekdays()));
        }
        return vo;
    }

    public boolean isClosedOnDate(LocalDate date, String closedWeekdays) {
        if (date == null || closedWeekdays == null || closedWeekdays.isBlank()) {
            return false;
        }
        DayOfWeek dow = date.getDayOfWeek();
        String code3 = switch (dow) {
            case MONDAY -> "MON";
            case TUESDAY -> "TUE";
            case WEDNESDAY -> "WED";
            case THURSDAY -> "THU";
            case FRIDAY -> "FRI";
            case SATURDAY -> "SAT";
            case SUNDAY -> "SUN";
        };
        String num = String.valueOf(dow.getValue());
        String upper = closedWeekdays.toUpperCase(Locale.ROOT);
        for (String token : upper.split("[,;\\s/]+")) {
            String t = token.trim();
            if (t.equals(code3) || t.equals(num) || t.equals(dow.name())) {
                return true;
            }
        }
        return false;
    }

    public List<TripAlertVO> evaluateDayAlerts(String nodeKey, String cityName, DayPlan day,
                                               List<PlanItemVO> items, int totalDaysInCity) {
        List<TripAlertVO> alerts = new ArrayList<>();
        if (items == null || items.isEmpty()) {
            return alerts;
        }
        LocalDate today = LocalDate.now();
        for (PlanItemVO item : items) {
            if ("NEARBY_ALT".equalsIgnoreCase(item.getRoleTier())) {
                continue;
            }
            if ("SKIPPED".equalsIgnoreCase(item.getStatus()) || "VISITED".equalsIgnoreCase(item.getStatus())) {
                continue;
            }
            PlanItemVO.ItemConstraintVO c = item.getConstraints();
            if (c == null) continue;

            if (c.isClosedConflict()) {
                String dayName = day.getLocalDate() != null ? weekdayCn(day.getLocalDate().getDayOfWeek()) : "当日";
                alerts.add(TripAlertVO.builder()
                        .severity("CRITICAL")
                        .alertType("CLOSED_CONFLICT")
                        .title(shortTitle(item.getTitle()) + dayName + "闭馆")
                        .detail(c.getPitfallWarning() != null ? c.getPitfallWarning() : "建议对调片区日期")
                        .nodeKey(nodeKey)
                        .cityName(cityName)
                        .dayIndex(day.getDayIndex())
                        .itemTitle(item.getTitle())
                        .canSwapDay(totalDaysInCity >= 2)
                        .build());
            } else if (c.isReservationRequired()) {
                int lead = c.getBookingLeadDays() != null ? c.getBookingLeadDays() : 1;
                boolean urgent = true;
                if (day.getLocalDate() != null) {
                    long daysUntil = ChronoUnit.DAYS.between(today, day.getLocalDate());
                    urgent = daysUntil >= 0 && daysUntil <= Math.max(7, lead + 5);
                }
                if (urgent) {
                    String title = lead > 1
                            ? shortTitle(item.getTitle()) + "需提前" + lead + "天预约"
                            : shortTitle(item.getTitle()) + "需提前预约";
                    alerts.add(TripAlertVO.builder()
                            .severity("WARNING")
                            .alertType("RESERVATION_DUE")
                            .title(title)
                            .detail(c.getBookingChannel() != null ? c.getBookingChannel() : c.getPitfallWarning())
                            .nodeKey(nodeKey)
                            .cityName(cityName)
                            .dayIndex(day.getDayIndex())
                            .itemTitle(item.getTitle())
                            .canSwapDay(false)
                            .build());
                }
            }
        }
        alerts.sort(Comparator.comparingInt(a -> severityRank(a.getSeverity())));
        return alerts;
    }

    public List<TripAlertVO> evaluateTripAlerts(Trip trip, List<CityStop> stops,
                                                List<DayPlan> days, Map<Long, List<PlanItem>> itemsByDay,
                                                Map<String, Map<String, KbCityGuideEntry>> kbByCityAndTitle) {
        if (trip == null || stops == null || stops.isEmpty() || days == null || days.isEmpty()) {
            return List.of();
        }
        Map<String, CityStop> stopByKey = new java.util.HashMap<>();
        for (CityStop s : stops) {
            stopByKey.put(s.getNodeKey(), s);
        }
        Map<String, Long> dayCountByNode = new java.util.HashMap<>();
        for (DayPlan d : days) {
            dayCountByNode.merge(d.getNodeKey(), 1L, Long::sum);
        }

        List<TripAlertVO> all = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();
        for (DayPlan day : days) {
            CityStop stop = stopByKey.get(day.getNodeKey());
            if (stop == null) continue;
            String cityName = stop.resolvedParentCity();
            Map<String, KbCityGuideEntry> kbMap = kbByCityAndTitle.getOrDefault(cityName, Map.of());
            List<PlanItem> rawItems = itemsByDay.getOrDefault(day.getId(), List.of());
            List<PlanItemVO> itemVOs = new ArrayList<>(rawItems.size());
            for (PlanItem pi : rawItems) {
                KbCityGuideEntry kb = pi.getTitle() != null ? kbMap.get(pi.getTitle().trim()) : null;
                PlanItemVO.ItemConstraintVO c = parseConstraint(pi.getConstraintJson(), kb, day.getLocalDate());
                itemVOs.add(PlanItemVO.builder()
                        .itemId(String.valueOf(pi.getId()))
                        .title(pi.getTitle())
                        .roleTier(pi.getRoleTier() != null ? pi.getRoleTier() : "CORE")
                        .status(pi.getStatus())
                        .constraints(c)
                        .build());
            }
            for (TripAlertVO alert : evaluateDayAlerts(stop.getNodeKey(), stop.getDisplayName(), day, itemVOs,
                    dayCountByNode.getOrDefault(day.getNodeKey(), 1L).intValue())) {
                String dedup = alert.getAlertType() + "|" + alert.getItemTitle();
                if (seenKeys.add(dedup)) {
                    all.add(alert);
                }
            }
        }
        all.sort(Comparator.comparingInt(a -> severityRank(a.getSeverity())));
        return all.size() > 3 ? all.subList(0, 3) : all;
    }

    private int severityRank(String severity) {
        if ("CRITICAL".equalsIgnoreCase(severity)) return 0;
        if ("WARNING".equalsIgnoreCase(severity)) return 1;
        return 2;
    }

    private String shortTitle(String title) {
        if (title == null) return "";
        String clean = title.replaceAll("[（(].*?[)）]", "").trim();
        if (clean.contains("与")) {
            clean = clean.substring(0, clean.indexOf("与")).trim();
        }
        return clean.length() > 10 ? clean.substring(0, 10) : clean;
    }

    private String weekdayCn(DayOfWeek dow) {
        return switch (dow) {
            case MONDAY -> "周一";
            case TUESDAY -> "周二";
            case WEDNESDAY -> "周三";
            case THURSDAY -> "周四";
            case FRIDAY -> "周五";
            case SATURDAY -> "周六";
            case SUNDAY -> "周日";
        };
    }
}
