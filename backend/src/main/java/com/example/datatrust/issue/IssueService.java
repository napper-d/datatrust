package com.example.datatrust.issue;

import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.suite.QueryCaseRepository;
import com.example.datatrust.suite.TestRun;
import com.example.datatrust.suite.TestRunRepository;
import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import com.example.datatrust.web.dto.CreateIssueRequest;
import com.example.datatrust.web.dto.IssueEventView;
import com.example.datatrust.web.dto.IssueView;
import com.example.datatrust.web.dto.PatchIssueRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 问题台账的读与人工流转。自动建单、去重与自动关闭在第二组实现，共用 {@link IssueLifecycle}。
 */
@Service
public class IssueService {

    private static final Set<String> SEVERITIES = Set.of("HIGH", "MEDIUM", "LOW");

    private final IssueRepository issues;
    private final IssueEventRepository events;
    private final QueryCaseRepository cases;
    private final TestRunRepository runs;
    private final EngineProfileRepository engines;
    private final ObjectMapper json;

    public IssueService(
            IssueRepository issues,
            IssueEventRepository events,
            QueryCaseRepository cases,
            TestRunRepository runs,
            EngineProfileRepository engines,
            ObjectMapper json) {
        this.issues = issues;
        this.events = events;
        this.cases = cases;
        this.runs = runs;
        this.engines = engines;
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

    /**
     * 人工登记测试发现。不写 {@code dedup_key}，所以自动同步不会关闭它。
     */
    @Transactional
    public IssueView create(CreateIssueRequest request) {
        if (request == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "请求体不能为空");
        }
        String title = trimToNull(request.title());
        if (title == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "缺少 title 字段");
        }
        if (title.length() > 200) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "title 不能超过 200 个字符");
        }

        String severity = request.severity() == null
                ? "MEDIUM"
                : request.severity().trim().toUpperCase(Locale.ROOT);
        if (!SEVERITIES.contains(severity)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "severity 只能是 HIGH / MEDIUM / LOW，收到：" + request.severity());
        }

        String caseId = normalizeCaseId(request.caseId());
        String engine = normalizeEngine(request.engine());
        TestRun run = request.runId() == null ? null : runs.findById(request.runId())
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND,
                        "运行不存在：" + request.runId(), Map.of("runId", request.runId())));

        Issue issue = new Issue();
        issue.setSeverity(severity);
        issue.setStatus(IssueStatus.OPEN.name());
        issue.setTitle(title);
        issue.setCaseId(caseId);
        issue.setEngine(engine);
        if (run != null) {
            issue.setRunId(run.getId());
            issue.setFirstSeenRun(run.getId());
            issue.setLastSeenRun(run.getId());
            issue.setContractVersion(version(run));
        }
        issue.setDetail(detail(request, caseId, engine, run));

        Issue saved = issues.save(issue);

        IssueEvent event = new IssueEvent();
        event.setIssueId(saved.getId());
        event.setFromStatus(null);
        event.setToStatus(IssueStatus.OPEN.name());
        event.setActor(normalizeActor(request.actor()));
        event.setNote("人工登记");
        events.save(event);

        return toView(saved);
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

    private String normalizeCaseId(String raw) {
        String caseId = trimToNull(raw);
        if (caseId == null) {
            return null;
        }
        String normalized = caseId.toUpperCase(Locale.ROOT);
        boolean known = cases.findAll().stream()
                .anyMatch(item -> normalized.equalsIgnoreCase(item.getQueryId()));
        if (!known) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "未知用例：" + caseId + "（先导入 suite.yaml）", Map.of("caseId", caseId));
        }
        return normalized;
    }

    private String normalizeEngine(String raw) {
        String engine = trimToNull(raw);
        if (engine == null) {
            return null;
        }
        String normalized = engine.toLowerCase(Locale.ROOT);
        if (engines.findByName(normalized).isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "未知引擎：" + raw + "（先导入 engines/*.yaml）", Map.of("engine", raw));
        }
        return normalized;
    }

    private String detail(CreateIssueRequest request, String caseId, String engine, TestRun run) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("source", "manual");
        detail.put("caseId", caseId);
        detail.put("engine", engine);
        if (request.description() != null && !request.description().isBlank()) {
            detail.put("description", request.description().trim());
        }
        if (run != null) {
            detail.put("runId", run.getId());
            detail.put("contractVersion", version(run));
        }
        try {
            return json.writeValueAsString(detail);
        } catch (JsonProcessingException ex) {
            return "{}";
        }
    }

    private static String version(TestRun run) {
        String version = run.getContractVersion();
        return version == null || version.isBlank() ? "unknown" : version;
    }

    private static String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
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
