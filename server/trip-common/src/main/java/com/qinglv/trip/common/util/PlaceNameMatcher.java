package com.qinglv.trip.common.util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Unified Chinese geographic entity & POI name matcher.
 * <p>
 * Solves substring collision bugs inherent to SQL {@code LIKE '%kw%'} (e.g., searching "华山"
 * accidentally matching "南华山", "九华山", "少华山", "西九华山", "太华山", "华山医院";
 * searching "西湖" matching "瘦西湖", "东西湖"; searching "黄龙" matching "黄龙洞";
 * searching "泰山" matching "人猿泰山", "泰山庙"; searching "大连" matching "五大连池").
 * <p>
 * Architecture:
 * <ol>
 *   <li>Normalize & extract canonical core name by stripping generic scenic suffixes.</li>
 *   <li>Evaluate exact anchor/title/core match first.</li>
 *   <li>Split composite titles (e.g., "大雁塔、大唐不夜城与长安十二时辰", "秦始皇帝陵博物院(兵马俑)")
 *       into atomic segments and evaluate province/city-aware LEFT and RIGHT boundaries.</li>
 *   <li>Classify into {@link MatchTier} and enforce caller-specific {@link MatchMode}.</li>
 * </ol>
 */
public final class PlaceNameMatcher {

    public enum MatchMode {
        /** AI grounding, POI-to-city reverse lookup, QA, distance lookup, Amap entity dedupe. */
        STRICT_ENTITY,
        /** User-facing App search box: strict matches first, substring collisions suppressed when strict hits exist. */
        USER_SEARCH,
        /** Admin console search: keep all hits, sort strict/exact hits to top. */
        ADMIN_SEARCH
    }

    public enum MatchTier {
        EXACT(100),
        SEGMENT_EXACT(88),
        VALID_PREFIX(76),
        CONTAINS_SUBSTRING(35),
        NONE(0);

        private final int basePriority;

        MatchTier(int basePriority) {
            this.basePriority = basePriority;
        }

        public int basePriority() {
            return basePriority;
        }

        public boolean isStrict() {
            return this == EXACT || this == SEGMENT_EXACT || this == VALID_PREFIX;
        }
    }

    public record MatchResult(
            MatchTier tier,
            int score,
            boolean cityQualified,
            String reason
    ) {
        public static final MatchResult NONE = new MatchResult(MatchTier.NONE, 0, false, "no_match");

        public boolean isStrictMatch() {
            return tier.isStrict();
        }

        public boolean isMatch() {
            return tier != MatchTier.NONE;
        }
    }

    /**
     * Generic scenic suffixes stripped when extracting canonical core names.
     * Ordered longest-first to avoid partial stripping.
     */
    private static final List<String> SCENIC_SUFFIXES = List.of(
            "国家级风景名胜区", "国家重点风景名胜区", "国家风景名胜区", "国家旅游度假区",
            "国家级自然保护区", "国家森林公园", "国家地质公园", "国家湿地公园",
            "国家考古遗址公园", "国家遗址公园", "历史文化街区", "历史文化名城",
            "文化生态旅游区", "民俗风貌区", "风景名胜区", "旅游度假区",
            "文化旅游区", "生态旅游区", "自然保护区", "风景旅游区",
            "森林公园", "地质公园", "湿地公园", "遗址公园", "主题公园",
            "风景区", "旅游区", "度假区", "风光带", "风貌区", "旅游景点",
            "名胜区", "景区", "博物院", "博物馆"
    );

    /**
     * Valid suffixes immediately following a matched keyword on the RIGHT boundary
     * that preserve entity identity (e.g., "华山" + "风景名胜区", "故宫" + "博物院", "黄果树" + "大瀑布").
     */
    private static final List<String> VALID_RIGHT_SUFFIXES = List.of(
            "国家级", "国家", "风景", "景区", "旅游", "度假", "森林公园", "地质公园", "湿地公园",
            "考古遗址", "遗址", "公园", "自然保护区", "保护区", "博物", "纪念馆", "故居",
            "古城", "古镇", "老街", "步行街", "历史文化", "文化街", "民俗", "风貌", "风光",
            "大峡谷", "峡谷", "大瀑布", "瀑布", "索道", "主峰", "北峰", "南峰", "东峰", "西峰", "中峰",
            "北坡", "西坡", "南坡", "东坡", "北景区", "西景区", "南景区", "东景区", "核心景区",
            "天池", "温泉", "夜景", "亮灯", "东馆", "西馆", "南馆", "北馆", "分馆", "馆区",
            "景区内", "风情", "文化区", "生态", "名胜"
    );

