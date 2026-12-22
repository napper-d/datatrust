package com.example.datatrust.agent;

import com.example.datatrust.config.PackLocator;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
class MovieCatalog {
    record Mapping(String description, List<String> sql, List<String> graph) {}
    record Definitions(Map<String,String> genres, Map<AgentPlan.Domain,Mapping> domains) {}

    private final PackLocator packs;
    MovieCatalog(PackLocator packs) { this.packs = packs; }

    Definitions load() {
        try {
            return new YAMLMapper().readValue(packs.packDir("movie-dw").resolve("semantic.yaml").toFile(),
                    Definitions.class);
        } catch (IOException e) {
            throw new IllegalStateException("无法读取 movie-dw/semantic.yaml", e);
        }
    }
}
