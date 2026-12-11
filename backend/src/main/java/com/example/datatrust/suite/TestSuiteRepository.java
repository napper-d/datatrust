package com.example.datatrust.suite;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TestSuiteRepository extends JpaRepository<TestSuite, Long> {

    Optional<TestSuite> findByDatasetIdAndNameAndVersion(Long datasetId, String name, String version);

    Optional<TestSuite> findTopByOrderByCreatedAtDesc();

    List<TestSuite> findByDatasetIdOrderByCreatedAtDesc(Long datasetId);
}
