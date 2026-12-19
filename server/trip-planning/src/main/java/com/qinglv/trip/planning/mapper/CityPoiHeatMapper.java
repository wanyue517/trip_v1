package com.qinglv.trip.planning.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Read-only aggregation mapper in trip-planning to pull top viral/landmark POIs up to their parent city
 * (POI-to-City Pull) without creating any circular Maven dependency with trip-itinerary.
 */
@Mapper
public interface CityPoiHeatMapper {

    class PoiHeatRow {
        private Long cityId;
        private Long poiId;
        private String poiTitle;
        private BigDecimal baseScore;
        private String tagCode;
        private String polarity;
        private BigDecimal relWeight;
        private BigDecimal defaultWeight;
        private Integer decayHalfLifeDays;
        private Instant lastRefreshedAt;
        private String note;

        public Long getCityId() { return cityId; }
        public void setCityId(Long cityId) { this.cityId = cityId; }
        public Long getPoiId() { return poiId; }
        public void setPoiId(Long poiId) { this.poiId = poiId; }
        public String getPoiTitle() { return poiTitle; }
        public void setPoiTitle(String poiTitle) { this.poiTitle = poiTitle; }
        public BigDecimal getBaseScore() { return baseScore; }
        public void setBaseScore(BigDecimal baseScore) { this.baseScore = baseScore; }
        public String getTagCode() { return tagCode; }
        public void setTagCode(String tagCode) { this.tagCode = tagCode; }
        public String getPolarity() { return polarity; }
        public void setPolarity(String polarity) { this.polarity = polarity; }
        public BigDecimal getRelWeight() { return relWeight; }
        public void setRelWeight(BigDecimal relWeight) { this.relWeight = relWeight; }
        public BigDecimal getDefaultWeight() { return defaultWeight; }
        public void setDefaultWeight(BigDecimal defaultWeight) { this.defaultWeight = defaultWeight; }
        public Integer getDecayHalfLifeDays() { return decayHalfLifeDays; }
        public void setDecayHalfLifeDays(Integer decayHalfLifeDays) { this.decayHalfLifeDays = decayHalfLifeDays; }
        public Instant getLastRefreshedAt() { return lastRefreshedAt; }
        public void setLastRefreshedAt(Instant lastRefreshedAt) { this.lastRefreshedAt = lastRefreshedAt; }
        public String getNote() { return note; }
        public void setNote(String note) { this.note = note; }
    }

    @Select("""
            SELECT e.city_id AS cityId,
                   e.id AS poiId,
                   e.title AS poiTitle,
                   e.base_score AS baseScore,
                   t.tag_code AS tagCode,
                   t.polarity AS polarity,
                   r.base_weight AS relWeight,
                   t.default_score_delta AS defaultWeight,
                   t.decay_half_life_days AS decayHalfLifeDays,
                   r.last_refreshed_at AS lastRefreshedAt,
                   r.note AS note
            FROM kb_city_guide_entry e
            JOIN kb_poi_tag_rel r ON r.poi_id = e.id
            JOIN kb_tag_dict t ON t.id = r.tag_id
            WHERE e.enabled = TRUE
              AND e.city_id IS NOT NULL
              AND t.enabled = TRUE
              AND (r.valid_from IS NULL OR r.valid_from <= CURRENT_DATE)
              AND (r.valid_until IS NULL OR r.valid_until >= CURRENT_DATE)
            """)
    List<PoiHeatRow> findAllActivePoiHeatRows();

    class PoiFactRow {
        private Long poiId;
        private Long cityId;
        private String cityName;
        private String title;
        private String poiType;
        private String summary;
        private String ticketInfo;
        private String openHoursStatus;
        private String closedRulesJson;
        private Double latitude;
        private Double longitude;