    /**
     * Canonical non-city prefixes that legitimately refer to the SAME entity
     * (e.g., "西岳华山风景名胜区" == "华山", "中国国家博物馆" == "国家博物馆").
     */
    private static final Set<String> CANONICAL_ENTITY_PREFIXES = Set.of(
            "中国", "国家", "中华", "西岳", "东岳", "南岳", "北岳", "中岳", "黄河", "长江"
    );

    private static final Pattern PARENS_PATTERN = Pattern.compile("[（(][^）)]*[）)]");
    private static final Pattern SEGMENT_SPLIT = Pattern.compile("[与和及、/·()（）\\[\\]【】\\s—\\-，,]+");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final String DELIMITERS = " ·-—/()（）【】[]、，,：:";

    private PlaceNameMatcher() {
    }

    /**
     * Evaluates how well a query keyword matches a POI candidate.
     */
    public static MatchResult match(
            String rawKeyword,
            String title,
            String anchorName,
            String cityName,
            String province
    ) {
        String kw = normalize(rawKeyword);
        if (kw.isEmpty()) {
            return MatchResult.NONE;
        }
        String kwCore = extractCoreName(kw);
        String normAnchor = normalize(anchorName);
        String normTitle = normalize(title);

        if (normAnchor.isEmpty() && normTitle.isEmpty()) {
            return MatchResult.NONE;
        }

        // 1. Exact match on canonical anchorName or full title
        if (!normAnchor.isEmpty() && (normAnchor.equals(kw) || (!kwCore.isEmpty() && normAnchor.equals(kwCore)))) {
            return new MatchResult(MatchTier.EXACT, 100, false, "exact_anchor");
        }
        if (!normTitle.isEmpty() && normTitle.equals(kw)) {
            return new MatchResult(MatchTier.EXACT, 100, false, "exact_title");
        }

        // 2. Exact match on extracted core name of title (or anchor)
        String titleCore = extractCoreName(normTitle);
        if (!titleCore.isEmpty() && (titleCore.equals(kw) || (!kwCore.isEmpty() && titleCore.equals(kwCore)))) {
            return new MatchResult(MatchTier.EXACT, 98, false, "exact_core");
        }
        String anchorCore = extractCoreName(normAnchor);
        if (!anchorCore.isEmpty() && (anchorCore.equals(kw) || (!kwCore.isEmpty() && anchorCore.equals(kwCore)))) {
            return new MatchResult(MatchTier.EXACT, 97, false, "exact_anchor_core");
        }

        // 3. Evaluate segments of anchorName and title with province/city-aware left & right boundaries
        MatchResult best = MatchResult.NONE;
        if (!normAnchor.isEmpty()) {
            best = betterOf(best, matchTextWithBoundaries(kw, kwCore, normAnchor, cityName, province, true));
        }
        if (!normTitle.isEmpty()) {
            best = betterOf(best, matchTextWithBoundaries(kw, kwCore, normTitle, cityName, province, false));
        }
        return best;
    }

    /**
     * Checks whether two POI names (e.g., local DB entry vs Amap candidate in the same city)
     * refer to the same physical entity without falling for substring collisions.
     */
    public static boolean isSameEntity(String nameA, String nameB, String cityName, String province) {
        String a = normalize(nameA);
        String b = normalize(nameB);
        if (a.isEmpty() || b.isEmpty()) {
            return false;
        }
        if (a.equals(b)) {
            return true;
        }
        String coreA = extractCoreName(a);
        String coreB = extractCoreName(b);
        if (!coreA.isEmpty() && coreA.equals(coreB)) {
            return true;
        }
        MatchResult ab = match(coreA.isEmpty() ? a : coreA, b, null, cityName, province);
        MatchResult ba = match(coreB.isEmpty() ? b : coreB, a, null, cityName, province);
        if (ab.tier() == MatchTier.EXACT || ba.tier() == MatchTier.EXACT) {
            return true;
        }
        if (ab.isStrictMatch() && ba.isStrictMatch()) {
            return true;
        }
        // Allow one-way strict prefix/segment match only when the shorter core is >= 3 chars
        // or >= 60% of the longer core length (avoids "华山" matching "华山游客中心" if separate, while allowing "兵马俑" <-> "秦始皇帝陵博物院(兵马俑)")
        int minLen = Math.min(coreA.length(), coreB.length());
        int maxLen = Math.max(coreA.length(), coreB.length());
        if ((ab.tier() == MatchTier.SEGMENT_EXACT || ba.tier() == MatchTier.SEGMENT_EXACT) && minLen >= 2) {
            return true;
        }
        if ((ab.isStrictMatch() || ba.isStrictMatch()) && minLen >= 2 && minLen * 10 >= maxLen * 6) {
            return true;
        }
        // Parenthetical alias bridge: e.g., "秦始皇帝陵博物院(兵马俑)" <-> "秦始皇兵马俑博物馆"
        return sharesPrefixAndParentheticalAlias(a, coreA, b, coreB)
                || sharesPrefixAndParentheticalAlias(b, coreB, a, coreA);
    }

