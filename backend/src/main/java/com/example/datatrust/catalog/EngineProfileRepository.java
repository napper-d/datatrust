package com.example.datatrust.catalog;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EngineProfileRepository extends JpaRepository<EngineProfile, Long> {

    Optional<EngineProfile> findByName(String name);
}
