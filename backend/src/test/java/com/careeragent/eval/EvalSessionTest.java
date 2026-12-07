package com.careeragent.eval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.careeragent.AppContext;
import com.careeragent.llm.LLMClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class EvalSessionTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void returnsErrorStyleAndUtf8AnswersForTwoInputs() throws Exception {
        LLMClient fakeLlm = prompt -> prompt.contains("first")
                ? "{\"tool\":\"none\",\"answer\":\"Error: expected agent message\"}"
                : "{\"tool\":\"none\",\"answer\":\"Caf\u00e9 \u2014 r\u00e9sum\u00e9\"}";
        AppContext context = AppContext.withLlm(fakeLlm);
        String requests = ""
                + "{\"id\":\"case-1\",\"input\":\"first\",\"otlp\":{}}\n"
                + "{\"id\":\"case-2\",\"input\":\"second\",\"otlp\":{}}\n";
        ByteArrayOutputStream protocol = runSession(context, requests);

        String[] lines = protocol.toString(StandardCharsets.UTF_8).split("\\R");
        assertEquals(2, lines.length);
        JsonNode first = MAPPER.readTree(lines[0]);
        JsonNode second = MAPPER.readTree(lines[1]);
        assertEquals("case-1", first.path("id").asText());
        assertEquals("case-2", second.path("id").asText());
        assertEquals("Error: expected agent message", first.path("output").asText());
        assertEquals("Caf\u00e9 \u2014 r\u00e9sum\u00e9", second.path("output").asText());
        assertEquals(false, first.path("telemetry_export_ok").asBoolean());
        assertEquals(false, second.path("telemetry_export_ok").asBoolean());
    }

    @Test
    void aiRequestFailedAnswerThrowsIOException() {
        AppContext context = AppContext.withLlm(
                prompt -> "{\"tool\":\"none\",\"answer\":\"AI request failed: unavailable\"}");
        assertThrows(IOException.class, () -> runSession(context,
                "{\"id\":\"failure\",\"input\":\"hello\",\"otlp\":{}}\n"));
    }

    @Test
    void skipsBlankLinesBetweenRequests() throws Exception {
        AppContext context = AppContext.withLlm(
                prompt -> "{\"tool\":\"none\",\"answer\":\"ok\"}");
        ByteArrayOutputStream protocol = runSession(context,
                "{\"id\":\"one\",\"input\":\"first\",\"otlp\":{}}\n\n"
                        + "  \n{\"id\":\"two\",\"input\":\"second\",\"otlp\":{}}\n");

        String[] lines = protocol.toString(StandardCharsets.UTF_8).split("\\R");
        assertEquals(2, lines.length);
        assertEquals("one", MAPPER.readTree(lines[0]).path("id").asText());
        assertEquals("two", MAPPER.readTree(lines[1]).path("id").asText());
    }

    private static ByteArrayOutputStream runSession(AppContext context, String requests) throws Exception {
        ByteArrayOutputStream protocol = new ByteArrayOutputStream();
        ByteArrayOutputStream diagnostics = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(protocol, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(diagnostics, true, StandardCharsets.UTF_8)) {
            EvalSession.run(new ByteArrayInputStream(requests.getBytes(StandardCharsets.UTF_8)),
                    out, err, context.agent);
        }
        return protocol;
    }
}
