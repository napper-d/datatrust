package com.example.datatrust.suite;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TestRunRepository extends JpaRepository<TestRun, Long> {

    List<TestRun> findBySuiteIdOrderByCreatedAtDesc(Long suiteId);

    java.util.Optional<TestRun> findFirstBySuiteIdAndFocusedCaseIsNullOrderByIdDesc(Long suiteId);
    List<TestRun> findTop20BySuiteIdOrderByIdDesc(Long suiteId);

    List<TestRun> findTop20ByOrderByCreatedAtDesc();
}
