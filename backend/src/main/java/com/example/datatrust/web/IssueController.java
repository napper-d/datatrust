package com.example.datatrust.web;

import com.example.datatrust.issue.IssueService;
import com.example.datatrust.issue.IssueStatus;
import com.example.datatrust.web.dto.CreateIssueRequest;
import com.example.datatrust.web.dto.ErrorResponse;
import com.example.datatrust.web.dto.IssueEventView;
import com.example.datatrust.web.dto.IssueView;
import com.example.datatrust.web.dto.PatchIssueRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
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
@Tag(name = "issues", description = "问题台账：列表、人工登记、详情、流转记录与 4 态状态流转")
@RestController
@RequestMapping("/api/issues")
public class IssueController {

    private static final String ISSUE_AUTO_EXAMPLE =
            "{\"id\":9,\"caseId\":\"B01\",\"engine\":\"hive\",\"severity\":\"HIGH\",\"status\":\"OPEN\","
                    + "\"title\":\"B01 on hive 结果与 golden 不一致\",\"contractVersion\":\"20261202\","
                    + "\"firstSeenRun\":12,\"lastSeenRun\":12,\"createdAt\":\"2026-12-23T08:30:00Z\","
                    + "\"updatedAt\":\"2026-12-23T08:30:00Z\","
                    + "\"detail\":{\"runId\":12,\"resultId\":101,\"caseId\":\"B01\",\"engine\":\"hive\","
                    + "\"status\":\"FAIL\",\"contractVersion\":\"20261202\",\"rowCount\":120,"
                    + "\"truncated\":false,\"hasDiff\":true}}";

    private static final String ISSUE_MANUAL_EXAMPLE =
            "{\"id\":10,\"caseId\":\"B01\",\"engine\":\"hive\",\"severity\":\"MEDIUM\",\"status\":\"OPEN\","
                    + "\"title\":\"演示时发现均分精度偏差\",\"contractVersion\":\"20261202\","
                    + "\"firstSeenRun\":15,\"lastSeenRun\":15,\"createdAt\":\"2026-12-23T09:10:00Z\","
                    + "\"updatedAt\":\"2026-12-23T09:10:00Z\","
                    + "\"detail\":{\"source\":\"manual\",\"caseId\":\"B01\",\"engine\":\"hive\","
                    + "\"description\":\"演示时发现均分精度偏差\",\"runId\":15,\"contractVersion\":\"20261202\"}}";

    private static final String ISSUE_FIXING_EXAMPLE =
            "{\"id\":9,\"caseId\":\"B01\",\"engine\":\"hive\",\"severity\":\"HIGH\",\"status\":\"FIXING\","
                    + "\"title\":\"B01 on hive 结果与 golden 不一致\",\"contractVersion\":\"20261202\","
                    + "\"firstSeenRun\":12,\"lastSeenRun\":12,\"createdAt\":\"2026-12-23T08:30:00Z\","
                    + "\"updatedAt\":\"2026-12-23T09:20:00Z\","
                    + "\"detail\":{\"runId\":12,\"resultId\":101,\"caseId\":\"B01\",\"engine\":\"hive\","
                    + "\"status\":\"FAIL\",\"contractVersion\":\"20261202\",\"rowCount\":120,"
                    + "\"truncated\":false,\"hasDiff\":true}}";

    private static final String ISSUE_LIST_EXAMPLE = "[" + ISSUE_AUTO_EXAMPLE + "]";

    private static final String ISSUE_EVENTS_EXAMPLE =
            "[{\"id\":21,\"toStatus\":\"OPEN\",\"actor\":\"unknown\",\"note\":\"人工登记\","
                    + "\"createdAt\":\"2026-12-23T09:10:00Z\"},"
                    + "{\"id\":22,\"fromStatus\":\"OPEN\",\"toStatus\":\"FIXING\",\"actor\":\"M1\","
                    + "\"note\":\"开始排查\",\"createdAt\":\"2026-12-23T09:20:00Z\"}]";

