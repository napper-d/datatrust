package com.example.datatrust.suite;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 一次验收运行。绑定契约版本与被测 ETL 构建，便于回答“测的是哪一版”。
 */
@Entity
@Table(name = "test_run")
public class TestRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "suite_id", nullable = false)
    private Long suiteId;

    @Column(nullable = false)
    private String status = "PENDING";

    @Column(name = "triggered_by", nullable = false)
    private String triggeredBy = "manual";

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private String summary = "{}";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "contract_version")
    private String contractVersion;

    @Column(name = "sut_build")
    private String sutBuild;

    @Column(name = "sut_commit")
    private String sutCommit;

    @Column(name = "total_cases", nullable = false)
    private int totalCases;

    @Column(name = "completed_cases", nullable = false)
    private int completedCases;

    @Column(name = "focused_case")
    private String focusedCase;

    @Column(name = "focused_definition")
    private String focusedDefinition;

    public String getFocusedCase() { return focusedCase; }
    public String getFocusedDefinition() { return focusedDefinition; }

    void focus(QueryCase selected) {
        if (!suiteId.equals(selected.getSuiteId())) throw new IllegalArgumentException("用例不属于当前套件");
        focusedCase = selected.getQueryId();
        focusedDefinition = selected.getDefinition();
    }

    // A detached copy prevents variant parameters from leaking into the imported contract.
    public static QueryCase snapshot(QueryCase original, String definition) {
        QueryCase copy = new QueryCase();
        org.springframework.beans.BeanUtils.copyProperties(original, copy);
        copy.setDefinition(definition);
        return copy;
    }

    java.util.List<QueryCase> scope(java.util.List<QueryCase> all) {
        if (focusedCase == null) return all;
        QueryCase selected = all.stream()
                .filter(c -> focusedCase.equals(c.getQueryId()) && suiteId.equals(c.getSuiteId()))
                .findFirst().orElseThrow(() -> new IllegalStateException("原用例已移除，停止复测"));
        return java.util.List.of(snapshot(selected, focusedDefinition));
    }

    @PrePersist
    void prePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getSuiteId() { return suiteId; }
    public void setSuiteId(Long suiteId) { this.suiteId = suiteId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getTriggeredBy() { return triggeredBy; }
    public void setTriggeredBy(String triggeredBy) { this.triggeredBy = triggeredBy; }
    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
    public void setFinishedAt(Instant finishedAt) { this.finishedAt = finishedAt; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public String getContractVersion() { return contractVersion; }
    public void setContractVersion(String contractVersion) { this.contractVersion = contractVersion; }
    public String getSutBuild() { return sutBuild; }
    public void setSutBuild(String sutBuild) { this.sutBuild = sutBuild; }
    public String getSutCommit() { return sutCommit; }
    public void setSutCommit(String sutCommit) { this.sutCommit = sutCommit; }
    public int getTotalCases() { return totalCases; }
    public void setTotalCases(int totalCases) { this.totalCases = totalCases; }
    public int getCompletedCases() { return completedCases; }
    public void setCompletedCases(int completedCases) { this.completedCases = completedCases; }
}