        public Long getPoiId() { return poiId; }
        public void setPoiId(Long poiId) { this.poiId = poiId; }
        public Long getCityId() { return cityId; }
        public void setCityId(Long cityId) { this.cityId = cityId; }
        public String getCityName() { return cityName; }
        public void setCityName(String cityName) { this.cityName = cityName; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public String getPoiType() { return poiType; }
        public void setPoiType(String poiType) { this.poiType = poiType; }
        public String getSummary() { return summary; }
        public void setSummary(String summary) { this.summary = summary; }
        public String getTicketInfo() { return ticketInfo; }
        public void setTicketInfo(String ticketInfo) { this.ticketInfo = ticketInfo; }
        public String getOpenHoursStatus() { return openHoursStatus; }
        public void setOpenHoursStatus(String openHoursStatus) { this.openHoursStatus = openHoursStatus; }
        public String getClosedRulesJson() { return closedRulesJson; }
        public void setClosedRulesJson(String closedRulesJson) { this.closedRulesJson = closedRulesJson; }
        public Double getLatitude() { return latitude; }
        public void setLatitude(Double latitude) { this.latitude = latitude; }
        public Double getLongitude() { return longitude; }
        public void setLongitude(Double longitude) { this.longitude = longitude; }
    }

    @Select("""
            SELECT e.id AS poiId,
                   e.city_id AS cityId,
                   e.city_name AS cityName,
                   e.title AS title,
                   e.poi_type AS poiType,
                   e.summary AS summary,
                   e.ticket_info AS ticketInfo,
                   e.open_hours_status AS openHoursStatus,
                   e.closed_rules_json AS closedRulesJson,
                   e.latitude AS latitude,
                   e.longitude AS longitude
            FROM kb_city_guide_entry e
            WHERE e.enabled = TRUE
              AND e.category <> 'HOTEL_ZONE'
            ORDER BY e.base_score DESC
            """)
    List<PoiFactRow> findAllActivePoiFacts();

    @Select("""
            SELECT e.id AS poiId,
                   e.city_id AS cityId,
                   e.city_name AS cityName,
                   e.anchor_name AS anchorName,
                   e.title AS title,
                   e.summary AS summary,
                   e.category AS category,
                   e.poi_type AS poiType,
                   e.latitude AS latitude,
                   e.longitude AS longitude,
                   e.base_score AS baseScore,
                   (e.is_route_anchor = 1) AS isRouteAnchor
            FROM kb_city_guide_entry e
            WHERE e.enabled = TRUE
              AND e.city_name IS NOT NULL
              AND (e.anchor_name = #{kw}
                   OR e.title = #{kw}
                   OR e.anchor_name LIKE CONCAT('%', #{kw}, '%')
                   OR e.title LIKE CONCAT('%', #{kw}, '%'))
            ORDER BY CASE WHEN e.anchor_name = #{kw} OR e.title = #{kw} THEN 0
                          WHEN e.is_route_anchor = 1 THEN 1
                          ELSE 2 END,
                     e.base_score DESC
            LIMIT #{limit}
            """)
    List<PoiSearchRow> findPoiCandidatesByTitleOrAnchor(@Param("kw") String kw, @Param("limit") int limit);

    @Select("""
            SELECT e.city_name
            FROM kb_city_guide_entry e
            WHERE e.enabled = TRUE
              AND e.city_name IS NOT NULL
              AND (e.anchor_name = #{kw} OR e.title LIKE CONCAT('%', #{kw}, '%'))
            ORDER BY CASE WHEN e.anchor_name = #{kw} OR e.title = #{kw} THEN 0
                          WHEN e.title LIKE CONCAT(#{kw}, '%') THEN 1
                          ELSE 2 END,
                     e.base_score DESC
            LIMIT 1
            """)
    String findCityNameByPoiKeyword(@Param("kw") String kw);

