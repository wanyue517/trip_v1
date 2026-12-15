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
}
