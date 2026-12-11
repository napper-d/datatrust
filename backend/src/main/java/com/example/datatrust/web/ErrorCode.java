package com.example.datatrust.web;

import org.springframework.http.HttpStatus;

/**
 * 错误码与 HTTP 状态的唯一映射。新增错误码时同步 {@code docs/contracts.md} §7。
 */
public enum ErrorCode {

    INVALID_REQUEST(HttpStatus.BAD_REQUEST),
    INVALID_SUITE(HttpStatus.BAD_REQUEST),
    NOT_FOUND(HttpStatus.NOT_FOUND),
    PACK_NOT_FOUND(HttpStatus.NOT_FOUND),
    STATE_CONFLICT(HttpStatus.CONFLICT),
    CONTRACT_VIOLATION(HttpStatus.UNPROCESSABLE_ENTITY),
    INTERNAL(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
