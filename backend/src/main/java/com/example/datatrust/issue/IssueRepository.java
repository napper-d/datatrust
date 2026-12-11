package com.example.datatrust.issue;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IssueRepository extends JpaRepository<Issue, Long> {

    Optional<Issue> findByDedupKey(String dedupKey);

    List<Issue> findAllByOrderByUpdatedAtDesc();

    List<Issue> findByStatusInOrderByUpdatedAtDesc(List<String> statuses);

    List<Issue> findByCaseIdAndEngine(String caseId, String engine);
}