    private static boolean sharesPrefixAndParentheticalAlias(String rawWithParens, String coreWithParens, String otherRaw, String otherCore) {
        if (coreWithParens.length() < 2 || otherCore.length() < 2) {
            return false;
        }
        // Must share at least 2-char leading prefix (prevents unrelated entities)
        if (!coreWithParens.substring(0, 2).equals(otherCore.substring(0, 2))) {
            return false;
        }
        var m = PARENS_PATTERN.matcher(rawWithParens);
        while (m.find()) {
            String inner = m.group().replaceAll("[()（）]", "");
            for (String token : SEGMENT_SPLIT.split(inner)) {
                String alias = token.trim();
                if (alias.length() >= 3 && (otherCore.contains(alias) || otherRaw.contains(alias))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Extracts canonical core name by removing parenthetical notes and generic scenic suffixes.
     */
    public static String extractCoreName(String raw) {
        String s = normalize(raw);
        if (s.isEmpty()) {
            return "";
        }
        String withoutParens = PARENS_PATTERN.matcher(s).replaceAll("").trim();
        if (!withoutParens.isEmpty()) {
            s = withoutParens;
        }
        boolean changed = true;
        while (changed && s.length() > 2) {
            changed = false;
            for (String suf : SCENIC_SUFFIXES) {
                if (s.length() > suf.length() + 1 && s.endsWith(suf)) {
                    s = s.substring(0, s.length() - suf.length()).trim();
                    changed = true;
                    break;
                }
            }
        }
        return s;
    }

    /**
     * Strips trailing administrative suffixes ("省", "市", "自治区", etc.) from city/province names.
     */
    public static String stripAdminSuffix(String raw) {
        String s = normalize(raw);
        if (s.length() <= 2) {
            return s;
        }
        String[] suffixes = {"回族自治区", "维吾尔自治区", "壮族自治区", "特别行政区", "自治州", "自治区", "地区", "省", "市", "盟"};
        for (String suf : suffixes) {
            if (s.length() > suf.length() + 1 && s.endsWith(suf)) {
                return s.substring(0, s.length() - suf.length());
            }
        }
        return s;
    }

    /**
     * Detects whether a ranked list of strict matches has genuine cross-city same-name ambiguity
     * (e.g., "凤凰山" in Dandong vs Chaoyang with close scores when user gave no city hint).
     */
    public static <T> List<T> detectCrossCityAmbiguity(
            List<T> strictRanked,
            java.util.function.Function<T, String> cityExtractor,
            java.util.function.ToDoubleFunction<T> scoreExtractor,
            double maxScoreGap
    ) {
        if (strictRanked == null || strictRanked.size() < 2) {
            return List.of();
        }
        Map<String, T> bestPerCity = new LinkedHashMap<>();
        for (T item : strictRanked) {
            String city = normalize(cityExtractor.apply(item));
            if (city.isEmpty()) {
                continue;
            }
            bestPerCity.putIfAbsent(city, item);
        }
        if (bestPerCity.size() < 2) {
            return List.of();
        }
        List<T> topCities = new ArrayList<>(bestPerCity.values());
        topCities.sort(Comparator.comparingDouble(scoreExtractor).reversed());
        double topScore = scoreExtractor.applyAsDouble(topCities.get(0));
        List<T> close = new ArrayList<>();
        close.add(topCities.get(0));
        for (int i = 1; i < topCities.size() && close.size() < 3; i++) {
            if (topScore - scoreExtractor.applyAsDouble(topCities.get(i)) <= maxScoreGap) {
                close.add(topCities.get(i));
            }
        }
        return close.size() >= 2 ? close : List.of();
    }

    // ==================== Internal Matching Helpers ====================

    private static MatchResult matchTextWithBoundaries(
            String kw,
            String kwCore,
            String text,
            String cityName,
            String province,
            boolean isAnchorField
    ) {
        MatchResult best = MatchResult.NONE;

        // First evaluate atomic segments split by delimiters / conjunctions ("与", "、", "(", ")", "/")
        String[] segments = SEGMENT_SPLIT.split(text);
        List<String> targets = new ArrayList<>();
        targets.add(text);
        for (String seg : segments) {
            String trimmed = seg.trim();
            if (!trimmed.isEmpty() && !trimmed.equals(text)) {
                targets.add(trimmed);
            }
        }

        for (int tIdx = 0; tIdx < targets.size(); tIdx++) {
            String target = targets.get(tIdx);
            boolean isSegment = tIdx > 0;
            String targetCore = extractCoreName(target);

            // Check exact match on segment or segment's core name
            if (isSegment && (target.equals(kw) || (!kwCore.isEmpty() && target.equals(kwCore))
                    || (!targetCore.isEmpty() && (targetCore.equals(kw) || (!kwCore.isEmpty() && targetCore.equals(kwCore)))))) {
                int sc = isAnchorField ? 93 : 90;
                best = betterOf(best, new MatchResult(MatchTier.SEGMENT_EXACT, sc, false, "segment_exact"));
                continue;
            }

            // Evaluate occurrence of kw (and kwCore if different) inside target
            best = betterOf(best, evaluateOccurrences(kw, target, cityName, province, isAnchorField, isSegment));
            if (!kwCore.isEmpty() && !kwCore.equals(kw) && kwCore.length() >= 2) {
                best = betterOf(best, evaluateOccurrences(kwCore, target, cityName, province, isAnchorField, isSegment));
            }
        }
        return best;
    }

    private static MatchResult evaluateOccurrences(
            String needle,
            String target,
            String cityName,
            String province,
            boolean isAnchorField,
            boolean isSegment
    ) {
        MatchResult best = MatchResult.NONE;
        int from = 0;
        while (from < target.length()) {
            int idx = target.indexOf(needle, from);
            if (idx < 0) {
                break;
            }
            from = idx + 1;
            int endIdx = idx + needle.length();

            LeftBoundary left = checkLeftBoundary(target, idx, cityName, province);
            boolean rightOk = checkRightBoundary(target, endIdx, needle);

            if (left.legal && rightOk) {
                String rest = target.substring(endIdx);
                String strippedRest = stripLeadingScenicSuffix(rest);
                boolean coversWholeCore = strippedRest.isEmpty();

                if (coversWholeCore) {
                    if (!isSegment) {
                        int sc = left.cityQualified ? (isAnchorField ? 93 : 91) : (isAnchorField ? 98 : 96);
                        best = betterOf(best, new MatchResult(
                                MatchTier.EXACT, sc, left.cityQualified,
                                left.cityQualified ? "city_qualified_exact" : "canonical_prefix_exact"));
                    } else {
                        int sc = left.cityQualified ? 86 : 89;
                        best = betterOf(best, new MatchResult(
                                MatchTier.SEGMENT_EXACT, sc, left.cityQualified,
                                left.cityQualified ? "city_qualified_segment" : "segment_boundary_exact"));
                    }
                } else {
                    int sc = left.cityQualified ? 74 : (isAnchorField ? 82 : 78);
                    best = betterOf(best, new MatchResult(
                            MatchTier.VALID_PREFIX, sc, left.cityQualified, "valid_prefix"));
                }
            } else {
                // Substring collision: e.g. "南华山", "九华山", "少华山", "瘦西湖", "人猿泰山", "泰山庙", "黄龙洞"
                int sc = (left.legal || rightOk) ? 35 : 25;
                String reason = !left.legal ? "illegal_left_boundary" : "illegal_right_boundary";
                best = betterOf(best, new MatchResult(MatchTier.CONTAINS_SUBSTRING, sc, false, reason));
            }
        }
        return best;
    }

    private record LeftBoundary(boolean legal, boolean cityQualified) {}

    private static LeftBoundary checkLeftBoundary(String text, int idx, String cityName, String province) {
        if (idx == 0) {
            return new LeftBoundary(true, false);
        }
        String prefix = text.substring(0, idx);
        char prevChar = prefix.charAt(prefix.length() - 1);
        if (DELIMITERS.indexOf(prevChar) >= 0) {
            return new LeftBoundary(true, false);
        }

        // Check canonical mountain/national prefixes (e.g., "西岳华山" -> "华山", "中国国家博物馆")
        for (String canonical : CANONICAL_ENTITY_PREFIXES) {
            if (prefix.equals(canonical) || prefix.endsWith(canonical)) {
                return new LeftBoundary(true, false);
            }
        }

        // Check owning city / province administrative prefix (e.g., "渭南华山", "陕西华山", "惠州西湖")
        String normCity = stripAdminSuffix(cityName);
        String normProv = stripAdminSuffix(province);
        if (matchesAdminPrefix(prefix, normCity) || matchesAdminPrefix(prefix, normProv)) {
            return new LeftBoundary(true, true);
        }

        // Check explicit county/district administrative suffix ("隰县小西天", "华阴市华山", "延庆区长城")
        if (prefix.length() >= 2 && (prevChar == '省' || prevChar == '市' || prevChar == '县'
                || prevChar == '区' || prevChar == '州' || prevChar == '盟' || prevChar == '旗')) {
            return new LeftBoundary(true, true);
        }

        // Otherwise: fused non-administrative prefix ("南华山", "九华山", "少华山", "太华山", "西九华山", "瘦西湖", "东西湖", "人猿泰山", "五大连池")
        return new LeftBoundary(false, false);
    }

    private static boolean matchesAdminPrefix(String prefix, String adminName) {
        if (adminName == null || adminName.length() < 2) {
            return false;
        }
        return prefix.equals(adminName)
                || prefix.endsWith(adminName)
                || prefix.endsWith(adminName + "市")
                || prefix.endsWith(adminName + "省")
                || prefix.endsWith(adminName + "县")
                || prefix.endsWith(adminName + "区");
    }

    private static boolean checkRightBoundary(String text, int endIdx, String needle) {
        if (endIdx >= text.length()) {
            return true;
        }
        String rest = text.substring(endIdx);
        char nextChar = rest.charAt(0);
        if (DELIMITERS.indexOf(nextChar) >= 0) {
            return true;
        }
        // Check known scenic suffixes / sub-area qualifiers ("华山" + "风景名胜区", "故宫" + "博物院")
        for (String validSuf : VALID_RIGHT_SUFFIXES) {
            if (rest.startsWith(validSuf)) {
                return true;
            }
        }
        // If needle itself is a long specific entity (>= 4 chars, e.g. "秦始皇帝陵"), allow benign continuation
        // unless it's clearly a non-scenic street/hospital/school/hotel.
        if (needle.length() >= 4) {
            return !startsWithNonScenicEntity(rest);
        }
        // Short 2-3 char proper nouns ("华山", "泰山", "黄龙", "西湖", "大连") require an explicit valid scenic suffix or delimiter!
        // Rejects: "泰山庙", "泰山楼", "黄龙洞", "黄龙岘", "黄龙玉", "华山医院", "华山路", "西湖游乐园", "五大连池"
        return false;
    }

    private static boolean startsWithNonScenicEntity(String rest) {
        String[] blocked = {"路", "街", "巷", "村", "镇", "站", "医院", "诊所", "中学", "小学",
                "大学", "学院", "宾馆", "酒店", "大厦", "小区", "银行", "超市", "市场", "游乐园", "欢乐世界"};
        for (String b : blocked) {
            if (rest.startsWith(b)) {
                return true;
            }
        }
        return false;
    }

    private static String stripLeadingScenicSuffix(String rest) {
        if (rest == null || rest.isEmpty()) {
            return "";
        }
        String s = rest.trim();
        // Strip leading delimiter + parenthetical tail
        s = PARENS_PATTERN.matcher(s).replaceAll("").trim();
        boolean changed = true;
        while (changed && !s.isEmpty()) {
            changed = false;
            if (DELIMITERS.indexOf(s.charAt(0)) >= 0) {
                s = s.substring(1).trim();
                changed = true;
                continue;
            }
            for (String suf : SCENIC_SUFFIXES) {
                if (s.startsWith(suf)) {
                    s = s.substring(suf.length()).trim();
                    changed = true;
                    break;
                }
            }
            if (!changed) {
                for (String suf : VALID_RIGHT_SUFFIXES) {
                    if (s.equals(suf)) {
                        return "";
                    }
                }
            }
        }
        return s;
    }

    private static MatchResult betterOf(MatchResult a, MatchResult b) {
        if (b.score() > a.score()) {
            return b;
        }
        if (b.score() == a.score() && b.tier().basePriority() > a.tier().basePriority()) {
            return b;
        }
        return a;
    }

    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        return WHITESPACE.matcher(raw.trim()).replaceAll(" ").toLowerCase(Locale.ROOT);
    }
}
