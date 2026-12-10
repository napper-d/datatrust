package com.example.datatrust.suite;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QueryCaseRepository extends JpaRepository<QueryCase, Long> {

    List<QueryCase> findBySuiteIdOrderByQueryIdAsc(Long suiteId);

    Optional<QueryCase> findBySuiteIdAndQueryId(Long suiteId, String queryId);
}
