package com.example.datatrust.suite;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TestResultRepository extends JpaRepository<TestResult, Long> {

    List<TestResult> findByRunId(Long runId);

    List<TestResult> findByRunIdOrderByIdAsc(Long runId);

    long countByRunIdAndStatus(Long runId, String status);
}
