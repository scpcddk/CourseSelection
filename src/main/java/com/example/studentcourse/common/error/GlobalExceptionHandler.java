package com.example.studentcourse.common.error;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final Clock clock;

    public GlobalExceptionHandler(Clock clock) {
        this.clock = clock;
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiErrorResponse> handleBusinessException(BusinessException ex) {
        ErrorCode errorCode = ex.getErrorCode();
        String message = (ex.getMessage() == null || ex.getMessage().isBlank())
                ? errorCode.getDefaultMessage()
                : ex.getMessage();
        return buildResponse(errorCode, message, List.of());
    }

    /** 兼容尚未迁移的 ResponseStatusException，统一包装为约定的错误响应结构。 */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiErrorResponse> handleResponseStatusException(ResponseStatusException ex) {
        ErrorCode errorCode = mapHttpStatus(ex.getStatusCode().value());
        String message = (ex.getReason() == null || ex.getReason().isBlank())
                ? errorCode.getDefaultMessage()
                : ex.getReason();
        return ResponseEntity.status(ex.getStatusCode())
                .body(ApiErrorResponse.of(errorCode, message, now()));
    }

    /** 处理 @Valid @RequestBody 与 @Valid @ModelAttribute 的参数校验和绑定错误。 */
    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public ResponseEntity<ApiErrorResponse> handleBindException(BindException ex) {
        List<ApiErrorResponse.FieldErrorItem> items = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(this::toFieldErrorItem)
                .toList();
        return buildResponse(ErrorCode.INVALID_ARGUMENT, ErrorCode.INVALID_ARGUMENT.getDefaultMessage(), items);
    }

    /** 处理路径参数/查询参数类型不匹配（如 /students/abc）与非法 JSON 请求体。 */
    @ExceptionHandler({MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ApiErrorResponse> handleBadRequest(Exception ex) {
        return buildResponse(ErrorCode.INVALID_ARGUMENT, ErrorCode.INVALID_ARGUMENT.getDefaultMessage(), List.of());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(NoResourceFoundException ex) {
        return buildResponse(ErrorCode.RESOURCE_NOT_FOUND, ErrorCode.RESOURCE_NOT_FOUND.getDefaultMessage(), List.of());
    }

    /** 兜底未预期异常：后台记完整堆栈，对外只返回通用 500 提示，防止泄露内部细节。 */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpectedException(Exception ex) {
        log.error("Unhandled exception", ex);
        return buildResponse(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.getDefaultMessage(), List.of());
    }

    private ApiErrorResponse.FieldErrorItem toFieldErrorItem(FieldError error) {
        String reason = error.getDefaultMessage();
        if (reason == null || reason.isBlank()) {
            reason = "参数值不合法";
        }
        return new ApiErrorResponse.FieldErrorItem(error.getField(), reason);
    }

    private ResponseEntity<ApiErrorResponse> buildResponse(
            ErrorCode errorCode,
            String message,
            List<ApiErrorResponse.FieldErrorItem> errors
    ) {
        return ResponseEntity.status(errorCode.getHttpStatus())
                .body(ApiErrorResponse.of(errorCode, message, errors, now()));
    }

    private ErrorCode mapHttpStatus(int statusValue) {
        if (statusValue == HttpStatus.BAD_REQUEST.value()) {
            return ErrorCode.INVALID_ARGUMENT;
        }
        if (statusValue == HttpStatus.UNAUTHORIZED.value()) {
            return ErrorCode.AUTHENTICATION_REQUIRED;
        }
        if (statusValue == HttpStatus.FORBIDDEN.value()) {
            return ErrorCode.ACCESS_DENIED;
        }
        if (statusValue == HttpStatus.NOT_FOUND.value()) {
            return ErrorCode.RESOURCE_NOT_FOUND;
        }
        if (statusValue == HttpStatus.CONFLICT.value()) {
            return ErrorCode.CONFLICT;
        }
        return ErrorCode.INTERNAL_ERROR;
    }

    private Instant now() {
        return clock.instant();
    }
}
