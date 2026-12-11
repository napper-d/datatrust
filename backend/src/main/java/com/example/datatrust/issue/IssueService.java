package com.example.datatrust.issue;

import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import com.example.datatrust.web.dto.IssueEventView;
import com.example.datatrust.web.dto.IssueView;
import com.example.datatrust.web.dto.PatchIssueRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 问题台账的读与人工流转。自动建单、去重与自动关闭在第二组实现，共用 {@link IssueLifecycle}。
 */
@Service
public class IssueService {

    private final IssueRepository issues;
    private final IssueEventRepository events;
    private final ObjectMapper json;

    public IssueService(IssueRepository issues, IssueEventRepository events, ObjectMapper json) {
        this.issues = issues;
        this.events = events;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public List<IssueView> list(List<String> statuses, String caseId, String engine) {
        List<Issue> found = statuses == null || statuses.isEmpty()
                ? issues.findAllByOrderByUpdatedAtDesc()
                : issues.findByStatusInOrderByUpdatedAtDesc(statuses);
        return found.stream()
                .filter(issue -> caseId == null || caseId.equalsIgnoreCase(issue.getCaseId()))
                .filter(issue -> engine == null || engine.equalsIgnoreCase(issue.getEngine()))
                .map(this::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    public IssueView get(long id) {
        return toView(require(id));
    }

    @Transactional(readOnly = true)
    public List<IssueEventView> events(long id) {
        require(id);
        return events.findByIssueIdOrderByCreatedAtAsc(id).stream()
                .map(event -> new IssueEventView(
                        event.getId(),
                        event.getFromStatus(),
                        event.getToStatus(),
                        event.getActor(),
                        event.getNote(),
                        event.getCreatedAt()))
                .toList();
    }

    /**
     * 人工流转。同状态视为幂等（不写事件），非法流转返回 409。
     */
    @Transactional
    public IssueView patch(long id, PatchIssueRequest request) {
        if (request == null || request.status() == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "缺少 status 字段");
        }
        IssueStatus target = IssueStatus.parse(request.status())
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_REQUEST,
                        "status 只能是 OPEN / FIXING / CLOSED / ACCEPTED，收到：" + request.status()));
        Issue issue = require(id);
        IssueStatus current = IssueStatus.parse(issue.getStatus())
                .orElseThrow(() -> new ApiException(ErrorCode.INTERNAL,
                        "库里存在非法状态：" + issue.getStatus()));

        if (current == target) {
            return toView(issue);
        }
        IssueLifecycle.requireTransition(current, target);

        issue.setStatus(target.name());
        issues.save(issue);

        IssueEvent event = new IssueEvent();
        event.setIssueId(issue.getId());
        event.setFromStatus(current.name());
        event.setToStatus(target.name());
        event.setActor(normalizeActor(request.actor()));
        event.setNote(request.note());
        events.save(event);

        return toView(issue);
    }

    private Issue require(long id) {
        return issues.findById(id)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "问题不存在：" + id,
                        Map.of("issueId", id)));
    }

    private IssueView toView(Issue issue) {
        return new IssueView(
                issue.getId(),
                issue.getCaseId(),
                issue.getEngine(),
                issue.getSeverity(),
                issue.getStatus(),
                issue.getTitle(),
                issue.getContractVersion(),
                issue.getFirstSeenRun(),
                issue.getLastSeenRun(),
                issue.getCreatedAt(),
                issue.getUpdatedAt(),
                readDetail(issue.getDetail()));
    }

    private JsonNode readDetail(String raw) {
        if (raw == null || raw.isBlank()) {
            return json.nullNode();
        }
        try {
            return json.readTree(raw);
        } catch (JsonProcessingException ex) {
            return json.nullNode();
        }
    }

    private static String normalizeActor(String actor) {
        return actor == null || actor.isBlank() ? "unknown" : actor.trim();
    }
}
