package com.example.datatrust.executor.neo4j;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.EnvPlaceholders;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.springframework.stereotype.Component;

/**
 * 按 {@code engine_profile} 懒创建并缓存 Neo4j {@link Driver}。
 *
 * <p>连接参数来自 pack 的 {@code engines/*.yaml}：uri / username / passwordRef。
 * 不再依赖 {@code spring.neo4j.*} 全局配置，因此同一进程可以配置多个图引擎。
 */
@Component
public final class Neo4jConnections {

    private final EngineProfileRepository profiles;
    private final ObjectMapper json;
    private final EnvPlaceholders placeholders;
    private final Map<String, Driver> drivers = new HashMap<>();

    public Neo4jConnections(EngineProfileRepository profiles, ObjectMapper json, EnvPlaceholders placeholders) {
        this.profiles = profiles;
        this.json = json;
        this.placeholders = placeholders;
    }

    public synchronized Driver driver(String engineName) {
        String key = normalize(engineName);
        Driver existing = drivers.get(key);
        if (existing != null) {
            return existing;
        }
        EngineProfile profile = profiles.findByName(key)
                .filter(EngineProfile::isEnabled)
                .orElseThrow(() -> new IllegalStateException("引擎 " + key + " 未注册或已禁用"));
        JsonNode config;
        try {
            config = json.readTree(profile.getConfig());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("引擎 " + key + " 的配置不是合法 JSON", ex);
        }
        String uri = placeholders.resolve(config.path("uri").asText("")).trim();
        String username = placeholders.resolve(config.path("username").asText("")).trim();
        String passwordRef = config.path("passwordRef").asText("");
        if (uri.isBlank() || username.isBlank()) {
            throw new IllegalStateException("引擎 " + key + " 的配置缺少 uri 或 username");
        }
        String password = placeholders.resolve(passwordRef);
        Driver created = GraphDatabase.driver(uri, AuthTokens.basic(username, password));
        drivers.put(key, created);
        return created;
    }

    @PreDestroy
    public synchronized void close() {
        drivers.values().forEach(Driver::close);
        drivers.clear();
    }

    private static String normalize(String engine) {
        return engine == null ? "" : engine.trim().toLowerCase(Locale.ROOT);
    }
}
