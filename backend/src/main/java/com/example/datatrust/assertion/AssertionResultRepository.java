package com.example.datatrust.assertion;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssertionResultRepository extends JpaRepository<AssertionResult, Long> {

    List<AssertionResult> findByRunId(Long runId);

    List<AssertionResult> findByRunIdOrderByIdAsc(Long runId);

    List<AssertionResult> findByRunIdAndStatus(Long runId, String status);
}
