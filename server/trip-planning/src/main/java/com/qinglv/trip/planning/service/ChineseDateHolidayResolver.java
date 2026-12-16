package com.qinglv.trip.planning.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.planning.domain.entity.KbHolidayCalendar;
import com.qinglv.trip.planning.mapper.KbHolidayCalendarMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic Chinese natural-language date & public-holiday range resolver.
 * Handles expressions such as "未来三天", "下周末", "国庆节", "中秋节", "五一", "春节", "清明", "端午", "元旦".
 */
@Service
@RequiredArgsConstructor
public class ChineseDateHolidayResolver {

    private static final ZoneId CN_ZONE = ZoneId.of("Asia/Shanghai");

    private static final Map<String, String> HOLIDAY_KEYWORDS = new LinkedHashMap<>();
    static {
        HOLIDAY_KEYWORDS.put("国庆", "NATIONAL_DAY");
        HOLIDAY_KEYWORDS.put("十一", "NATIONAL_DAY");
        HOLIDAY_KEYWORDS.put("中秋", "MID_AUTUMN");
        HOLIDAY_KEYWORDS.put("五一", "LABOR_DAY");
        HOLIDAY_KEYWORDS.put("劳动节", "LABOR_DAY");
        HOLIDAY_KEYWORDS.put("春节", "SPRING_FESTIVAL");
        HOLIDAY_KEYWORDS.put("过年", "SPRING_FESTIVAL");
        HOLIDAY_KEYWORDS.put("清明", "QINGMING");
        HOLIDAY_KEYWORDS.put("端午", "DRAGON_BOAT");
        HOLIDAY_KEYWORDS.put("元旦", "NEW_YEAR");
    }

    private static final Pattern RELATIVE_FUTURE_DAYS = Pattern.compile("(?:未来|接下来|最近|这)([一二两三四五六七八九十\\d]{1,2})[天日]");
    private static final Pattern NEXT_WEEKDAY_PATTERN = Pattern.compile("(下周|这周|本周)([一二三四五六日天])");
    private static final Pattern NEXT_MONTH_DAY_PATTERN = Pattern.compile("下个月(\\d{1,2})[号日]");
    private static final Pattern EXPLICIT_MONTH_DAY_PATTERN = Pattern.compile("(\\d{1,2})月(\\d{1,2})[号日]");

    private final KbHolidayCalendarMapper holidayMapper;

    public record ResolvedDateRange(LocalDate startDate, LocalDate endDate, int days, String label) {
    }

