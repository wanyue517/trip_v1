package com.qinglv.trip.common.error;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum ErrorCode {
    BAD_REQUEST(40001, HttpStatus.BAD_REQUEST, "请求参数不合法"),
    UNAUTHORIZED(40100, HttpStatus.UNAUTHORIZED, "请先登录后再操作"),
    TOKEN_EXPIRED(40101, HttpStatus.UNAUTHORIZED, "登录凭证已过期"),
    FORBIDDEN(40301, HttpStatus.FORBIDDEN, "无权限访问该资源"),
    NOT_FOUND(40401, HttpStatus.NOT_FOUND, "请求的资源不存在"),
    VERSION_CONFLICT(40901, HttpStatus.CONFLICT, "行程版本已更新，请刷新后重试"),
    IDEMPOTENCY_CONFLICT(40902, HttpStatus.CONFLICT, "重复请求与历史参数不一致"),
    HARD_CONSTRAINT_CONFLICT(42201, HttpStatus.UNPROCESSABLE_ENTITY, "行程条件存在冲突，请调整后重试"),
    BOOKING_LOCKED(42202, HttpStatus.UNPROCESSABLE_ENTITY, "已锁定预订不可自动修改"),
    QUOTA_EXCEEDED(42901, HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁或已达今日额度"),
    INTERNAL_ERROR(50000, HttpStatus.INTERNAL_SERVER_ERROR, "服务暂时开小差了，请稍后重试"),
    PROVIDER_UNAVAILABLE(50301, HttpStatus.SERVICE_UNAVAILABLE, "外部规划服务暂不可用"),
    MAP_QUOTA_EXCEEDED(50302, HttpStatus.SERVICE_UNAVAILABLE, "地图服务配额不足");

    private final int code;
    private final HttpStatus httpStatus;
    private final String defaultMessage;

    ErrorCode(int code, HttpStatus httpStatus, String defaultMessage) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }
}
