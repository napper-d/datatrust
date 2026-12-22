package com.example.datatrust.agent;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;

class ModelStreamTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test void exposesOnlyPublicText() throws IOException {
        var output = new ArrayList<String>();
        var response = ModelStream.read(new BufferedReader(new StringReader("""
                : keep-alive
                data: {"choices":[{"delta":{"reasoning_content":"secret"}}]}
                data: {"choices":[{"delta":{"content":"你好"}}]}

                data: {"choices":[{"delta":{"content":"！"},"finish_reason":"stop"}]}
                data: {"choices":[],"usage":{"completion_tokens":4}}
                data: [DONE]
                """)),json,output::add);
        assertEquals(java.util.List.of("你好","！"),output);
        assertEquals("你好！",response.at("/choices/0/message/content").asText());
        assertEquals(4,response.at("/usage/completion_tokens").asInt());
        assertFalse(response.toString().contains("secret"));
    }

    @Test void assemblesCallsWithoutExposingFragments() throws IOException {
        var response = ModelStream.read(new BufferedReader(new StringReader("""
                data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"a","type":"function","function":{"name":"plan_query","arguments":"{"}}]}}]}
                data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"}"}}]},"finish_reason":"tool_calls"}]}
                data: [DONE]
                """)),json,s -> fail());
        assertEquals("{}",response.at("/choices/0/message/tool_calls/0/function/arguments").asText());
        assertEquals("plan_query",response.at("/choices/0/message/tool_calls/0/function/name").asText());
    }

    @Test void incompleteResponsesFailClosed() {
        for (String raw : java.util.List.of("data: [DONE]", "data: {\"choices\":[{\"finish_reason\":\"stop\"}]}",
                "data: {\"error\":\"failed\"}", "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":-1}]}}]}"))
            assertThrows(IOException.class, () -> ModelStream.read(new BufferedReader(new StringReader(raw)),json,s -> fail()));
    }
}
