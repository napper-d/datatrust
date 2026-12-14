package com.example.datatrust.catalog;

import com.example.datatrust.web.dto.EngineView;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 引擎目录读侧。写侧只有一个入口：启动时 {@link EngineRegistry} 从 pack 导入。
 *
 * <p>不提供 {@code POST /api/engines}：pack 才是唯一配置来源，多一个写入通道就多一种不一致。
 */
@Service
public class EngineCatalogService {

    private final EngineProfileRepository engines;
    private final ObjectMapper json;

    public EngineCatalogService(EngineProfileRepository engines, ObjectMapper json) {
        this.engines = engines;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public List<EngineView> list() {
        return engines.findAll().stream()
                .sorted(Comparator.comparing(EngineProfile::getName))
                .map(this::toView)
                .toList();
    }

    private EngineView toView(EngineProfile profile) {
        return new EngineView(
                profile.getId(),
                profile.getName(),
                profile.getType(),
                profile.getLanguage(),
                profile.isEnabled(),
                readConfig(profile.getConfig()),
                profile.getCreatedAt());
    }

    private JsonNode readConfig(String raw) {
        if (raw == null || raw.isBlank()) {
            return json.createObjectNode();
        }
        try {
            return json.readTree(raw);
        } catch (JsonProcessingException ex) {
            return json.createObjectNode();
        }
    }
}
