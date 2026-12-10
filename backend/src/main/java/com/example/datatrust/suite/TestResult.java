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
 * 一条用例在一个引擎上的结果。{@code diff} 保存可定位的行列差异。
 */
@Entity
@Table(name = "test_result")
public class TestResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private Long runId;

    @Column(name = "query_case_id", nullable = false)
    private Long queryCaseId;

    @Column(name = "engine_profile_id", nullable = false)
    private Long engineProfileId;

    @Column(nullable = false)
    private String status = "PENDING";

    @Column(name = "row_count")
    private Integer rowCount;

    @Column(name = "elapsed_ms")
    private Long elapsedMs;

    @Column(name = "result_hash")
    private String resultHash;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String diff;

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private String layer = "CONFORMANCE";

    @Column(name = "golden_version")
    private String goldenVersion;

    @Column(nullable = false)
    private boolean truncated;

    /** LIVE / RECORDED / SYNTHETIC。见 V4 迁移。 */
    @Column(name = "evidence_source", nullable = false)
    private String evidenceSource = "LIVE";

    @PrePersist
    void prePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getRunId() { return runId; }
    public void setRunId(Long runId) { this.runId = runId; }
    public Long getQueryCaseId() { return queryCaseId; }
    public void setQueryCaseId(Long queryCaseId) { this.queryCaseId = queryCaseId; }
    public Long getEngineProfileId() { return engineProfileId; }
    public void setEngineProfileId(Long engineProfileId) { this.engineProfileId = engineProfileId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getRowCount() { return rowCount; }
    public void setRowCount(Integer rowCount) { this.rowCount = rowCount; }
    public Long getElapsedMs() { return elapsedMs; }
    public void setElapsedMs(Long elapsedMs) { this.elapsedMs = elapsedMs; }
    public String getResultHash() { return resultHash; }
    public void setResultHash(String resultHash) { this.resultHash = resultHash; }
    public String getDiff() { return diff; }
    public void setDiff(String diff) { this.diff = diff; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public String getLayer() { return layer; }
    public void setLayer(String layer) { this.layer = layer; }
    public String getGoldenVersion() { return goldenVersion; }
    public void setGoldenVersion(String goldenVersion) { this.goldenVersion = goldenVersion; }
    public boolean isTruncated() { return truncated; }
    public void setTruncated(boolean truncated) { this.truncated = truncated; }
    public String getEvidenceSource() { return evidenceSource; }
    public void setEvidenceSource(String evidenceSource) { this.evidenceSource = evidenceSource; }
}
