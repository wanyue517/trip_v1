package com.qinglv.trip.itinerary.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.itinerary.domain.entity.KbUserFeedback;
import com.qinglv.trip.itinerary.mapper.KbUserFeedbackMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class FeedbackController {

    private final KbUserFeedbackMapper feedbackMapper;

    @PostMapping("/kb/feedback")
    public R<KbUserFeedback> submitFeedback(@Valid @RequestBody SubmitFeedbackRequest request) {
        Long userId = SecurityContextHelper.requireCurrentUserId();
        KbUserFeedback fb = new KbUserFeedback();
        fb.setId(IdGenerator.nextId());
        fb.setPoiId(request.getPoiId());
        fb.setCityName(request.getCityName().trim());
        fb.setPoiTitle(request.getPoiTitle().trim());
        fb.setUserId(userId);
        fb.setFeedbackType(request.getFeedbackType().trim().toUpperCase());
        fb.setDetail(request.getDetail());
        fb.setStatus("PENDING");
        fb.setCreatedAt(Instant.now());
        feedbackMapper.insert(fb);
        return R.ok(fb);
    }

    @GetMapping("/admin/feedback")
    public R<List<KbUserFeedback>> listAdminFeedback(@RequestParam(value = "status", required = false) String status) {
        SecurityContextHelper.requireCurrentUserId();
        LambdaQueryWrapper<KbUserFeedback> wrapper = new LambdaQueryWrapper<KbUserFeedback>()
                .orderByDesc(KbUserFeedback::getCreatedAt);
        if (status != null && !status.isBlank()) {
            wrapper.eq(KbUserFeedback::getStatus, status.trim().toUpperCase());
        }
        return R.ok(feedbackMapper.selectList(wrapper));
    }

    @PatchMapping("/admin/feedback/{id}")
    public R<KbUserFeedback> reviewFeedback(@PathVariable("id") Long id, @RequestBody ReviewRequest request) {
        SecurityContextHelper.requireCurrentUserId();
        KbUserFeedback fb = feedbackMapper.selectById(id);
        if (fb == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "反馈记录不存在");
        }
        String nextStatus = "IGNORED".equalsIgnoreCase(request.getStatus()) ? "IGNORED" : "RESOLVED";
        fb.setStatus(nextStatus);
        fb.setResolvedAt(Instant.now());
        feedbackMapper.updateById(fb);
        return R.ok(fb);
    }

    @Data
    public static class SubmitFeedbackRequest {
        private Long poiId;
        @NotBlank(message = "缺少城市名")
        private String cityName;
        @NotBlank(message = "缺少景点或地点名称")
        private String poiTitle;
        @NotBlank(message = "请选择反馈类型")
        private String feedbackType; // CLOSED, HOURS_WRONG, PITFALL, LOCATION_WRONG, OTHER
        private String detail;
    }

    @Data
    public static class ReviewRequest {
        private String status; // RESOLVED or IGNORED
    }
}