    private static final String ERR_INVALID_STATUS =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"status 只能是 OPEN / FIXING / CLOSED / ACCEPTED，收到：BAD\","
                    + "\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_INVALID_ISSUE =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"缺少 title 字段\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_ISSUE_NOT_FOUND =
            "{\"code\":\"NOT_FOUND\",\"message\":\"问题不存在：999\",\"details\":{\"issueId\":999},"
                    + "\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_RUN_NOT_FOUND =
            "{\"code\":\"NOT_FOUND\",\"message\":\"运行不存在：999\",\"details\":{\"runId\":999},"
                    + "\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_TRANSITION_CONFLICT =
            "{\"code\":\"STATE_CONFLICT\",\"message\":\"问题状态不能从 FIXING 变为 OPEN\","
                    + "\"details\":{\"from\":\"FIXING\",\"to\":\"OPEN\"},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_TYPE_MISMATCH =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"参数类型错误：id\",\"details\":{\"parameter\":\"id\"},"
                    + "\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_INTERNAL =
            "{\"code\":\"INTERNAL\",\"message\":\"服务内部错误\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private final IssueService issues;

    public IssueController(IssueService issues) {
        this.issues = issues;
    }

    @Operation(summary = "问题列表，可按状态/用例/引擎过滤",
            description = "按 updatedAt 倒序返回问题台账。三个过滤参数均可选且可组合：status 可重复传多个"
                    + "（?status=OPEN&status=FIXING，取值 OPEN / FIXING / CLOSED / ACCEPTED，非法值返回 400 INVALID_REQUEST），"
                    + "caseId 与 engine 大小写不敏感。只读，不自动建单也不改状态。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "问题列表（可能为空数组）",
                content = @Content(
                        array = @ArraySchema(schema = @Schema(implementation = IssueView.class)),
                        examples = @ExampleObject(name = "自动建单", value = ISSUE_LIST_EXAMPLE))),
        @ApiResponse(
                responseCode = "400",
                description = "status 不是 OPEN / FIXING / CLOSED / ACCEPTED（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "非法状态", value = ERR_INVALID_STATUS))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping
    public List<IssueView> list(
            @Parameter(description = "可选：按状态过滤，可重复传多个，例如 ?status=OPEN&status=FIXING", example = "OPEN")
            @RequestParam(required = false) List<String> status,
            @Parameter(description = "可选：按用例过滤（大小写不敏感），例如 B01", example = "B01")
            @RequestParam(required = false) String caseId,
            @Parameter(description = "可选：按引擎过滤（大小写不敏感），例如 postgres / hive / neo4j", example = "hive")
            @RequestParam(required = false) String engine) {
        return issues.list(normalizeStatuses(status), caseId, engine);
    }

    @Operation(summary = "人工登记测试发现",
            description = "记录人工在评审或演示中发现、但还没有对应运行结果的问题。title 必填且不超过 200 字符；"
                    + "severity 缺省 MEDIUM（HIGH / MEDIUM / LOW）；caseId 必须已在套件里导入；engine 必须是已注册引擎；"
                    + "runId 提供时必须已存在，并写入首次/最近运行与契约版本。人工问题不写 dedup_key，"
                    + "因此不会被自动同步关闭；创建时写入一条 fromStatus 为空的 OPEN 事件（note=人工登记）。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "201",
                description = "已创建的问题（status=OPEN）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = IssueView.class),
                        examples = @ExampleObject(name = "人工登记的问题", value = ISSUE_MANUAL_EXAMPLE))),
        @ApiResponse(
                responseCode = "400",
                description = "请求体为空、缺 title、title 超过 200 字符、severity / caseId / engine 非法（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "缺少 title", value = ERR_INVALID_ISSUE))),
        @ApiResponse(
                responseCode = "404",
                description = "提供了 runId 但运行不存在（NOT_FOUND），details.runId 为请求的 ID",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "运行不存在", value = ERR_RUN_NOT_FOUND))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            description = "人工登记的问题；只有 title 必填",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = CreateIssueRequest.class),
                    examples = @ExampleObject(name = "登记演示发现",
                            value = "{\"title\":\"演示时发现均分精度偏差\",\"severity\":\"MEDIUM\","
                                    + "\"caseId\":\"B01\",\"engine\":\"hive\","
                                    + "\"description\":\"演示时发现均分精度偏差\",\"runId\":15,\"actor\":\"M1\"}")))
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public IssueView create(@RequestBody CreateIssueRequest request) {
        return issues.create(request);
    }

    @Operation(summary = "问题详情",
            description = "按问题 ID 返回台账视图，detail 原样返回登记或自动建单时写入的 JSON。"
                    + "问题不存在返回 404 NOT_FOUND（details.issueId）；id 不是整数返回 400 INVALID_REQUEST。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "问题详情",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = IssueView.class),
                        examples = @ExampleObject(name = "自动建单", value = ISSUE_AUTO_EXAMPLE))),
        @ApiResponse(
                responseCode = "400",
                description = "id 不是整数（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "参数类型错误", value = ERR_TYPE_MISMATCH))),
        @ApiResponse(
                responseCode = "404",
                description = "问题不存在（NOT_FOUND），details.issueId 为请求的 ID",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "问题不存在", value = ERR_ISSUE_NOT_FOUND))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping("/{id}")
    public IssueView get(
            @Parameter(description = "问题 ID", example = "9")
            @PathVariable long id) {
        return issues.get(id);
    }

    @Operation(summary = "问题状态流转记录",
            description = "按时间正序返回一个问题的全部状态流转事件（人工登记、人工流转与自动建单/自动关闭）。"
                    + "首次登记事件的 fromStatus 为 null（响应中省略）。问题不存在返回 404 NOT_FOUND；id 不是整数返回 400 INVALID_REQUEST。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "流转记录（没有记录时为空数组）",
                content = @Content(
                        array = @ArraySchema(schema = @Schema(implementation = IssueEventView.class)),
                        examples = @ExampleObject(name = "登记与开始修复", value = ISSUE_EVENTS_EXAMPLE))),
        @ApiResponse(
                responseCode = "400",
                description = "id 不是整数（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "参数类型错误", value = ERR_TYPE_MISMATCH))),
        @ApiResponse(
                responseCode = "404",
                description = "问题不存在（NOT_FOUND），details.issueId 为请求的 ID",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "问题不存在", value = ERR_ISSUE_NOT_FOUND))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping("/{id}/events")
    public List<IssueEventView> events(
            @Parameter(description = "问题 ID", example = "10")
            @PathVariable long id) {
        return issues.events(id);
    }

    @Operation(summary = "状态流转：OPEN / FIXING / CLOSED / ACCEPTED",
            description = "人工流转问题状态，只允许 4 态状态机中的合法迁移：OPEN → FIXING / CLOSED / ACCEPTED；"
                    + "FIXING → CLOSED / ACCEPTED；CLOSED → OPEN（复测失败重开或重新评估）；ACCEPTED → OPEN。"
                    + "目标状态与当前相同视为幂等，直接返回当前视图且不写事件；非法迁移返回 409 STATE_CONFLICT"
                    + "（details.from / to）。成功时写入一条流转事件（actor 缺省 unknown，note 为流转理由）并刷新 updatedAt。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "流转后的问题视图（同状态幂等时原样返回）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = IssueView.class),
                        examples = @ExampleObject(name = "开始修复", value = ISSUE_FIXING_EXAMPLE))),
        @ApiResponse(
                responseCode = "400",
                description = "缺少 status 字段、status 非法、请求体不可解析，或 id 不是整数（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "非法状态", value = ERR_INVALID_STATUS))),
        @ApiResponse(
                responseCode = "404",
                description = "问题不存在（NOT_FOUND），details.issueId 为请求的 ID",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "问题不存在", value = ERR_ISSUE_NOT_FOUND))),
        @ApiResponse(
                responseCode = "409",
                description = "非法状态流转（STATE_CONFLICT），details 含 from 与 to",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "非法流转", value = ERR_TRANSITION_CONFLICT))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            description = "目标状态与可选的操作者、备注",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = PatchIssueRequest.class),
                    examples = @ExampleObject(name = "OPEN → FIXING",
                            value = "{\"status\":\"FIXING\",\"actor\":\"M1\",\"note\":\"开始排查\"}")))
    @PatchMapping("/{id}")
    public IssueView patch(
            @Parameter(description = "问题 ID", example = "9")
            @PathVariable long id,
            @RequestBody PatchIssueRequest request) {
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
