package com.qinglv.trip.memory.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.memory.service.SocialMomentService;
import lombok.RequiredArgsConstructor;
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
@RequestMapping("/api/v1/admin/social")
@RequiredArgsConstructor
public class AdminSocialController {

    private final SocialMomentService socialMomentService;

    @GetMapping("/posts")
    public R<List<Map<String, Object>>> listPosts(@RequestParam(defaultValue = "ALL") String status,
                                                  @RequestParam(required = false) String cityName,
                                                  @RequestParam(required = false) String keyword,
                                                  @RequestParam(defaultValue = "60") int limit) {
        return R.ok(socialMomentService.adminListPosts(status, cityName, keyword, limit));
    }

    @PatchMapping("/posts/{id}/status")
    public R<Void> updatePostStatus(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        socialMomentService.adminUpdatePostStatus(id,
                body.get("status") != null ? String.valueOf(body.get("status")) : null);
        return R.ok();
    }

    @GetMapping("/reports")
    public R<List<Map<String, Object>>> listReports(@RequestParam(defaultValue = "PENDING") String status,
                                                    @RequestParam(defaultValue = "60") int limit) {
        return R.ok(socialMomentService.adminListReports(status, limit));
    }

    @PostMapping("/reports/{id}/handle")
    public R<Void> handleReport(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        String action = body.get("action") != null ? String.valueOf(body.get("action")) : "IGNORE";
        String note = body.get("reviewNote") != null ? String.valueOf(body.get("reviewNote")) : null;
        socialMomentService.adminHandleReport(id, action, note);
        return R.ok();
    }

    @PostMapping("/posts/{id}/promote-image")
    public R<Map<String, Object>> promotePostImage(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        String target = body != null && body.get("target") != null ? String.valueOf(body.get("target")) : "CITY";
        return R.ok(socialMomentService.adminPromotePostImage(id, target));
    }
}
