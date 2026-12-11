package com.example.datatrust.web.dto;

/**
 * 问题状态流转请求。
 *
 * @param status 目标状态：OPEN / FIXING / CLOSED / ACCEPTED
 * @param actor  操作者，写入 {@code issue_event.actor}
 * @param note   流转理由，写入 {@code issue_event.note}
 */
public record PatchIssueRequest(String status, String actor, String note) {
}
