package com.example.datatrust.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.datatrust.assertion.AssertionService;
import com.example.datatrust.issue.IssueReconciler;
import com.example.datatrust.web.dto.GateView;
import org.junit.jupiter.api.Test;

class AcceptanceServiceTest {

    @Test
    void runsAssertionsThenReconcilesIssuesThenEvaluatesGate() {
        var assertions = mock(AssertionService.class);
        var issues = mock(IssueReconciler.class);
        var gates = mock(GateService.class);
        var view = mock(GateView.class);
        when(gates.evaluate(9L)).thenReturn(view);
        var service = new AcceptanceService(assertions, issues, gates);

        assertThat(service.onRunFinished(9L)).isSameAs(view);

        var order = inOrder(assertions, issues, gates);
        order.verify(assertions).runForRun(9L);
        order.verify(issues).reconcile(9L);
        order.verify(gates).evaluate(9L);
    }
}
