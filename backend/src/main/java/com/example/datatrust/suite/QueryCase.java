package com.example.datatrust.suite;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 一条查询契约用例，例如 B05。{@code definition} 保存实现列表、golden、表依赖。
 */
@Entity
@Table(name = "query_case")
public class QueryCase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "suite_id", nullable = false)
    private Long suiteId;

    @Column(name = "query_id", nullable = false)
    private String queryId;

    private String title;

    @Column(nullable = false)
    private String tier = "core";

    @Column(nullable = false)
    private String severity = "HIGH";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private String definition = "{}";

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getSuiteId() { return suiteId; }
    public void setSuiteId(Long suiteId) { this.suiteId = suiteId; }
    public String getQueryId() { return queryId; }
    public void setQueryId(String queryId) { this.queryId = queryId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getTier() { return tier; }
    public void setTier(String tier) { this.tier = tier; }
    public String getSeverity() { return severity; }
    public void setSeverity(String severity) { this.severity = severity; }
    public String getDefinition() { return definition; }
    public void setDefinition(String definition) { this.definition = definition; }
}
