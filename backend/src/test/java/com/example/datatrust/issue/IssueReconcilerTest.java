package com.example.datatrust.issue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.suite.QueryCase;
import com.example.datatrust.suite.QueryCaseRepository;
import com.example.datatrust.suite.TestResult;
import com.example.datatrust.suite.TestResultRepository;
import com.example.datatrust.suite.TestRun;
import com.example.datatrust.suite.TestRunRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 问题自动建单 / 重开 / 自动关闭。用 mock 仓储，不连数据库。
 */
class IssueReconcilerTest {

    private static final long RUN_ID = 10L;
    private static final long SUITE_ID = 1L;
    private static final String DEDUP_KEY = "1|B05|postgres|v1";

    private final TestRunRepository runs = mock(TestRunRepository.class);
    private final TestResultRepository results = mock(TestResultRepository.class);
    private final QueryCaseRepository cases = mock(QueryCaseRepository.class);
    private final EngineProfileRepository engines = mock(EngineProfileRepository.class);
    private final IssueRepository issues = mock(IssueRepository.class);
    private final IssueEventRepository events = mock(IssueEventRepository.class);

    private final IssueReconciler reconciler = new IssueReconciler(
            runs, results, cases, engines, issues, events, new ObjectMapper());

    @BeforeEach
    void setUp() {
        TestRun run = new TestRun();
        run.setId(RUN_ID);
        run.setSuiteId(SUITE_ID);
        run.setContractVersion("v1");

        QueryCase queryCase = new QueryCase();
        queryCase.setId(100L);
        queryCase.setSuiteId(SUITE_ID);
        queryCase.setQueryId("B05");
        queryCase.setSeverity("HIGH");

        EngineProfile engine = new EngineProfile();
        engine.setId(7L);
        engine.setName("postgres");

        when(runs.findById(RUN_ID)).thenReturn(Optional.of(run));
        when(cases.findBySuiteIdOrderByQueryIdAsc(SUITE_ID)).thenReturn(List.of(queryCase));
        when(engines.findAll()).thenReturn(List.of(engine));
        when(issues.save(any(Issue.class))).thenAnswer(invocation -> {
            Issue issue = invocation.getArgument(0);
            if (issue.getId() == null) {
                issue.setId(900L);
            }
            return issue;
        });
    }

    @Test
    void raisesAnOpenIssueForANewFailure() {
        when(results.findByRunIdOrderByIdAsc(RUN_ID)).thenReturn(List.of(result("FAIL")));
        when(issues.findByDedupKey(DEDUP_KEY)).thenReturn(Optional.empty());

        int changed = reconciler.reconcile(RUN_ID);

        ArgumentCaptor<Issue> captor = ArgumentCaptor.forClass(Issue.class);
        verify(issues).save(captor.capture());
        Issue saved = captor.getValue();
        assertThat(changed).isEqualTo(1);
        assertThat(saved.getStatus()).isEqualTo("OPEN");
        assertThat(saved.getCaseId()).isEqualTo("B05");
        assertThat(saved.getEngine()).isEqualTo("postgres");
        assertThat(saved.getSeverity()).isEqualTo("HIGH");
        assertThat(saved.getDedupKey()).isEqualTo(DEDUP_KEY);
        assertThat(saved.getFirstSeenRun()).isEqualTo(RUN_ID);
        assertThat(saved.getDetail()).contains("\"runId\":10");
        verify(events).save(any(IssueEvent.class));
    }

    @Test
    void reopensAClosedIssueWhenTheFailureComesBack() {
        Issue closed = issue(IssueStatus.CLOSED);
        when(results.findByRunIdOrderByIdAsc(RUN_ID)).thenReturn(List.of(result("FAIL")));
        when(issues.findByDedupKey(DEDUP_KEY)).thenReturn(Optional.of(closed));

        int changed = reconciler.reconcile(RUN_ID);

        assertThat(changed).isEqualTo(1);
        assertThat(closed.getStatus()).isEqualTo("OPEN");
        assertThat(closed.getLastSeenRun()).isEqualTo(RUN_ID);
        verify(events).save(any(IssueEvent.class));
    }

