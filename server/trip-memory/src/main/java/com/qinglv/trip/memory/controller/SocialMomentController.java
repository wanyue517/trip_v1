package com.qinglv.trip.memory.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.AuthPrincipal;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.itinerary.vo.TripDetailVO;
import com.qinglv.trip.memory.service.SocialMomentService;
import com.qinglv.trip.memory.service.TripShareForkService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/social")
@RequiredArgsConstructor
public class SocialMomentController {

    private final SocialMomentService socialMomentService;
    private final TripShareForkService tripShareForkService;

    @GetMapping("/feed/discover")
    public R<List<Map<String, Object>>> discoverFeed(@RequestParam(required = false) String postType,
                                                     @RequestParam(required = false) Long cursorId,
                                                     @RequestParam(defaultValue = "20") int limit) {
        Long viewerId = SecurityContextHelper.currentUserIdOrNull();
        return R.ok(socialMomentService.listDiscoverFeed(viewerId, postType, cursorId, limit));
    }

    @PostMapping("/shares/trip/{tripId}")
    public R<Map<String, Object>> shareTrip(@PathVariable Long tripId,
                                            @RequestBody(required = false) Map<String, Object> body) {
        AuthPrincipal user = SecurityContextHelper.requireCurrentUser();
        return R.ok(tripShareForkService.shareTrip(user.userId(), user.username(), tripId, body != null ? body : Map.of()));
    }

    @PostMapping("/shares/city-guide")
    public R<Map<String, Object>> shareCityGuide(@RequestBody Map<String, Object> body) {
        AuthPrincipal user = SecurityContextHelper.requireCurrentUser();
        return R.ok(tripShareForkService.shareCityGuide(user.userId(), user.username(), body));
    }

    @PostMapping("/shares/{postId}/fork-options")
    public R<Map<String, Object>> previewForkOptions(@PathVariable Long postId,
                                                     @RequestBody Map<String, Object> body) {
        return R.ok(tripShareForkService.previewForkOptions(SecurityContextHelper.requireCurrentUserId(), postId, body));
    }

    @PostMapping("/shares/{postId}/fork")
    public R<TripDetailVO> forkShare(@PathVariable Long postId,
                                     @RequestBody(required = false) Map<String, Object> body) {
        return R.ok(tripShareForkService.forkShareToMyTrip(SecurityContextHelper.requireCurrentUserId(), postId, body != null ? body : Map.of()));
    }

    @PostMapping("/posts")
    public R<Map<String, Object>> createPost(@RequestBody Map<String, Object> body) {
        AuthPrincipal user = SecurityContextHelper.requireCurrentUser();
        return R.ok(socialMomentService.createPost(user.userId(), user.username(), body));
    }

    @GetMapping("/posts/public")
    public R<List<Map<String, Object>>> publicFeed(@RequestParam(required = false) String cityName,
                                                   @RequestParam(required = false) Long cityId,
                                                   @RequestParam(required = false) String poiTitle,
                                                   @RequestParam(required = false) Long cursorId,
                                                   @RequestParam(defaultValue = "10") int limit) {
        Long viewerId = SecurityContextHelper.currentUserIdOrNull();
        return R.ok(socialMomentService.listPublicFeed(viewerId, cityName, cityId, poiTitle, cursorId, limit));
    }

    @GetMapping("/posts/mine")
    public R<List<Map<String, Object>>> myPosts(@RequestParam(defaultValue = "PUBLISHED") String tab,
                                                @RequestParam(defaultValue = "30") int limit) {
        return R.ok(socialMomentService.listMyPosts(SecurityContextHelper.requireCurrentUserId(), tab, limit));
    }

    @GetMapping("/posts/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(socialMomentService.getPostDetail(SecurityContextHelper.requireCurrentUserId(), id));
    }

    @DeleteMapping("/posts/{id}")
    public R<Void> deletePost(@PathVariable Long id) {
        socialMomentService.deleteMyPost(SecurityContextHelper.requireCurrentUserId(), id);
        return R.ok();
    }

    @PatchMapping("/posts/{id}/visibility")
    public R<Void> updateVisibility(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        socialMomentService.updateVisibility(SecurityContextHelper.requireCurrentUserId(), id,
                body.get("visibility") != null ? String.valueOf(body.get("visibility")) : null);
        return R.ok();
    }

    @PostMapping("/posts/{id}/like")
    public R<Map<String, Object>> like(@PathVariable Long id) {
        return R.ok(socialMomentService.toggleInteraction(SecurityContextHelper.requireCurrentUserId(), id, "LIKE", true));
    }

    @DeleteMapping("/posts/{id}/like")
    public R<Map<String, Object>> unlike(@PathVariable Long id) {
        return R.ok(socialMomentService.toggleInteraction(SecurityContextHelper.requireCurrentUserId(), id, "LIKE", false));
    }

    @PostMapping("/posts/{id}/bookmark")
    public R<Map<String, Object>> bookmark(@PathVariable Long id) {
        return R.ok(socialMomentService.toggleInteraction(SecurityContextHelper.requireCurrentUserId(), id, "BOOKMARK", true));
    }

    @DeleteMapping("/posts/{id}/bookmark")
    public R<Map<String, Object>> unbookmark(@PathVariable Long id) {
        return R.ok(socialMomentService.toggleInteraction(SecurityContextHelper.requireCurrentUserId(), id, "BOOKMARK", false));
    }

    @GetMapping("/posts/{id}/comments")
    public R<List<Map<String, Object>>> comments(@PathVariable Long id) {
        return R.ok(socialMomentService.listComments(id));
    }

    @PostMapping("/posts/{id}/comments")
    public R<Map<String, Object>> addComment(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        AuthPrincipal user = SecurityContextHelper.requireCurrentUser();
        return R.ok(socialMomentService.addComment(user.userId(), user.username(), id, body));
    }

    @PostMapping("/reports")
    public R<Map<String, Object>> report(@RequestBody Map<String, Object> body) {
        String targetType = body.get("targetType") != null ? String.valueOf(body.get("targetType")) : "POST";
        Long targetId = Long.parseLong(String.valueOf(body.get("targetId")));
        String reasonCode = body.get("reasonCode") != null ? String.valueOf(body.get("reasonCode")) : "OTHER";
        String detail = body.get("reasonDetail") != null ? String.valueOf(body.get("reasonDetail")) : null;
        return R.ok(socialMomentService.submitReport(SecurityContextHelper.requireCurrentUserId(), targetType, targetId, reasonCode, detail));
    }
}
