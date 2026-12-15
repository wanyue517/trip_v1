package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.planning.service.AiTraceService;
import com.qinglv.trip.planning.vo.AiTurnTraceVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/ai-traces")
@RequiredArgsConstructor
public class AdminAiTraceController {

    private final AiTraceService aiTraceService;

    @GetMapping
    public R<List<AiTurnTraceVO>> listTraces(
            @RequestParam(value = "conversationId", required = false) Long conversationId,
            @RequestParam(value = "intentMode", required = false) String intentMode,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "limit", defaultValue = "50") int limit) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(aiTraceService.listTraces(conversationId, intentMode, status, keyword, limit));
    }

    @GetMapping("/{id}")
    public R<AiTurnTraceVO> getTraceDetail(@PathVariable("id") Long id) {
        SecurityContextHelper.requireCurrentUserId();
        AiTurnTraceVO vo = aiTraceService.getTraceDetail(id);
        if (vo == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "追踪记录不存在");
        }
        return R.ok(vo);
    }
}
