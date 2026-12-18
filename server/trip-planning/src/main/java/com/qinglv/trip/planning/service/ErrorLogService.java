package com.qinglv.trip.planning.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.error.ServerErrorRecorder;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.planning.domain.entity.SysErrorLog;
import com.qinglv.trip.planning.mapper.SysErrorLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class ErrorLogService implements ServerErrorRecorder {

    private final SysErrorLogMapper errorLogMapper;

    @Override
    public void recordBackendError(String module, String errorCode, String message,
                                   Throwable ex, String requestPath, Long conversationId, Long userId) {
        try {
            SysErrorLog row = new SysErrorLog();
            row.setId(IdGenerator.nextId());
            row.setSource("BACKEND");
            row.setLevel("ERROR");
            row.setModule(truncate(module != null ? module : "SYSTEM", 48));
            row.setErrorCode(truncate(errorCode, 64));
            row.setMessage(truncate(message != null && !message.isBlank()
                    ? message : (ex != null && ex.getMessage() != null ? ex.getMessage() : "未捕获后端异常"), 480));
            row.setStackTrace(ex != null ? truncate(toStackTrace(ex), 6000) : null);
            row.setRequestPath(truncate(requestPath, 250));
            row.setConversationId(conversationId);
            row.setUserId(userId);
            row.setStatus("OPEN");
            Instant now = Instant.now();
            row.setCreatedAt(now);
            row.setUpdatedAt(now);
            errorLogMapper.insert(row);
        } catch (Exception ignored) {
            log.warn("Failed to persist sys_error_log: {}", ignored.getMessage());
        }
    }

    public SysErrorLog recordClientError(Long userId, Map<String, Object> body) {
        SysErrorLog row = new SysErrorLog();
        row.setId(IdGenerator.nextId());
        row.setSource(truncate(strOr(body.get("source"), "IOS_APP"), 24));
        row.setLevel(truncate(strOr(body.get("level"), "ERROR"), 16));
        row.setModule(truncate(strOr(body.get("module"), "CLIENT_DECODE"), 48));
        row.setErrorCode(truncate(strOr(body.get("errorCode"), "CLIENT_ERR"), 64));
        row.setMessage(truncate(strOr(body.get("message"), "客户端异常"), 480));
        row.setStackTrace(truncate(strOr(body.get("stackTrace"), null), 6000));
        row.setRequestPath(truncate(strOr(body.get("requestPath"), null), 250));
        row.setConversationId(parseLongOrNull(body.get("conversationId")));
        row.setUserId(userId);
        row.setClientInfo(truncate(strOr(body.get("clientInfo"), null), 250));
        row.setStatus("OPEN");
        Instant now = Instant.now();
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        errorLogMapper.insert(row);
        return row;
    }

    public Map<String, Object> listErrorLogs(String source, String module, String status, String keyword, int limit) {
        int safeLimit = Math.max(10, Math.min(limit, 200));
        LambdaQueryWrapper<SysErrorLog> qw = new LambdaQueryWrapper<SysErrorLog>()
                .orderByDesc(SysErrorLog::getCreatedAt)
                .last("LIMIT " + safeLimit);
        if (source != null && !source.isBlank() && !"ALL".equalsIgnoreCase(source)) {
            qw.eq(SysErrorLog::getSource, source);
        }
        if (module != null && !module.isBlank() && !"ALL".equalsIgnoreCase(module)) {
            qw.eq(SysErrorLog::getModule, module);
        }
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            qw.eq(SysErrorLog::getStatus, status);
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            qw.and(w -> w.like(SysErrorLog::getMessage, kw)
                    .or().like(SysErrorLog::getRequestPath, kw)
                    .or().like(SysErrorLog::getErrorCode, kw));
        }
        List<SysErrorLog> items = errorLogMapper.selectList(qw);
        long openCount = errorLogMapper.selectCount(new LambdaQueryWrapper<SysErrorLog>().eq(SysErrorLog::getStatus, "OPEN"));
        long backendOpen = errorLogMapper.selectCount(new LambdaQueryWrapper<SysErrorLog>()
                .eq(SysErrorLog::getStatus, "OPEN").eq(SysErrorLog::getSource, "BACKEND"));
        long iosOpen = errorLogMapper.selectCount(new LambdaQueryWrapper<SysErrorLog>()
                .eq(SysErrorLog::getStatus, "OPEN").eq(SysErrorLog::getSource, "IOS_APP"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items.stream().map(this::toMap).toList());
        result.put("summary", Map.of(
                "openTotal", openCount,
                "backendOpen", backendOpen,
                "iosOpen", iosOpen,
                "returned", items.size()
        ));
        return result;
    }

    public Map<String, Object> updateStatus(Long id, String status, String resolvedNote) {
        SysErrorLog row = errorLogMapper.selectById(id);
        if (row == null) return Map.of();
        if (status != null && !status.isBlank()) {
            row.setStatus(status.trim().toUpperCase());
        }
        if (resolvedNote != null) {
            row.setResolvedNote(truncate(resolvedNote.trim(), 250));
        }
        row.setUpdatedAt(Instant.now());
        errorLogMapper.updateById(row);
        return toMap(row);
    }

    private Map<String, Object> toMap(SysErrorLog r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", String.valueOf(r.getId()));
        m.put("source", r.getSource());
        m.put("level", r.getLevel());
        m.put("module", r.getModule());
        m.put("errorCode", r.getErrorCode() != null ? r.getErrorCode() : "");
        m.put("message", r.getMessage());
        m.put("stackTrace", r.getStackTrace() != null ? r.getStackTrace() : "");
        m.put("requestPath", r.getRequestPath() != null ? r.getRequestPath() : "");
        m.put("conversationId", r.getConversationId() != null ? String.valueOf(r.getConversationId()) : "");
        m.put("userId", r.getUserId() != null ? String.valueOf(r.getUserId()) : "");
        m.put("clientInfo", r.getClientInfo() != null ? r.getClientInfo() : "");
        m.put("status", r.getStatus());
        m.put("resolvedNote", r.getResolvedNote() != null ? r.getResolvedNote() : "");
        m.put("createdAt", r.getCreatedAt() != null ? r.getCreatedAt().toString() : "");
        m.put("updatedAt", r.getUpdatedAt() != null ? r.getUpdatedAt().toString() : "");
        return m;
    }

    private String toStackTrace(Throwable ex) {
        StringWriter sw = new StringWriter();
        ex.printStackTrace(new PrintWriter(sw));
        return sw.toString();
    }

    private String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }

    private String strOr(Object o, String def) {
        if (o == null) return def;
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? def : s;
    }

    private Long parseLongOrNull(Object o) {
        if (o == null) return null;
        try {
            return Long.parseLong(String.valueOf(o).trim());
        } catch (Exception e) {
            return null;
        }
    }
}
