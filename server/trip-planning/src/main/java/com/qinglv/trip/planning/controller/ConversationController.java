package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.planning.dto.CreateConversationRequest;
import com.qinglv.trip.planning.dto.PatchIntentRequest;
import com.qinglv.trip.planning.dto.SendMessageRequest;
import com.qinglv.trip.planning.service.ConversationService;
import com.qinglv.trip.planning.vo.AgentMessageVO;
import com.qinglv.trip.planning.vo.ConversationVO;
import com.qinglv.trip.planning.vo.IntentSnapshotVO;
import com.qinglv.trip.planning.vo.SendMessageResponseVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
public class ConversationController {

    private final ConversationService conversationService;

    @PostMapping("/conversations")
    public R<ConversationVO> createConversation(@RequestBody(required = false) CreateConversationRequest request) {
        return R.ok(conversationService.createConversation(SecurityContextHelper.requireCurrentUserId(), request));
    }

    @GetMapping("/conversations")
    public R<List<ConversationVO>> listConversations() {
        return R.ok(conversationService.listConversations(SecurityContextHelper.requireCurrentUserId()));
    }

    @GetMapping("/conversations/{id}/messages")
    public R<List<AgentMessageVO>> listMessages(@PathVariable("id") Long conversationId) {
        return R.ok(conversationService.listMessages(SecurityContextHelper.requireCurrentUserId(), conversationId));
    }

    @PostMapping("/conversations/{id}/messages")
    public R<SendMessageResponseVO> sendMessage(@PathVariable("id") Long conversationId,
                                                @RequestBody SendMessageRequest request) {
        return R.ok(conversationService.sendMessage(
                SecurityContextHelper.requireCurrentUserId(), conversationId, request));
    }

    @GetMapping("/conversations/{id}/intent")
    public R<IntentSnapshotVO> getLatestIntent(@PathVariable("id") Long conversationId) {
        return R.ok(conversationService.getLatestIntent(SecurityContextHelper.requireCurrentUserId(), conversationId));
    }

    @PatchMapping("/intents/{intentId}")
    public R<IntentSnapshotVO> patchIntent(@PathVariable("intentId") Long intentId,
                                           @RequestBody PatchIntentRequest request) {
        return R.ok(conversationService.patchIntent(SecurityContextHelper.requireCurrentUserId(), intentId, request));
    }
}
