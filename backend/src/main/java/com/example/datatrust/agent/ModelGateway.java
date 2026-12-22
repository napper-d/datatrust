package com.example.datatrust.agent;

import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Optional chat-completions gateway. Shares transport and credentials across both planners. */
@Component
class ModelGateway {
    private final String endpoint;
    private final String model;
    private final String token;
    private final ObjectMapper json;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    ModelGateway(@Value("${DATATRUST_AGENT_ENDPOINT:}") String endpoint,
                 @Value("${DATATRUST_AGENT_MODEL:}") String model,
                 @Value("${DATATRUST_AGENT_KEY:}") String token, ObjectMapper json) {
        this.endpoint = endpoint;
        this.model = model;
        this.token = token;
        this.json = json;
    }

    boolean enabled() { return !endpoint.isBlank(); }
    String name() { return enabled() ? model : ""; }
    record Proposal(AgentPlan.Intent intent, AgentPlan.ModelUsage usage) {}

    Proposal interpret(String text, AgentPlan.Intent previous, MovieCatalog.Definitions catalog) {
        try {
            if (model.isBlank()) throw AgentCompiler.invalid("请配置 DATATRUST_AGENT_MODEL。");
            var rules = """
                    你是 movie-dw 只读测试规划器。只返回 JSON 对象。不可返回 SQL 或任意表达式。
                    顶层只能包含 question 或 intent 其中之一。无法表达、不明确或超出能力时返回 {"question":"一句中文澄清问题"}。
                    否则返回 {"intent":{"domain":"WORK","grouping":"YEAR","start":2000,"end":2010,
                    "genre":"G_DRAMA","movieOnly":false,"keyword":null,"metrics":["COUNT"],"engines":["POSTGRES","HIVE","NEO4J"]}}。
                    previous 是上一轮计划，request 是用户本轮需求。仅修改用户明确要求改变的条件。默认三引擎、1900 到 2030、按年、COUNT、不限类型。
                    指定单一年份时 start 和 end 均为该年。按 POSTGRES、HIVE、NEO4J 的顺序列出所选引擎。
                    “电影”“剧情片”沿用数仓作品口径，默认 movieOnly=false，只有明确要求 IMDb movie 时才为 true。
                    WORK 可统计作品，年份含两端，按实体去重。grouping 为 YEAR/TOTAL/DETAIL(仅实体ID)。
                    movieOnly 为是否仅限 IMDb movie，genre 为一个目录ID或null，keyword 为英文标题子串或null。
                    REVIEW 按电影商品评论日期，可按 YEAR/MONTH/TOTAL 分组，metrics 按 COUNT/AVG/SUM 顺序选出要求的指标。
                    评论数、平均评分和评分总和对应 ["COUNT","AVG","SUM"]。评论统计使用 movieOnly=false、genre=null、keyword=null。
                    REVIEW 不支持作品条件。禁止忽略筛选、排序或业务要求。类型词典如下。
                    """ + json.writeValueAsString(catalog.genres());
            var message = new LinkedHashMap<String,Object>();
            message.put("previous",previous);
            message.put("request",text);
            var body = new LinkedHashMap<String,Object>(Map.of("model",model,"temperature",0,"response_format",Map.of("type","json_object"),
                    "messages",java.util.List.of(Map.of("role","system","content",rules),
                    Map.of("role","user","content",json.writeValueAsString(message)))));
            long start = System.nanoTime();
            var envelope = complete(body);
            long elapsed = Duration.ofNanos(System.nanoTime() - start).toMillis();
            String content = envelope.at("/choices/0/message/content").asText("");
            if (content.isBlank() || "length".equals(envelope.at("/choices/0/finish_reason").asText()))
                throw AgentCompiler.invalid("模型返回空白或不完整的计划，未执行查询。");
            var result = json.readTree(content);
            if (!result.isObject() || result.size() != 1) throw AgentCompiler.invalid("模型计划结构异常，未执行查询。");
            if (result.hasNonNull("question")) throw AgentCompiler.invalid(result.get("question").asText());
            AgentPlan.Intent intent = json.readerFor(AgentPlan.Intent.class)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                    .readValue(result.required("intent"));
            var usage = envelope.path("usage");
            return new Proposal(intent, new AgentPlan.ModelUsage(envelope.path("model").asText(model),elapsed,
                    usage.hasNonNull("prompt_tokens") ? usage.get("prompt_tokens").asInt() : null,
                    usage.hasNonNull("completion_tokens") ? usage.get("completion_tokens").asInt() : null));
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new ApiException(ErrorCode.INVALID_REQUEST,"模型连接或计划格式异常，未提交查询。请检查模型配置或重试。");
        }
    }

    private HttpRequest request(Map<String,Object> options) throws java.io.IOException {
        if (!enabled() || model.isBlank()) throw AgentCompiler.invalid("原生规划需要配置模型。");
        var body = new LinkedHashMap<>(options);
        body.put("model",model);
        body.put("temperature",0);
        URI uri = URI.create(endpoint);
        if ("api.deepseek.com".equalsIgnoreCase(uri.getHost())) {
            if (token.isBlank()) throw AgentCompiler.invalid("DeepSeek 未配置密钥。");
            body.put("thinking",Map.of("type","disabled"));
            body.putIfAbsent("max_tokens",512);
        }
        if (!"https".equals(uri.getScheme()) && !("http".equals(uri.getScheme())
                && java.util.Set.of("localhost","127.0.0.1","[::1]").contains(uri.getHost())))
            throw AgentCompiler.invalid("模型地址须为 HTTPS 或本机地址。");
        var req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(65))
                .header("Content-Type","application/json");
        if (!token.isBlank()) req.header("Authorization","Bearer " + token);
        return req.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
    }

    private void check(int status) {
        if (status != 200) throw AgentCompiler.invalid(switch (status) {
            case 401 -> "模型鉴权失败，请检查后端密钥。";
            case 402 -> "模型账户可用余额不足。";
            case 429 -> "模型请求频率受限，请稍后再试。";
            default -> "模型请求失败，HTTP " + status;
        });
    }

    com.fasterxml.jackson.databind.JsonNode complete(Map<String,Object> options)
            throws java.io.IOException, InterruptedException {
        var response = client.send(request(options), HttpResponse.BodyHandlers.ofString());
        check(response.statusCode());
        return json.readTree(response.body());
    }

    com.fasterxml.jackson.databind.JsonNode respond(Map<String,Object> options, AgentProgress progress)
            throws java.io.IOException, InterruptedException {
        var body = new LinkedHashMap<>(options);
        body.put("stream",true);
        body.put("stream_options",Map.of("include_usage",true));
        var response = client.send(request(body), HttpResponse.BodyHandlers.ofInputStream());
        try (var input = response.body()) {
            check(response.statusCode());
            // HttpRequest.timeout only covers the headers for an InputStream body.
            Thread deadline = Thread.startVirtualThread(() -> {
                try { Thread.sleep(Duration.ofSeconds(65)); input.close(); }
                catch (InterruptedException | java.io.IOException ignored) {}
            });
            try {
                var reader = new java.io.BufferedReader(new java.io.InputStreamReader(input, java.nio.charset.StandardCharsets.UTF_8));
                return ModelStream.read(reader,json,fragment -> progress.emit("delta",fragment));
            } finally {
                deadline.interrupt();
            }
        }
    }
}
