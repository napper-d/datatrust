package com.example.datatrust.issue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * 4 态流转规则。规则集中在此，自动关闭（第二组）也复用同一份定义。
 */
class IssueLifecycleTest {

    @Test
    void allowsTheDocumentedPaths() {
        assertThat(IssueLifecycle.canTransition(IssueStatus.OPEN, IssueStatus.FIXING)).isTrue();
        assertThat(IssueLifecycle.canTransition(IssueStatus.OPEN, IssueStatus.CLOSED)).isTrue();
        assertThat(IssueLifecycle.canTransition(IssueStatus.OPEN, IssueStatus.ACCEPTED)).isTrue();
        assertThat(IssueLifecycle.canTransition(IssueStatus.FIXING, IssueStatus.CLOSED)).isTrue();
        assertThat(IssueLifecycle.canTransition(IssueStatus.FIXING, IssueStatus.ACCEPTED)).isTrue();
    }

    @Test
    void allowsReopenAfterRegressionOrReassessment() {
        assertThat(IssueLifecycle.canTransition(IssueStatus.CLOSED, IssueStatus.OPEN)).isTrue();
        assertThat(IssueLifecycle.canTransition(IssueStatus.ACCEPTED, IssueStatus.OPEN)).isTrue();
    }

    @Test
    void rejectsSkippingFixingFromClosed() {
        assertThat(IssueLifecycle.canTransition(IssueStatus.CLOSED, IssueStatus.FIXING)).isFalse();
        assertThatThrownBy(() -> IssueLifecycle.requireTransition(IssueStatus.CLOSED, IssueStatus.FIXING))
                .isInstanceOf(IllegalIssueTransitionException.class)
                .hasMessageContaining("CLOSED")
                .hasMessageContaining("FIXING");
    }

    @Test
    void rejectsAcceptedBackToFixing() {
        assertThat(IssueLifecycle.canTransition(IssueStatus.ACCEPTED, IssueStatus.FIXING)).isFalse();
    }

    @Test
    void parsesOnlyTheFourCurrentStates() {
        assertThat(IssueStatus.parse("open")).contains(IssueStatus.OPEN);
        assertThat(IssueStatus.parse(" FIXING ")).contains(IssueStatus.FIXING);
        assertThat(IssueStatus.parse("TRIAGED")).isEmpty();
        assertThat(IssueStatus.parse("VERIFIED")).isEmpty();
        assertThat(IssueStatus.parse("WONTFIX")).isEmpty();
        assertThat(IssueStatus.parse(null)).isEmpty();
    }
}
