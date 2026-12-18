package com.qinglv.trip.common.error;

import com.qinglv.trip.common.api.R;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionHandler {

    private final ObjectProvider<ServerErrorRecorder> errorRecorderProvider;

    @ExceptionHandler(BizException.class)
    public ResponseEntity<R<Object>> handleBizException(BizException ex) {
        ErrorCode errorCode = ex.getErrorCode();
        return ResponseEntity.status(errorCode.getHttpStatus())
                .body(R.fail(errorCode, ex.getMessage(), ex.getDetails()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<R<Void>> handleValidation(MethodArgumentNotValidException ex) {
        String msg = ex.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .collect(Collectors.joining("；"));
        if (msg.isBlank()) {
            msg = ErrorCode.BAD_REQUEST.getDefaultMessage();
        }
        return ResponseEntity.badRequest().body(R.fail(ErrorCode.BAD_REQUEST, msg));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<R<Void>> handleConstraint(ConstraintViolationException ex) {
        return ResponseEntity.badRequest().body(R.fail(ErrorCode.BAD_REQUEST, ex.getMessage()));
    }

    @ExceptionHandler({MaxUploadSizeExceededException.class, MultipartException.class})
    public ResponseEntity<R<Void>> handleMultipart(Exception ex, HttpServletRequest request) {
        String path = request != null ? request.getRequestURI() : null;
        log.warn("Multipart upload rejected on {}: {}", path, ex.getMessage());
        boolean sizeExceeded = ex instanceof MaxUploadSizeExceededException
                || (ex.getMessage() != null && ex.getMessage().toLowerCase().contains("size"));
        String userMsg = sizeExceeded ? "上传文件超出服务器大小限制，请压缩后重试" : "文件上传解析失败，请重试";
        recordError("STORAGE", sizeExceeded ? "UPLOAD_SIZE_EXCEEDED" : "MULTIPART_ERROR",
                ex.getMessage(), ex, path);
        return ResponseEntity.badRequest().body(R.fail(ErrorCode.BAD_REQUEST, userMsg));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<R<Void>> handleUnexpected(Exception ex, HttpServletRequest request) {
        String path = request != null ? request.getRequestURI() : null;
        log.error("Unhandled server exception on {}", path, ex);
        recordError(resolveModule(path), ex.getClass().getSimpleName(), ex.getMessage(), ex, path);
        return ResponseEntity.internalServerError().body(R.fail(ErrorCode.INTERNAL_ERROR));
    }

    private void recordError(String module, String errorCode, String message, Throwable ex, String requestPath) {
        ServerErrorRecorder recorder = errorRecorderProvider.getIfAvailable();
        if (recorder != null) {
            recorder.recordBackendError(module, errorCode, message, ex, requestPath, null, null);
        }
    }

    private String resolveModule(String path) {
        if (path == null) return "SYSTEM";
        if (path.contains("/storage") || path.contains("/media")) return "STORAGE";
        if (path.contains("/social")) return "SOCIAL";
        if (path.contains("/conversations") || path.contains("/planning")) return "PLANNING";
        if (path.contains("/trips")) return "TRIP";
        if (path.contains("/admin")) return "ADMIN";
        if (path.contains("/auth")) return "AUTH";
        return "SYSTEM";
    }
}
