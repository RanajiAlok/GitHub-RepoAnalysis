package com.repoanalyser.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
public class OllamaService {

    @Value("${ollama.base-url}")
    private String baseUrl;

    @Value("${ollama.model}")
    private String model;

    @Value("${ollama.num-threads:4}")
    private int numThreads;

    @Value("${ollama.num-ctx:4096}")
    private int numCtx;

    private final RestTemplate restTemplate;
    private final ObjectMapper mapper = new ObjectMapper();

    public OllamaService() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        // With stream=true this covers the gap between SSE chunks AND the initial
        // prefill silence (Ollama processes the prompt before emitting the first token).
        // 300 s handles prefill on CPU; actual generation at 400 tokens is ~60-90 s.
        factory.setReadTimeout(300_000);
        this.restTemplate = new RestTemplate(factory);
    }

    /**
     * Calls Ollama via /v1/chat/completions with stream=true (SSE).
     *
     * Why streaming: with stream=false Spring waits for the ENTIRE response
     * before returning. On CPU, llama3.1 generates ~3-5 tok/s so 1500 tokens
     * takes 5-8 min — exceeding any sane HTTP timeout.
     *
     * With stream=true Ollama flushes each token immediately. The read
     * timeout now applies to the gap between tokens (< 1 s), so we never
     * time out regardless of total generation time.
     */
    public String call(String systemPrompt,
                       List<Map<String, String>> userMessages,
                       int maxTokens) {

        String url = baseUrl + "/v1/chat/completions";

        // ── Build request body ────────────────────────────────────────
        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", systemPrompt));
        messages.addAll(userMessages);

        Map<String, Object> options = new HashMap<>();
        options.put("num_thread", numThreads);   // use all configured CPU cores
        options.put("num_ctx",    numCtx);        // limit KV-cache RAM

        Map<String, Object> body = new HashMap<>();
        body.put("model",       model);
        body.put("messages",    messages);
        body.put("max_tokens",  maxTokens);
        body.put("temperature", 0.1);
        body.put("stream",      true);            // SSE — key change
        body.put("options",     options);

        try {
            String bodyJson = mapper.writeValueAsString(body);
            System.out.println("Calling Ollama [model=" + model
                    + ", max_tokens=" + maxTokens
                    + ", threads=" + numThreads
                    + ", num_ctx=" + numCtx + "]");

            // ── Stream SSE response ───────────────────────────────────
            String result = restTemplate.execute(
                url,
                HttpMethod.POST,
                req -> {
                    req.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                    req.getBody().write(bodyJson.getBytes(StandardCharsets.UTF_8));
                },
                resp -> {
                    StringBuilder content = new StringBuilder();
                    int tokenCount = 0;

                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(resp.getBody(), StandardCharsets.UTF_8))) {

                        String line;
                        while ((line = reader.readLine()) != null) {
                            // SSE format: "data: <json>" or "data: [DONE]"
                            if (!line.startsWith("data: ")) continue;
                            String data = line.substring(6).trim();
                            if ("[DONE]".equals(data)) break;

                            try {
                                JsonNode chunk = mapper.readTree(data);
                                JsonNode delta = chunk
                                        .path("choices").path(0)
                                        .path("delta").path("content");
                                if (!delta.isMissingNode() && !delta.isNull()) {
                                    content.append(delta.asText());
                                    tokenCount++;
                                    if (tokenCount % 100 == 0) {
                                        System.out.println("Streaming... ~"
                                                + tokenCount + " tokens, "
                                                + content.length() + " chars");
                                    }
                                }

                                // Stop early if the model signals it's done
                                String finishReason = chunk
                                        .path("choices").path(0)
                                        .path("finish_reason").asText("");
                                if ("stop".equals(finishReason) || "length".equals(finishReason)) {
                                    break;
                                }
                            } catch (Exception ignored) {
                                // Skip malformed/empty SSE chunks
                            }
                        }
                    }

                    System.out.println("Stream complete: ~" + tokenCount
                            + " tokens, " + content.length() + " chars");
                    return content.toString();
                }
            );

            return result != null ? result : "";

        } catch (Exception e) {
            System.out.println("Ollama API error: " + e.getMessage());
            System.out.println("Make sure Ollama is running: ollama serve");
            throw new RuntimeException("Ollama is not running or unreachable. Run: ollama serve", e);
        }
    }
}
