package com.example.datatrust.report;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReportRepository extends JpaRepository<Report, Long> {

    Optional<Report> findByRunIdAndFormat(Long runId, String format);
}
