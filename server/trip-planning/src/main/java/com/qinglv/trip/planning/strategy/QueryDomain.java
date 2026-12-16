package com.qinglv.trip.planning.strategy;

/**
 * Orthogonal Domain Taxonomy for Travel Knowledge Q&A (L1 INFO_QUERY).
 * Each domain binds directly to one or more specialized KnowledgeTools in {@link com.qinglv.trip.planning.knowledge.KnowledgeToolRegistry}.
 */
public enum QueryDomain {
    /** City feature/attribute/crowd/vibe lookup (e.g. "哪些城市有大熊猫", "哪里可以看海", "适合带娃的城市") */
    CITY_ATTR,
    /** Geographic region or province city list (e.g. "西北有哪些推荐的旅游城市", "山西有哪些值得去的城市") */
    REGION_CITIES,
    /** Weather, snowfall, temperature, packing, best season (e.g. "最近哪个地方有下雪吗", "哈尔滨冷不冷") */
    WEATHER_SEASON,
    /** Viral/trending cities & rising POIs (e.g. "最近哪个城市值得去", "近期升温的景点") */
    TRENDING,
    /** Specific city POIs, tickets, opening/closure rules, parent city, inter-POI distance */
    POI_FACT,
    /** Intercity ticket prices, durations, mode comparison (HSR vs Flight vs Self-Drive), multi-city feasibility */
    TRANSPORT,
    /** City or trip cost/budget estimation from kb_city_cost_profile */
    BUDGET,
    /** Comparing or explaining existing generated plans in the current conversation */
    PLAN_COMPARE,
    /** Outbound travel guard (domestic focus + domestic alternatives) */
    OUTBOUND,
    /** General travel advice when no specialized DB domain applies */
    GENERAL
}
