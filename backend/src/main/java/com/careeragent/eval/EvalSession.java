package com.careeragent.eval;

import com.careeragent.agent.AgentController;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/** JSON-lines protocol adapter used by the KUMA evaluation runner. */
public final class EvalSession {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private EvalSession() {
    }

    public static void run(InputStream input, PrintStream protocolOut, PrintStream diagnostics,
                           AgentController agent) throws IOException {
        PrintStream originalOut = System.out;
        try {
            System.setOut(diagnostics);
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(input, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                JsonNode request = MAPPER.readTree(line);
                JsonNode id = request.get("id");
                JsonNode userInput = request.get("input");
                JsonNode otlp = request.get("otlp");
                if (id == null || userInput == null || !userInput.isTextual()
                        || otlp == null || !otlp.isObject()) {
                    throw new IOException("Each request must contain id, string input, and otlp object.");
                }

                String answer = agent.handle(userInput.textValue());
                if (answer.startsWith("AI request failed:")) {
                    throw new IOException("Agent execution failed: " + answer);
                }
                ObjectNode response = MAPPER.createObjectNode();
                response.set("id", id);
                response.put("output", answer);
                response.put("telemetry_export_ok", false);
                protocolOut.write(MAPPER.writeValueAsString(response).getBytes(StandardCharsets.UTF_8));
                protocolOut.write('\n');
                protocolOut.flush();
                if (protocolOut.checkError()) {
                    throw new IOException("Response pipe closed.");
                }
            }
        } finally {
            System.setOut(originalOut);
        }
    }

}
