package com.qinglv.trip.memory.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.PlaceNameMatcher;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.common.util.JsonCodec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Travel Social Moments Service:
 * - Post-first, audit-later (PUBLIC posts immediately visible in City Guide feed).
 * - Strict privacy isolation: public feed ONLY returns visibility='PUBLIC' AND status='PUBLISHED'.
 * - 3-reporter auto-circuit-breaker: >= 3 unique user reports flips status to AUDITING.
 * - Supports 1..9 images or 1 short video + cover, 2-level comments, idempotent likes & bookmarks.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SocialMomentService {

    private static final int AUTO_HIDE_REPORT_THRESHOLD = 3;
    private static final Set<String> VALID_VISIBILITIES = Set.of("PUBLIC", "TRIP_MEMBERS", "PRIVATE");
    private static final Set<String> VALID_REASONS = Set.of("SPAM_AD", "INAPPROPRIATE", "FAKE_INFO", "HARASSMENT", "OTHER");

    private final JdbcTemplate jdbcTemplate;
    private final JsonCodec jsonCodec;

    @Transactional
    public Map<String, Object> createPost(Long authorId, String authorName, Map<String, Object> body) {
        String content = str(body.get("content"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> mediaList = body.get("media") instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
        if (content.isBlank() && mediaList.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "正文或图片/视频不能同时为空");
        }
        if (mediaList.size() > 9) {
            throw new BizException(ErrorCode.BAD_REQUEST, "单条动态最多附带 9 个媒体文件");
        }

        String visibility = str(body.get("visibility")).toUpperCase();
        if (!VALID_VISIBILITIES.contains(visibility)) visibility = "PUBLIC";

        String cityName = str(body.get("cityName")).replace("市", "").trim();
        Long cityId = toLong(body.get("cityId"));
        if (cityId == null && !cityName.isBlank()) {
            List<Map<String, Object>> cities = jdbcTemplate.queryForList(
                    "SELECT id, city_name FROM kb_city_profile WHERE city_name = ? LIMIT 1", cityName);
            if (!cities.isEmpty()) {
                cityId = ((Number) cities.get(0).get("id")).longValue();
                cityName = String.valueOf(cities.get(0).get("city_name"));
            }
        }

        Long tripId = toLong(body.get("tripId"));
        Long poiId = toLong(body.get("poiId"));
        String poiTitle = str(body.get("poiTitle"));
        String title = str(body.get("title"));

        String mediaType = "TEXT";
        if (!mediaList.isEmpty()) {
            boolean hasVideo = mediaList.stream().anyMatch(m -> "VIDEO".equalsIgnoreCase(str(m.get("mediaType"))));
            mediaType = hasVideo ? "VIDEO" : "IMAGE";
        }

        Long postId = IdGenerator.nextId();
        String displayAuthor = (authorName != null && !authorName.isBlank()) ? authorName : ("旅友" + (authorId % 10000));

        jdbcTemplate.update("""
                INSERT INTO social_post
                  (id, author_id, author_name, trip_id, city_id, city_name, poi_id, poi_title_snapshot,
                   title, content, media_type, visibility, status, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PUBLISHED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """,
                postId, authorId, displayAuthor, tripId, cityId,
                cityName.isBlank() ? null : cityName,
                poiId, poiTitle.isBlank() ? null : poiTitle,
                title.isBlank() ? null : title,
                content, mediaType, visibility);

        int idx = 0;
        for (Map<String, Object> m : mediaList) {
            String url = str(m.get("mediaUrl"));
            if (url.isBlank()) continue;
            jdbcTemplate.update("""
                    INSERT INTO social_post_media
                      (id, post_id, media_asset_id, media_type, media_url, cover_url, width, height, duration_sec, sort_order)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    IdGenerator.nextId(), postId, toLong(m.get("assetId")),
                    "VIDEO".equalsIgnoreCase(str(m.get("mediaType"))) ? "VIDEO" : "IMAGE",
                    url,
                    emptyToNull(str(m.get("coverUrl"))),
                    toInt(m.get("width")), toInt(m.get("height")), toInt(m.get("durationSec")),
                    idx++);
        }

        // Auto-mark matching PENDING plan_item in this trip as VISITED when user publishes a spot-tagged moment
        if (tripId != null && !poiTitle.isBlank()) {
            try {
                jdbcTemplate.update("""
                        UPDATE plan_item
                        SET status = 'VISITED',
                            visited_at = CURRENT_TIMESTAMP,
                            visit_source = 'MOMENT',
                            locked = TRUE
                        WHERE status = 'PENDING'
                          AND title = ?
                          AND day_plan_id IN (
                              SELECT dp.id
                              FROM day_plan dp
                              JOIN trip t ON t.current_version_id = dp.trip_version_id
                              WHERE t.id = ? AND t.owner_id = ?
                          )
                        """, poiTitle, tripId, authorId);
            } catch (Exception ignored) {
                // Never block moment publishing if itinerary sync fails
            }
        }

        return getPostDetail(authorId, postId);
    }

    public List<Map<String, Object>> listPublicFeed(Long viewerId, String cityName, Long cityId, String poiTitle, Long cursorId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 30));
        StringBuilder sql = new StringBuilder("""
                SELECT * FROM social_post
                WHERE visibility = 'PUBLIC' AND status = 'PUBLISHED'
                """);
        List<Object> args = new ArrayList<>();
        if (cityId != null) {
            sql.append(" AND city_id = ?");
            args.add(cityId);
        } else if (cityName != null && !cityName.isBlank()) {
            sql.append(" AND city_name = ?");
            args.add(cityName.replace("市", "").trim());
        }
        if (poiTitle != null && !poiTitle.isBlank()) {
            sql.append(" AND poi_title_snapshot LIKE ?");
            args.add("%" + poiTitle.trim() + "%");
        }
        if (cursorId != null) {
            sql.append(" AND id < ?");
            args.add(cursorId);
        }
        int sqlLimit = (poiTitle != null && !poiTitle.isBlank()) ? Math.min(safeLimit * 3, 90) : safeLimit;
        sql.append(" ORDER BY created_at DESC, id DESC LIMIT ?");
        args.add(sqlLimit);

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql.toString(), args.toArray());
        if (poiTitle != null && !poiTitle.isBlank() && !rows.isEmpty()) {
            String kw = poiTitle.trim();
            List<Map<String, Object>> strict = rows.stream()
                    .filter(r -> {
                        String snap = r.get("poi_title_snapshot") != null ? String.valueOf(r.get("poi_title_snapshot")) : "";
                        String rowCity = r.get("city_name") != null ? String.valueOf(r.get("city_name")) : cityName;
                        return PlaceNameMatcher.match(kw, snap, null, rowCity, null).isStrictMatch();
                    })
                    .limit(safeLimit)
                    .toList();
            rows = !strict.isEmpty() ? strict : rows.stream().limit(safeLimit).toList();
        }
        return enrichPosts(rows, viewerId);
    }

    public List<Map<String, Object>> listDiscoverFeed(Long viewerId, String postType, Long cursorId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 30));
        StringBuilder sql = new StringBuilder("""
                SELECT * FROM social_post
                WHERE visibility = 'PUBLIC' AND status = 'PUBLISHED'
                """);
        List<Object> args = new ArrayList<>();
        if (postType != null && !postType.isBlank() && !"ALL".equalsIgnoreCase(postType)) {
            if ("TRIP".equalsIgnoreCase(postType)) {
                sql.append(" AND post_type IN ('TRIP_FULL', 'TRIP_PLAN')");
            } else {
                sql.append(" AND post_type = ?");
                args.add(postType.trim().toUpperCase());
            }
        }
        if (cursorId != null) {
            sql.append(" AND id < ?");
            args.add(cursorId);
        }
        sql.append(" ORDER BY created_at DESC, id DESC LIMIT ?");
        args.add(safeLimit);

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql.toString(), args.toArray());
        return enrichPosts(rows, viewerId);
    }

    public List<Map<String, Object>> listMyPosts(Long userId, String tab, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 50));
        List<Map<String, Object>> rows;
        if ("BOOKMARKED".equalsIgnoreCase(tab)) {
            rows = jdbcTemplate.queryForList("""
                    SELECT p.* FROM social_post p
                    INNER JOIN social_post_interaction i ON i.post_id = p.id
                    WHERE i.user_id = ? AND i.action_type = 'BOOKMARK'
                      AND p.status = 'PUBLISHED'
                      AND (p.visibility = 'PUBLIC' OR p.author_id = ?)
                    ORDER BY i.created_at DESC LIMIT ?
                    """, userId, userId, safeLimit);
        } else {
            rows = jdbcTemplate.queryForList("""
                    SELECT * FROM social_post
                    WHERE author_id = ? AND status <> 'DELETED'
                    ORDER BY created_at DESC LIMIT ?
                    """, userId, safeLimit);
        }
        return enrichPosts(rows, userId);
    }

    public Map<String, Object> getPostDetail(Long viewerId, Long postId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("SELECT * FROM social_post WHERE id = ? LIMIT 1", postId);
        if (rows.isEmpty()) throw new BizException(ErrorCode.NOT_FOUND, "动态不存在");
        Map<String, Object> row = rows.get(0);
        String status = String.valueOf(row.get("status"));
        String visibility = String.valueOf(row.get("visibility"));
        Long authorId = ((Number) row.get("author_id")).longValue();

        if ("DELETED".equals(status) || (!"PUBLISHED".equals(status) && !authorId.equals(viewerId))) {
            throw new BizException(ErrorCode.NOT_FOUND, "该动态已不可见");
        }
        if ("PRIVATE".equals(visibility) && !authorId.equals(viewerId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "该动态为仅作者可见");
        }
        return enrichPosts(List.of(row), viewerId).get(0);
    }

    @Transactional
    public void deleteMyPost(Long userId, Long postId) {
        int updated = jdbcTemplate.update(
                "UPDATE social_post SET status = 'DELETED', updated_at = CURRENT_TIMESTAMP WHERE id = ? AND author_id = ?",
                postId, userId);
        if (updated == 0) throw new BizException(ErrorCode.FORBIDDEN, "无权删除该动态");
    }

    @Transactional
    public void updateVisibility(Long userId, Long postId, String visibility) {
        String v = visibility == null ? "" : visibility.trim().toUpperCase();
        if (!VALID_VISIBILITIES.contains(v)) throw new BizException(ErrorCode.BAD_REQUEST, "无效可见性");
        int updated = jdbcTemplate.update(
                "UPDATE social_post SET visibility = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ? AND author_id = ?",
                v, postId, userId);
        if (updated == 0) throw new BizException(ErrorCode.FORBIDDEN, "无权修改该动态");
    }

    @Transactional
    public Map<String, Object> toggleInteraction(Long userId, Long postId, String actionType, boolean enable) {
        String col = "BOOKMARK".equals(actionType) ? "bookmark_count" : "like_count";
        Integer exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM social_post_interaction WHERE post_id = ? AND user_id = ? AND action_type = ?",
                Integer.class, postId, userId, actionType);
        boolean already = exists != null && exists > 0;
        if (enable && !already) {
            jdbcTemplate.update(
                    "INSERT INTO social_post_interaction (id, post_id, user_id, action_type, created_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)",
                    IdGenerator.nextId(), postId, userId, actionType);
            jdbcTemplate.update("UPDATE social_post SET " + col + " = " + col + " + 1 WHERE id = ?", postId);
        } else if (!enable && already) {
            jdbcTemplate.update(
                    "DELETE FROM social_post_interaction WHERE post_id = ? AND user_id = ? AND action_type = ?",
                    postId, userId, actionType);
            jdbcTemplate.update("UPDATE social_post SET " + col + " = CASE WHEN " + col + " > 0 THEN " + col + " - 1 ELSE 0 END WHERE id = ?", postId);
        }
        Integer count = jdbcTemplate.queryForObject("SELECT " + col + " FROM social_post WHERE id = ?", Integer.class, postId);
        return Map.of("active", enable, "count", count != null ? count : 0);
    }

    public List<Map<String, Object>> listComments(Long postId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT id, post_id, author_id, author_name, root_comment_id, reply_to_user_id, reply_to_name,
                       content, like_count, created_at
                FROM social_post_comment
                WHERE post_id = ? AND status = 'PUBLISHED'
                ORDER BY created_at ASC, id ASC
                """, postId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", String.valueOf(r.get("id")));
            m.put("postId", String.valueOf(r.get("post_id")));
            m.put("authorId", String.valueOf(r.get("author_id")));
            m.put("authorName", r.get("author_name"));
            m.put("rootCommentId", r.get("root_comment_id") != null ? String.valueOf(r.get("root_comment_id")) : null);
            m.put("replyToName", r.get("reply_to_name"));
            m.put("content", r.get("content"));
            m.put("likeCount", r.get("like_count"));
            m.put("createdAt", r.get("created_at") != null ? r.get("created_at").toString() : null);
            out.add(m);
        }
        return out;
    }

    @Transactional
    public Map<String, Object> addComment(Long authorId, String authorName, Long postId, Map<String, Object> body) {
        String content = str(body.get("content"));
        if (content.isBlank()) throw new BizException(ErrorCode.BAD_REQUEST, "评论内容不能为空");
        Long rootCommentId = toLong(body.get("rootCommentId"));
        Long replyToUserId = toLong(body.get("replyToUserId"));
        String replyToName = emptyToNull(str(body.get("replyToName")));
        Long cid = IdGenerator.nextId();
        String displayAuthor = (authorName != null && !authorName.isBlank()) ? authorName : ("旅友" + (authorId % 10000));

        jdbcTemplate.update("""
                INSERT INTO social_post_comment
                  (id, post_id, author_id, author_name, root_comment_id, reply_to_user_id, reply_to_name, content, status, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PUBLISHED', CURRENT_TIMESTAMP)
                """, cid, postId, authorId, displayAuthor, rootCommentId, replyToUserId, replyToName, content);
        jdbcTemplate.update("UPDATE social_post SET comment_count = comment_count + 1 WHERE id = ?", postId);

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", String.valueOf(cid));
        m.put("postId", String.valueOf(postId));
        m.put("authorId", String.valueOf(authorId));
        m.put("authorName", displayAuthor);
        m.put("rootCommentId", rootCommentId != null ? String.valueOf(rootCommentId) : null);
        m.put("replyToName", replyToName);
        m.put("content", content);
        m.put("likeCount", 0);
        return m;
    }

    @Transactional
    public Map<String, Object> submitReport(Long reporterId, String targetType, Long targetId, String reasonCode, String reasonDetail) {
        String type = "COMMENT".equalsIgnoreCase(targetType) ? "COMMENT" : "POST";
        String reason = reasonCode != null && VALID_REASONS.contains(reasonCode.toUpperCase()) ? reasonCode.toUpperCase() : "OTHER";

        Integer dup = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM social_report WHERE target_type = ? AND target_id = ? AND reporter_id = ?",
                Integer.class, type, targetId, reporterId);
        if (dup != null && dup > 0) {
            return Map.of("reported", true, "autoHidden", false, "message", "您已举报过该内容，我们将尽快核查");
        }

        jdbcTemplate.update("""
                INSERT INTO social_report (id, target_type, target_id, reporter_id, reason_code, reason_detail, status, created_at)
                VALUES (?, ?, ?, ?, ?, ?, 'PENDING', CURRENT_TIMESTAMP)
                """, IdGenerator.nextId(), type, targetId, reporterId, reason, emptyToNull(reasonDetail));

        String table = "POST".equals(type) ? "social_post" : "social_post_comment";
        jdbcTemplate.update("UPDATE " + table + " SET report_count = report_count + 1 WHERE id = ?", targetId);
        Integer totalReports = jdbcTemplate.queryForObject("SELECT report_count FROM " + table + " WHERE id = ?", Integer.class, targetId);

        boolean autoHidden = totalReports != null && totalReports >= AUTO_HIDE_REPORT_THRESHOLD;
        if (autoHidden) {
            jdbcTemplate.update("UPDATE " + table + " SET status = 'AUDITING' WHERE id = ? AND status = 'PUBLISHED'", targetId);
        }
        return Map.of(
                "reported", true,
                "autoHidden", autoHidden,
                "message", autoHidden ? "已收到举报，该内容已自动进入审核保护状态" : "已收到举报，管理员将尽快核查"
        );
    }

    // ==================== Admin Moderation ====================

    public List<Map<String, Object>> adminListPosts(String status, String cityName, String keyword, int limit) {
        StringBuilder sql = new StringBuilder("SELECT * FROM social_post WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            sql.append(" AND status = ?");
            args.add(status.toUpperCase());
        }
        if (cityName != null && !cityName.isBlank()) {
            sql.append(" AND city_name LIKE ?");
            args.add("%" + cityName.trim() + "%");
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (content LIKE ? OR title LIKE ? OR poi_title_snapshot LIKE ?)");
            String k = "%" + keyword.trim() + "%";
            args.add(k);
            args.add(k);
            args.add(k);
        }
        sql.append(" ORDER BY created_at DESC LIMIT ?");
        args.add(Math.max(1, Math.min(limit, 100)));
        return enrichPosts(jdbcTemplate.queryForList(sql.toString(), args.toArray()), null);
    }

    @Transactional
    public void adminUpdatePostStatus(Long postId, String status) {
        String st = status == null ? "" : status.trim().toUpperCase();
        if (!Set.of("PUBLISHED", "AUDITING", "HIDDEN", "DELETED").contains(st)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "无效状态");
        }
        jdbcTemplate.update("UPDATE social_post SET status = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?", st, postId);
    }

    public List<Map<String, Object>> adminListReports(String status, int limit) {
        StringBuilder sql = new StringBuilder("SELECT * FROM social_report WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            sql.append(" AND status = ?");
            args.add(status.toUpperCase());
        }
        sql.append(" ORDER BY created_at DESC LIMIT ?");
        args.add(Math.max(1, Math.min(limit, 100)));
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql.toString(), args.toArray());
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", String.valueOf(r.get("id")));
            m.put("targetType", r.get("target_type"));
            m.put("targetId", String.valueOf(r.get("target_id")));
            m.put("reporterId", String.valueOf(r.get("reporter_id")));
            m.put("reasonCode", r.get("reason_code"));
            m.put("reasonDetail", r.get("reason_detail"));
            m.put("status", r.get("status"));
            m.put("reviewNote", r.get("review_note"));
            m.put("createdAt", r.get("created_at") != null ? r.get("created_at").toString() : null);
            out.add(m);
        }
        return out;
    }

    @Transactional
    public void adminHandleReport(Long reportId, String action, String reviewNote) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("SELECT * FROM social_report WHERE id = ? LIMIT 1", reportId);
        if (rows.isEmpty()) throw new BizException(ErrorCode.NOT_FOUND, "举报记录不存在");
        Map<String, Object> r = rows.get(0);
        String targetType = String.valueOf(r.get("target_type"));
        Long targetId = ((Number) r.get("target_id")).longValue();
        String table = "POST".equals(targetType) ? "social_post" : "social_post_comment";

        String nextReportStatus;
        if ("HIDE_TARGET".equalsIgnoreCase(action)) {
            jdbcTemplate.update("UPDATE " + table + " SET status = 'HIDDEN' WHERE id = ?", targetId);
            nextReportStatus = "RESOLVED_HIDE";
        } else if ("RESTORE_TARGET".equalsIgnoreCase(action)) {
            jdbcTemplate.update("UPDATE " + table + " SET status = 'PUBLISHED' WHERE id = ?", targetId);
            nextReportStatus = "RESOLVED_RESTORE";
        } else {
            nextReportStatus = "IGNORED";
        }
        jdbcTemplate.update(
                "UPDATE social_report SET status = ?, review_note = ?, reviewed_at = CURRENT_TIMESTAMP WHERE id = ?",
                nextReportStatus, emptyToNull(reviewNote), reportId);
    }

    @Transactional
    public Map<String, Object> adminPromotePostImage(Long postId, String target) {
        List<Map<String, Object>> posts = jdbcTemplate.queryForList("SELECT * FROM social_post WHERE id = ? LIMIT 1", postId);
        if (posts.isEmpty()) throw new BizException(ErrorCode.NOT_FOUND, "动态不存在");
        Map<String, Object> post = posts.get(0);

        List<Map<String, Object>> medias = jdbcTemplate.queryForList(
                "SELECT media_url, cover_url, media_type FROM social_post_media WHERE post_id = ? ORDER BY sort_order ASC LIMIT 1", postId);
        String imgUrl = null;
        if (!medias.isEmpty()) {
            Map<String, Object> m = medias.get(0);
            imgUrl = "VIDEO".equals(m.get("media_type")) ? str(m.get("cover_url")) : str(m.get("media_url"));
        }
        if (imgUrl == null || imgUrl.isBlank()) imgUrl = str(post.get("cover_url"));
        if (imgUrl.isBlank()) throw new BizException(ErrorCode.BAD_REQUEST, "该动态没有可用图片");

        String cityName = str(post.get("city_name"));
        String poiTitle = str(post.get("poi_title_snapshot"));
        Long cityId = post.get("city_id") instanceof Number n ? n.longValue() : null;

        if ("POI".equalsIgnoreCase(target) && !poiTitle.isBlank()) {
            int updated = jdbcTemplate.update(
                    "UPDATE kb_city_guide_entry SET image_url = ?, updated_at = CURRENT_TIMESTAMP WHERE title = ? AND (city_name = ? OR ? = '')",
                    imgUrl, poiTitle, cityName, cityName);
            if (updated == 0) {
                throw new BizException(ErrorCode.NOT_FOUND, "未在景点库找到匹配景点：" + poiTitle);
            }
            return Map.of("promotedTo", "POI", "targetName", poiTitle, "imageUrl", imgUrl);
        }

        if (cityId == null && !cityName.isBlank()) {
            List<Map<String, Object>> cs = jdbcTemplate.queryForList("SELECT id FROM kb_city_profile WHERE city_name = ? LIMIT 1", cityName);
            if (!cs.isEmpty()) cityId = ((Number) cs.get(0).get("id")).longValue();
        }
        if (cityId == null) throw new BizException(ErrorCode.BAD_REQUEST, "该动态未关联城市");

        List<Map<String, Object>> cs = jdbcTemplate.queryForList(
                "SELECT city_name, cover_image_url, gallery_images_json FROM kb_city_profile WHERE id = ? LIMIT 1", cityId);
        if (cs.isEmpty()) throw new BizException(ErrorCode.NOT_FOUND, "城市不存在");
        Map<String, Object> c = cs.get(0);
        List<String> gallery = new ArrayList<>();
        String existingJson = str(c.get("gallery_images_json"));
        if (!existingJson.isBlank()) {
            try { gallery.addAll(jsonCodec.fromJson(existingJson, new TypeReference<>() {})); } catch (Exception ignored) {}
        }
        if (!gallery.contains(imgUrl)) gallery.add(0, imgUrl);
        String newCover = str(c.get("cover_image_url")).isBlank() ? imgUrl : str(c.get("cover_image_url"));
        jdbcTemplate.update(
                "UPDATE kb_city_profile SET cover_image_url = ?, gallery_images_json = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                newCover, jsonCodec.toJson(gallery), cityId);
        return Map.of("promotedTo", "CITY", "targetName", str(c.get("city_name")), "imageUrl", imgUrl, "galleryCount", gallery.size());
    }

    private List<Map<String, Object>> enrichPosts(List<Map<String, Object>> rows, Long viewerId) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Long pid = ((Number) r.get("id")).longValue();
            List<Map<String, Object>> mediaRows = jdbcTemplate.queryForList(
                    "SELECT id, media_type, media_url, cover_url, width, height, duration_sec FROM social_post_media WHERE post_id = ? ORDER BY sort_order ASC",
                    pid);
            List<Map<String, Object>> media = new ArrayList<>();
            for (Map<String, Object> mr : mediaRows) {
                Map<String, Object> mm = new LinkedHashMap<>();
                mm.put("id", String.valueOf(mr.get("id")));
                mm.put("mediaType", mr.get("media_type"));
                mm.put("mediaUrl", mr.get("media_url"));
                mm.put("coverUrl", mr.get("cover_url"));
                mm.put("width", mr.get("width"));
                mm.put("height", mr.get("height"));
                mm.put("durationSec", mr.get("duration_sec"));
                media.add(mm);
            }

            boolean liked = false;
            boolean bookmarked = false;
            if (viewerId != null) {
                List<String> acts = jdbcTemplate.queryForList(
                        "SELECT action_type FROM social_post_interaction WHERE post_id = ? AND user_id = ?",
                        String.class, pid, viewerId);
                liked = acts.contains("LIKE");
                bookmarked = acts.contains("BOOKMARK");
            }

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", String.valueOf(pid));
            item.put("postType", r.get("post_type") != null ? String.valueOf(r.get("post_type")) : "MOMENT");
            item.put("authorId", String.valueOf(r.get("author_id")));
            item.put("authorName", r.get("author_name"));
            item.put("tripId", r.get("trip_id") != null ? String.valueOf(r.get("trip_id")) : null);
            item.put("refStopNodeKey", r.get("ref_stop_node_key"));
            item.put("originCityName", r.get("origin_city_name"));
            item.put("coverUrl", r.get("cover_url"));
            item.put("summaryTag", r.get("summary_tag"));
            item.put("snapshotJson", r.get("snapshot_json"));
            item.put("forkCount", r.get("fork_count") != null ? r.get("fork_count") : 0);
            item.put("cityId", r.get("city_id") != null ? String.valueOf(r.get("city_id")) : null);
            item.put("cityName", r.get("city_name"));
            item.put("poiId", r.get("poi_id") != null ? String.valueOf(r.get("poi_id")) : null);
            item.put("poiTitle", r.get("poi_title_snapshot"));
            item.put("title", r.get("title"));
            item.put("content", r.get("content"));
            item.put("mediaType", r.get("media_type"));
            item.put("visibility", r.get("visibility"));
            item.put("likeCount", r.get("like_count"));
            item.put("commentCount", r.get("comment_count"));
            item.put("bookmarkCount", r.get("bookmark_count"));
            item.put("reportCount", r.get("report_count"));
            item.put("status", r.get("status"));
            item.put("likedByMe", liked);
            item.put("bookmarkedByMe", bookmarked);
            item.put("media", media);
            item.put("createdAt", r.get("created_at") != null ? r.get("created_at").toString() : null);
            result.add(item);
        }
        return result;
    }

    private String str(Object o) { return o == null ? "" : String.valueOf(o).trim(); }
    private String emptyToNull(String s) { return (s == null || s.isBlank()) ? null : s; }
    private Long toLong(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.longValue();
        try { return Long.parseLong(String.valueOf(o).trim()); } catch (Exception e) { return null; }
    }
    private Integer toInt(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.intValue();
        try { return Integer.parseInt(String.valueOf(o).trim()); } catch (Exception e) { return null; }
    }
}