    public Optional<ResolvedDateRange> resolve(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        LocalDate today = LocalDate.now(CN_ZONE);

        // 1. Chinese public holidays (pick nearest upcoming occurrence)
        for (Map.Entry<String, String> entry : HOLIDAY_KEYWORDS.entrySet()) {
            if (text.contains(entry.getKey())) {
                Optional<KbHolidayCalendar> upcoming = findUpcomingHoliday(entry.getValue(), today);
                if (upcoming.isPresent()) {
                    KbHolidayCalendar h = upcoming.get();
                    return Optional.of(new ResolvedDateRange(
                            h.getStartDate(), h.getEndDate(), h.getTotalDays(), h.getHolidayName()
                    ));
                }
            }
        }

        // 2. Relative "未来N天 / 接下来N天"
        Matcher m = RELATIVE_FUTURE_DAYS.matcher(text);
        if (m.find()) {
            int n = parseCnNumber(m.group(1));
            if (n >= 1 && n <= 30) {
                LocalDate start = today.plusDays(1);
                LocalDate end = start.plusDays(n - 1L);
                return Optional.of(new ResolvedDateRange(start, end, n, "未来" + n + "天"));
            }
        }

        // 3. Weekend expressions ("下周末" / "本周末" / "这周末" / "周末")
        if (text.contains("下周末")) {
            LocalDate thisSat = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY));
            LocalDate nextSat = thisSat.plusWeeks(1);
            return Optional.of(new ResolvedDateRange(nextSat, nextSat.plusDays(1), 2, "下周末"));
        }
        if (text.contains("本周末") || text.contains("这周末") || text.contains("周末")) {
            LocalDate sat = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY));
            return Optional.of(new ResolvedDateRange(sat, sat.plusDays(1), 2, "本周末"));
        }

        // 4. Relative weekday ("下周五" / "这周六" / "本周五")
        Matcher wm = NEXT_WEEKDAY_PATTERN.matcher(text);
        if (wm.find()) {
            boolean nextWeek = "下周".equals(wm.group(1));
            DayOfWeek dow = parseChineseDayOfWeek(wm.group(2));
            if (dow != null) {
                LocalDate target = nextWeek
                        ? today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).with(TemporalAdjusters.nextOrSame(dow))
                        : today.with(TemporalAdjusters.nextOrSame(dow));
                return Optional.of(new ResolvedDateRange(target, target.plusDays(2), 3, wm.group(0)));
            }
        }

        // 5. "下个月X号"
        Matcher nmm = NEXT_MONTH_DAY_PATTERN.matcher(text);
        if (nmm.find()) {
            int day = Integer.parseInt(nmm.group(1));
            LocalDate nextMonth = today.plusMonths(1);
            int safeDay = Math.min(day, nextMonth.lengthOfMonth());
            if (safeDay >= 1) {
                LocalDate target = nextMonth.withDayOfMonth(safeDay);
                return Optional.of(new ResolvedDateRange(target, target.plusDays(2), 3, "下个月" + safeDay + "日"));
            }
        }

        // 6. Explicit "X月X号/日"
        Matcher emd = EXPLICIT_MONTH_DAY_PATTERN.matcher(text);
        if (emd.find()) {
            int month = Integer.parseInt(emd.group(1));
            int day = Integer.parseInt(emd.group(2));
            if (month >= 1 && month <= 12 && day >= 1 && day <= 31) {
                int year = today.getYear();
                LocalDate candidate = LocalDate.of(year, month, Math.min(day, java.time.YearMonth.of(year, month).lengthOfMonth()));
                if (candidate.isBefore(today)) {
                    year += 1;
                    candidate = LocalDate.of(year, month, Math.min(day, java.time.YearMonth.of(year, month).lengthOfMonth()));
                }
                return Optional.of(new ResolvedDateRange(candidate, candidate.plusDays(2), 3, month + "月" + day + "日"));
            }
        }

        // 7. Tomorrow / day after tomorrow
        if (text.contains("明天")) {
            LocalDate start = today.plusDays(1);
            return Optional.of(new ResolvedDateRange(start, start.plusDays(2), 3, "明天出发"));
        }
        if (text.contains("后天")) {
            LocalDate start = today.plusDays(2);
            return Optional.of(new ResolvedDateRange(start, start.plusDays(2), 3, "后天出发"));
        }

        return Optional.empty();
    }

    private DayOfWeek parseChineseDayOfWeek(String ch) {
        return switch (ch) {
            case "一" -> DayOfWeek.MONDAY;
            case "二" -> DayOfWeek.TUESDAY;
            case "三" -> DayOfWeek.WEDNESDAY;
            case "四" -> DayOfWeek.THURSDAY;
            case "五" -> DayOfWeek.FRIDAY;
            case "六" -> DayOfWeek.SATURDAY;
            case "日", "天" -> DayOfWeek.SUNDAY;
            default -> null;
        };
    }

    private Optional<KbHolidayCalendar> findUpcomingHoliday(String holidayCode, LocalDate today) {
        List<KbHolidayCalendar> list = holidayMapper.selectList(new LambdaQueryWrapper<KbHolidayCalendar>()
                .eq(KbHolidayCalendar::getHolidayCode, holidayCode)
                .ge(KbHolidayCalendar::getEndDate, today)
                .orderByAsc(KbHolidayCalendar::getStartDate));
        return list.isEmpty() ? Optional.empty() : Optional.of(list.get(0));
    }

    private int parseCnNumber(String token) {
        if (token == null || token.isBlank()) return 0;
        try {
            return Integer.parseInt(token);
        } catch (NumberFormatException ignored) {
        }
        return switch (token) {
            case "一" -> 1;
            case "二", "两" -> 2;
            case "三" -> 3;
            case "四" -> 4;
            case "五" -> 5;
            case "六" -> 6;
            case "七" -> 7;
            case "八" -> 8;
            case "九" -> 9;
            case "十" -> 10;
            default -> 0;
        };
    }
}
