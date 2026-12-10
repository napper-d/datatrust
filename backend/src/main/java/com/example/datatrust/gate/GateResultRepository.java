package com.example.datatrust.gate;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GateResultRepository extends JpaRepository<GateResult, Long> {

    Optional<GateResult> findTopByRunIdOrderByCreatedAtDesc(Long runId);
}