    @Test
    void keepsAnAcceptedExemptionOnRegression() {
        Issue accepted = issue(IssueStatus.ACCEPTED);
        when(results.findByRunIdOrderByIdAsc(RUN_ID)).thenReturn(List.of(result("FAIL")));
        when(issues.findByDedupKey(DEDUP_KEY)).thenReturn(Optional.of(accepted));

        int changed = reconciler.reconcile(RUN_ID);

        assertThat(changed).isZero();
        assertThat(accepted.getStatus()).isEqualTo("ACCEPTED");
        assertThat(accepted.getLastSeenRun()).isEqualTo(RUN_ID);
        verify(events, never()).save(any(IssueEvent.class));
    }

    @Test
    void doesNotReopenAnOpenIssueTwice() {
        Issue open = issue(IssueStatus.OPEN);
        when(results.findByRunIdOrderByIdAsc(RUN_ID)).thenReturn(List.of(result("FAIL")));
        when(issues.findByDedupKey(DEDUP_KEY)).thenReturn(Optional.of(open));

        int changed = reconciler.reconcile(RUN_ID);

        assertThat(changed).isZero();
        assertThat(open.getStatus()).isEqualTo("OPEN");
        verify(events, never()).save(any(IssueEvent.class));
    }

    @Test
    void closesAnOpenIssueWhenTheCasePasses() {
        Issue open = issue(IssueStatus.OPEN);
        when(results.findByRunIdOrderByIdAsc(RUN_ID)).thenReturn(List.of(result("PASS")));
        when(issues.findByDedupKey(DEDUP_KEY)).thenReturn(Optional.of(open));

        int changed = reconciler.reconcile(RUN_ID);

        assertThat(changed).isEqualTo(1);
        assertThat(open.getStatus()).isEqualTo("CLOSED");
        verify(events).save(any(IssueEvent.class));
    }

    @Test
    void closesAFixingIssueWhenTheCasePasses() {
        Issue fixing = issue(IssueStatus.FIXING);
        when(results.findByRunIdOrderByIdAsc(RUN_ID)).thenReturn(List.of(result("PASS")));
        when(issues.findByDedupKey(DEDUP_KEY)).thenReturn(Optional.of(fixing));

        reconciler.reconcile(RUN_ID);

        assertThat(fixing.getStatus()).isEqualTo("CLOSED");
    }

    @Test
    void leavesAnAcceptedIssueAloneWhenTheCasePasses() {
        Issue accepted = issue(IssueStatus.ACCEPTED);
        when(results.findByRunIdOrderByIdAsc(RUN_ID)).thenReturn(List.of(result("PASS")));
        when(issues.findByDedupKey(DEDUP_KEY)).thenReturn(Optional.of(accepted));

        int changed = reconciler.reconcile(RUN_ID);

        assertThat(changed).isZero();
        assertThat(accepted.getStatus()).isEqualTo("ACCEPTED");
        verify(events, never()).save(any(IssueEvent.class));
    }

    @Test
    void ignoresSkippedAndPendingResults() {
        when(results.findByRunIdOrderByIdAsc(RUN_ID))
                .thenReturn(List.of(result("SKIPPED"), result("PENDING")));

        int changed = reconciler.reconcile(RUN_ID);

        assertThat(changed).isZero();
        verify(issues, times(0)).save(any(Issue.class));
        verify(events, never()).save(any(IssueEvent.class));
    }

    private static TestResult result(String status) {
        TestResult result = new TestResult();
        result.setId(500L);
        result.setRunId(RUN_ID);
        result.setQueryCaseId(100L);
        result.setEngineProfileId(7L);
        result.setStatus(status);
        result.setLayer("CONFORMANCE");
        result.setRowCount(10);
        return result;
    }

    private static Issue issue(IssueStatus status) {
        Issue issue = new Issue();
        issue.setId(900L);
        issue.setStatus(status.name());
        issue.setCaseId("B05");
        issue.setEngine("postgres");
        issue.setContractVersion("v1");
        issue.setDedupKey(DEDUP_KEY);
        issue.setSeverity("HIGH");
        issue.setTitle("B05 on postgres");
        return issue;
    }
}
