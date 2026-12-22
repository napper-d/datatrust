package com.example.datatrust.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.function.Consumer;

/** Reassemble a single chat choice. Only public text may leave this adapter incrementally. */
final class ModelStream {
    private static final class Call {
        String id, type;
        final StringBuilder name = new StringBuilder(), args = new StringBuilder();
    }

    static JsonNode read(BufferedReader input, ObjectMapper json, Consumer<String> sink) throws IOException {
        var envelope = json.createObjectNode();
        var choice = envelope.putArray("choices").addObject();
        var message = choice.putObject("message");
        var text = new StringBuilder();
        var calls = new ArrayList<Call>();
        boolean done = false;
        for (String line; (line = input.readLine()) != null;) {
            if (!line.startsWith("data:")) continue;
            var data = line.substring(5).trim();
            if (data.isEmpty()) continue;
            if ("[DONE]".equals(data)) { done = true; break; }
            var event = json.readTree(data);
            if (event.hasNonNull("error")) throw new IOException("Model stream failed");
            if (event.hasNonNull("usage")) envelope.set("usage",event.get("usage"));
            if (event.hasNonNull("model")) envelope.set("model",event.get("model"));
            var chunk = event.at("/choices/0");
            if (chunk.hasNonNull("finish_reason")) choice.set("finish_reason",chunk.get("finish_reason"));
            var delta = chunk.path("delta");
            for (var part : delta.path("tool_calls")) {
                int i = part.path("index").asInt(-1);
                if (i < 0 || i > calls.size() || i >= 8) throw new IOException("Invalid tool index");
                if (i == calls.size()) calls.add(new Call());
                var call = calls.get(i);
                if (part.hasNonNull("id")) call.id = part.get("id").asText();
                if (part.hasNonNull("type")) call.type = part.get("type").asText();
                call.name.append(part.at("/function/name").asText(""));
                call.args.append(part.at("/function/arguments").asText(""));
            }
            var fragment = delta.path("content").asText("");
            if (!fragment.isEmpty() && calls.isEmpty()) {
                text.append(fragment);
                sink.accept(fragment);
            }
        }
        if (!done || !choice.hasNonNull("finish_reason")) throw new IOException("Incomplete model stream");
        message.put("content",text.toString());
        if (!calls.isEmpty()) {
            var array = message.putArray("tool_calls");
            for (var call : calls)
                array.addObject().put("id",call.id).put("type",call.type).putObject("function")
                    .put("name",call.name.toString()).put("arguments",call.args.toString());
        }
        return envelope;
    }
}
