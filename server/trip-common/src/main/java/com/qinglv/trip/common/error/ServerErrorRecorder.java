package com.qinglv.trip.common.error;

/**
 * Decoupled SPI allowing trip-common's GlobalExceptionHandler to persist
 * backend exceptions into sys_error_log (implemented by ErrorLogService).
 */
public interface ServerErrorRecorder {

    void recordBackendError(String module, String errorCode, String message,
                            Throwable ex, String requestPath, Long conversationId, Long userId);
}
