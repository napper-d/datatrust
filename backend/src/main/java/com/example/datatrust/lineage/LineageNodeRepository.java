package com.example.datatrust.lineage;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LineageNodeRepository extends JpaRepository<LineageNode, Long> {

    Optional<LineageNode> findByKindAndName(String kind, String name);

    List<LineageNode> findByKind(String kind);
}
