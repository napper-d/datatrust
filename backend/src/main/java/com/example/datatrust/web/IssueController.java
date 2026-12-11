package com.example.datatrust.web;

import com.example.datatrust.issue.IssueService;
import com.example.datatrust.issue.IssueStatus;
import com.example.datatrust.web.dto.CreateIssueRequest;
import com.example.datatrust.web.dto.IssueEventView;
import com.example.datatrust.web.dto.IssueView;
import com.example.datatrust.web.dto.PatchIssueRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 问题台账。只读列表 + 人工状态流转；自动建单在第二组实现。
 */
@Tag(name = "issues")
@RestController
@RequestMapping("/api/issues")
public class IssueController {

    private final IssueService issues;

    public IssueController(IssueService issues) {
        this.issues = issues;
    }

    @Operation(summary = "问题列表，可按状态/用例/引擎过滤")
    @GetMapping
    public List<IssueView> list(
            @RequestParam(required = false) List<String> status,
            @RequestParam(required = false) String caseId,
            @RequestParam(required = false) String engine) {
        return issues.list(normalizeStatuses(status), caseId, engine);
    }

    @Operation(summary = "人工登记测试发现")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public IssueView create(@RequestBody CreateIssueRequest request) {
        return issues.create(request);
    }

    @Operation(summary = "问题详情")
    @GetMapping("/{id}")
    public IssueView get(@PathVariable long id) {
        return issues.get(id);
    }

    @Operation(summary = "问题状态流转记录")
    @GetMapping("/{id}/events")
    public List<IssueEventView> events(@PathVariable long id) {
        return issues.events(id);
    }

    @Operation(summary = "状态流转：OPEN / FIXING / CLOSED / ACCEPTED")
    @PatchMapping("/{id}")
    public IssueView patch(@PathVariable long id, @RequestBody PatchIssueRequest request) {
        return issues.patch(id, request);
    }

    private static List<String> normalizeStatuses(List<String> status) {
        if (status == null || status.isEmpty()) {
            return List.of();
        }
        return status.stream()
                .map(raw -> IssueStatus.parse(raw)
                        .orElseThrow(() -> new ApiException(ErrorCode.INVALID_REQUEST,
                                "status 只能是 OPEN / FIXING / CLOSED / ACCEPTED，收到：" + raw))
                        .name())
                .toList();
    }
}
