package com.example.datatrust.lineage;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LineageEdgeRepository extends JpaRepository<LineageEdge, Long> {

    List<LineageEdge> findByFromId(Long fromId);

    List<LineageEdge> findByToId(Long toId);
}