    @Select("""
            SELECT e.city_id AS cityId,
                   e.id AS poiId,
                   e.title AS poiTitle,
                   e.base_score AS baseScore,
                   t.tag_code AS tagCode,
                   t.polarity AS polarity,
                   r.base_weight AS relWeight,
                   t.default_score_delta AS defaultWeight,
                   t.decay_half_life_days AS decayHalfLifeDays,
                   r.last_refreshed_at AS lastRefreshedAt,
                   r.note AS note
            FROM kb_city_guide_entry e
            JOIN kb_poi_tag_rel r ON r.poi_id = e.id
            JOIN kb_tag_dict t ON t.id = r.tag_id
            WHERE e.enabled = TRUE
              AND e.city_id = #{cityId}
              AND t.enabled = TRUE
              AND (r.valid_from IS NULL OR r.valid_from <= CURRENT_DATE)
              AND (r.valid_until IS NULL OR r.valid_until >= CURRENT_DATE)
            """)
    List<PoiHeatRow> findActivePoiHeatRowsByCity(@Param("cityId") Long cityId);

    class ScenicAnchorRow {
        private Long poiId;
        private Long cityId;
        private String cityName;
        private String anchorName;
        private String title;
        private Double latitude;
        private Double longitude;
        private BigDecimal baseScore;

        public Long getPoiId() { return poiId; }
        public void setPoiId(Long poiId) { this.poiId = poiId; }
        public Long getCityId() { return cityId; }
        public void setCityId(Long cityId) { this.cityId = cityId; }
        public String getCityName() { return cityName; }
        public void setCityName(String cityName) { this.cityName = cityName; }
        public String getAnchorName() { return anchorName; }
        public void setAnchorName(String anchorName) { this.anchorName = anchorName; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public Double getLatitude() { return latitude; }
        public void setLatitude(Double latitude) { this.latitude = latitude; }
        public Double getLongitude() { return longitude; }
        public void setLongitude(Double longitude) { this.longitude = longitude; }
        public BigDecimal getBaseScore() { return baseScore; }
        public void setBaseScore(BigDecimal baseScore) { this.baseScore = baseScore; }
    }

    @Select("""
            SELECT e.id AS poiId,
                   e.city_id AS cityId,
                   e.city_name AS cityName,
                   COALESCE(NULLIF(e.anchor_name, ''), e.title) AS anchorName,
                   e.title AS title,
                   e.latitude AS latitude,
                   e.longitude AS longitude,
                   e.base_score AS baseScore
            FROM kb_city_guide_entry e
            WHERE e.enabled = TRUE
              AND e.is_route_anchor = 1
              AND (e.anchor_name = #{kw}
                   OR e.anchor_name LIKE CONCAT('%', #{kw}, '%')
                   OR e.title LIKE CONCAT('%', #{kw}, '%'))
            ORDER BY CASE WHEN e.anchor_name = #{kw} THEN 0
                          WHEN e.anchor_name LIKE CONCAT('%', #{kw}, '%') THEN 1
                          ELSE 2 END,
                     e.base_score DESC
            LIMIT #{limit}
            """)
    List<ScenicAnchorRow> findRouteAnchorCandidatesByKeyword(@Param("kw") String kw, @Param("limit") int limit);

    @Select("""
            SELECT e.id AS poiId,
                   e.city_id AS cityId,
                   e.city_name AS cityName,
                   COALESCE(NULLIF(e.anchor_name, ''), e.title) AS anchorName,
                   e.title AS title,
                   e.latitude AS latitude,
                   e.longitude AS longitude,
                   e.base_score AS baseScore
            FROM kb_city_guide_entry e
            WHERE e.enabled = TRUE
              AND e.is_route_anchor = 1
              AND (e.anchor_name = #{kw}
                   OR e.anchor_name LIKE CONCAT('%', #{kw}, '%')
                   OR e.title LIKE CONCAT('%', #{kw}, '%'))
            ORDER BY CASE WHEN e.anchor_name = #{kw} THEN 0
                          WHEN e.anchor_name LIKE CONCAT('%', #{kw}, '%') THEN 1
                          ELSE 2 END,
                     e.base_score DESC
            LIMIT 1
            """)
    ScenicAnchorRow findRouteAnchorByKeyword(@Param("kw") String kw);

