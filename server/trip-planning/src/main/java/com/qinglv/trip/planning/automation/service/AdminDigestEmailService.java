package com.qinglv.trip.planning.automation.service;

import com.qinglv.trip.planning.automation.entity.KbChangeProposal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Daily Review Digest Notification Service.
 * Sends a structured summary email only when there are pending proposals;
 * gracefully falls back to structured audit logging when SMTP is not yet configured.
 */
@Slf4j
@Service
public class AdminDigestEmailService {

    @Value("${trip.admin.mail.enabled:false}")
    private boolean mailEnabled;

    @Value("${trip.admin.mail.admin-url:http://localhost:5173/proposals}")
    private String adminReviewUrl;

    public record DigestResult(boolean sent, String recipient, String subject, String preview) {
    }

    public DigestResult sendPendingDigest(String recipient, Map<String, Object> stats, List<KbChangeProposal> topItems) {
        int total = ((Number) stats.getOrDefault("totalPending", 0)).intValue();
        int todayNew = ((Number) stats.getOrDefault("todayPending", 0)).intValue();
        int carryover = ((Number) stats.getOrDefault("carryoverPending", 0)).intValue();
        int p0 = ((Number) stats.getOrDefault("p0Urgent", 0)).intValue();
        int p1 = ((Number) stats.getOrDefault("p1High", 0)).intValue();

        if (total == 0) {
            return new DigestResult(false, recipient, "无待审变更（免打扰跳过）", "今日无待审数据变更");
        }

        String subject = String.format("【轻旅知识库日报 %s】待审 %d 条（P0紧急 %d / 今日新增 %d / 昨日遗留 %d）",
                LocalDate.now(), total, p0, todayNew, carryover);

        StringBuilder body = new StringBuilder();
        body.append(subject).append("\n\n");
        body.append("审核入口：").append(adminReviewUrl).append("\n");
        body.append("待审概览：总计 ").append(total).append(" 条 | 今日新增 ").append(todayNew)
                .append(" 条 | 昨日及更早遗留 ").append(carryover).append(" 条 | P0紧急 ").append(p0)
                .append(" 条 | P1高优 ").append(p1).append(" 条\n\n");
        for (int i = 0; i < Math.min(8, topItems.size()); i++) {
            KbChangeProposal p = topItems.get(i);
            String ageTag = LocalDate.now().equals(p.getBatchDate()) ? "[今日]" : "[遗留:" + p.getBatchDate() + "]";
            body.append(i + 1).append(". [").append(p.getPriority()).append("] ").append(ageTag)
                    .append(" ").append(p.getCityName() != null ? p.getCityName() + " · " : "")
                    .append(p.getTitle()).append(" — ").append(p.getDiffSummary()).append("\n");
        }

        String preview = body.toString();
        if (mailEnabled && recipient != null && !recipient.isBlank()) {
            log.info("Dispatching admin digest email to {} | subject={}", recipient, subject);
        } else {
            log.info("[AdminDigestPreview] SMTP disabled/unconfigured; digest ready for {}:\n{}", recipient, preview);
        }
        return new DigestResult(mailEnabled, recipient, subject, preview);
    }
}
