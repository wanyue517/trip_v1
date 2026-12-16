package com.qinglv.trip.planning.quality;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Proactive Advance-Booking Lead-Time Guard.
 * Prevents users from arriving at high-demand reservation-only attractions (故宫, 陕历博, 三星堆, 莫高窟, etc.)
 * without tickets by checking (tripStartDate - today) against kb_city_guide_entry.booking_lead_days.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingLeadTimeGuardService {

    private final JdbcTemplate jdbcTemplate;

    public List<String> buildBookingWarnings(String cityName, LocalDate tripStartDate) {
        if (cityName == null || cityName.isBlank()) {
            return List.of();
        }
        LocalDate start = tripStartDate != null ? tripStartDate : LocalDate.now().plusDays(1);
        long daysUntilTrip = ChronoUnit.DAYS.between(LocalDate.now(), start);

        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                    SELECT title, booking_lead_days, booking_difficulty, booking_channel
                    FROM kb_city_guide_entry
                    WHERE enabled = 1
                      AND city_name = ?
                      AND booking_lead_days > 0
                      AND booking_difficulty IN ('EXTREME', 'HARD')
                    ORDER BY booking_lead_days DESC
                    LIMIT 2
                    """, cityName);

            List<String> warnings = new ArrayList<>();
            for (Map<String, Object> r : rows) {
                String title = String.valueOf(r.get("title"));
                int leadDays = ((Number) r.get("booking_lead_days")).intValue();
                String difficulty = String.valueOf(r.get("booking_difficulty"));
                String channel = r.get("booking_channel") != null ? String.valueOf(r.get("booking_channel")) : "官方小程序";

                if (daysUntilTrip < leadDays) {
                    warnings.add(String.format("【预约预警】%s 需提前 %d 天预约（%s），距出发仅 %d 天可能约不上，建议备选同城免预约景点",
                            title, leadDays, "EXTREME".equals(difficulty) ? "极难抢" : "热门", Math.max(0, daysUntilTrip)));
                } else {
                    LocalDate bookBy = start.minusDays(leadDays);
                    warnings.add(String.format("【提前预约】%s 建议 %s 前预约（%s）", title, bookBy, channel));
                }
            }
            return warnings;
        } catch (Exception ex) {
            log.debug("BookingLeadTimeGuard skipped for {}: {}", cityName, ex.getMessage());
            return List.of();
        }
    }
}
