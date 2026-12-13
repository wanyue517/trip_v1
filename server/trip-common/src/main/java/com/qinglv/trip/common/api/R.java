package com.qinglv.trip.common.api;

import com.qinglv.trip.common.error.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.slf4j.MDC;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class R<T> {
    private int code;
    private String message;
    private String requestId;
    private T data;

    public static <T> R<T> ok(T data) {
        return new R<>(0, "ok", currentRequestId(), data);
    }

    public static R<Void> ok() {
        return new R<>(0, "ok", currentRequestId(), null);
    }

    public static <T> R<T> fail(ErrorCode errorCode) {
        return new R<>(errorCode.getCode(), errorCode.getDefaultMessage(), currentRequestId(), null);
    }

    public static <T> R<T> fail(ErrorCode errorCode, String message) {
        return new R<>(errorCode.getCode(), message, currentRequestId(), null);
    }

    public static <T> R<T> fail(ErrorCode errorCode, String message, T data) {
        return new R<>(errorCode.getCode(), message, currentRequestId(), data);
    }

    private static String currentRequestId() {
        String reqId = MDC.get("requestId");
        return reqId != null ? reqId : "";
    }
}