    @Select("""
            SELECT e.id AS poiId,
                   e.city_id AS cityId,
                   e.city_name AS cityName,
                   COALESCE(NULLIF(e.anchor_name, ''), e.title) AS anchorName,
                   e.title AS title,
                   e.latitude AS latitude,
                   e.longitude AS longitude,
                   e.base_score AS baseScore
            FROM kb_city_guide_entry e
            WHERE e.enabled = TRUE
              AND e.is_route_anchor = 1
            ORDER BY e.base_score DESC
            """)
    List<ScenicAnchorRow> findAllRouteAnchors();

    class PoiSearchRow {
        private Long poiId;
        private Long cityId;
        private String cityName;
        private String anchorName;
        private String title;
        private String summary;
        private String category;
        private String poiType;
        private Double latitude;
        private Double longitude;
        private BigDecimal baseScore;
        private Boolean isRouteAnchor;

        public Long getPoiId() { return poiId; }
        public void setPoiId(Long poiId) { this.poiId = poiId; }
        public Long getCityId() { return cityId; }
        public void setCityId(Long cityId) { this.cityId = cityId; }
        public String getCityName() { return cityName; }
        public void setCityName(String cityName) { this.cityName = cityName; }
        public String getAnchorName() { return anchorName; }
        public void setAnchorName(String anchorName) { this.anchorName = anchorName; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public String getSummary() { return summary; }
        public void setSummary(String summary) { this.summary = summary; }
        public String getCategory() { return category; }
        public void setCategory(String category) { this.category = category; }
        public String getPoiType() { return poiType; }
        public void setPoiType(String poiType) { this.poiType = poiType; }
        public Double getLatitude() { return latitude; }
        public void setLatitude(Double latitude) { this.latitude = latitude; }
        public Double getLongitude() { return longitude; }
        public void setLongitude(Double longitude) { this.longitude = longitude; }
        public BigDecimal getBaseScore() { return baseScore; }
        public void setBaseScore(BigDecimal baseScore) { this.baseScore = baseScore; }
        public Boolean getIsRouteAnchor() { return isRouteAnchor; }
        public void setIsRouteAnchor(Boolean isRouteAnchor) { this.isRouteAnchor = isRouteAnchor; }
    }

    @Select("""
            SELECT e.id AS poiId,
                   e.city_id AS cityId,
                   e.city_name AS cityName,
                   e.anchor_name AS anchorName,
                   e.title AS title,
                   e.summary AS summary,
                   e.category AS category,
                   e.poi_type AS poiType,
                   e.latitude AS latitude,
                   e.longitude AS longitude,
                   e.base_score AS baseScore,
                   (e.is_route_anchor = 1) AS isRouteAnchor
            FROM kb_city_guide_entry e
            WHERE e.enabled = TRUE
              AND (e.anchor_name LIKE CONCAT('%', #{kw}, '%')
                   OR e.title LIKE CONCAT('%', #{kw}, '%')
                   OR e.summary LIKE CONCAT('%', #{kw}, '%'))
            ORDER BY CASE WHEN e.anchor_name = #{kw} OR e.title = #{kw} THEN 0
                          WHEN e.is_route_anchor = 1 AND (e.anchor_name LIKE CONCAT('%', #{kw}, '%') OR e.title LIKE CONCAT('%', #{kw}, '%')) THEN 1
                          WHEN e.title LIKE CONCAT('%', #{kw}, '%') THEN 2
                          ELSE 3 END,
                     e.base_score DESC
            LIMIT #{limit}
            """)
    List<PoiSearchRow> searchEnabledPoisByKeyword(@Param("kw") String kw, @Param("limit") int limit);
}
