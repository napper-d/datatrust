package com.example.datatrust.web;

import com.example.datatrust.config.PackNotFoundException;
import com.example.datatrust.issue.IllegalIssueTransitionException;
import com.example.datatrust.suite.InvalidSuiteException;
import com.example.datatrust.suite.MissingGoldenException;
import com.example.datatrust.web.dto.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 统一错误出口。所有错误都是 {@link ErrorResponse} 形状，前端不需要为每个接口写分支。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String TRACE_HEADER = "X-Request-Id";

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApi(ApiException ex, HttpServletRequest request) {
        return build(ex.getCode(), ex.getMessage(), ex.getDetails(), request);
    }

    @ExceptionHandler(InvalidSuiteException.class)
    public ResponseEntity<ErrorResponse> handleSuite(InvalidSuiteException ex, HttpServletRequest request) {
        return build(ErrorCode.INVALID_SUITE, ex.getMessage(), Map.of("problems", ex.getProblems()), request);
    }

    @ExceptionHandler(MissingGoldenException.class)
    public ResponseEntity<ErrorResponse> handleGolden(MissingGoldenException ex, HttpServletRequest request) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("caseId", ex.getCaseId());
        details.put("path", ex.getPath());
        return build(ErrorCode.CONTRACT_VIOLATION, ex.getMessage(), details, request);
    }

    @ExceptionHandler(PackNotFoundException.class)
    public ResponseEntity<ErrorResponse> handlePack(PackNotFoundException ex, HttpServletRequest request) {
        return build(ErrorCode.PACK_NOT_FOUND, ex.getMessage(), Map.of(), request);
    }

    @ExceptionHandler(IllegalIssueTransitionException.class)
    public ResponseEntity<ErrorResponse> handleTransition(
            IllegalIssueTransitionException ex, HttpServletRequest request) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("from", ex.getFrom());
        details.put("to", ex.getTo());
        return build(ErrorCode.STATE_CONFLICT, ex.getMessage(), details, request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, Object> fields = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(error -> fields.put(error.getField(), error.getDefaultMessage()));
        return build(ErrorCode.INVALID_REQUEST, "请求参数校验失败", Map.of("fields", fields), request);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, IllegalArgumentException.class})
    public ResponseEntity<ErrorResponse> handleBadInput(Exception ex, HttpServletRequest request) {
        return build(ErrorCode.INVALID_REQUEST, ex.getMessage(), Map.of(), request);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParam(
            MissingServletRequestParameterException ex, HttpServletRequest request) {
        return build(ErrorCode.INVALID_REQUEST, "缺少必填参数：" + ex.getParameterName(),
                Map.of("parameter", ex.getParameterName()), request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        return build(ErrorCode.INVALID_REQUEST, "参数类型错误：" + ex.getName(),
                Map.of("parameter", ex.getName()), request);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoRoute(NoResourceFoundException ex, HttpServletRequest request) {
        return build(ErrorCode.NOT_FOUND, "接口不存在：" + ex.getResourcePath(), Map.of(), request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("未预期错误 {}", request.getRequestURI(), ex);
        return build(ErrorCode.INTERNAL, "服务内部错误", Map.of(), request);
    }

    private ResponseEntity<ErrorResponse> build(
            ErrorCode code, String message, Map<String, Object> details, HttpServletRequest request) {
        String traceId = traceId(request);
        ErrorResponse body = new ErrorResponse(code.name(), message, details, traceId);
        return ResponseEntity.status(code.status()).body(body);
    }

    private static String traceId(HttpServletRequest request) {
        String header = request.getHeader(TRACE_HEADER);
        if (header != null && !header.isBlank()) {
            return header.trim();
        }
        return UUID.randomUUID().toString().substring(0, 8);
    }

    /** 供测试断言使用。 */
    static HttpStatus statusOf(ErrorCode code) {
        return code.status();
    }
}
