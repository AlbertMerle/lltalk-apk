package dev.albert.lltalk;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ApiClient {

    private static final int MAX_TOOL_ROUNDS = 5;

    public static final class Config {
        public final String provider;
        public final String baseUrl;
        public final String apiKey;
        public final String model;
        public final String systemPrompt;
        public final boolean veniceMode;
        public final String veniceWebSearch;
        public final boolean veniceWebCitations;
        public final boolean veniceWebScraping;
        public final boolean veniceIncludeSystemPrompt;
        public final String veniceCharacterSlug;
        public final boolean researchEnabled;
        public final String researchMode;
        public final WebResearcher.SearchConfig searchConfig;

        public Config(
                String provider,
                String baseUrl,
                String apiKey,
                String model,
                String systemPrompt,
                boolean veniceMode,
                String veniceWebSearch,
                boolean veniceWebCitations,
                boolean veniceWebScraping,
                boolean veniceIncludeSystemPrompt,
                String veniceCharacterSlug,
                boolean researchEnabled,
                String researchMode,
                WebResearcher.SearchConfig searchConfig
        ) {
            this.provider = provider;
            this.baseUrl = baseUrl == null ? "" : baseUrl;
            this.apiKey = apiKey == null ? "" : apiKey;
            this.model = model == null ? "" : model;
            this.systemPrompt = systemPrompt == null ? "" : systemPrompt;
            this.veniceMode = veniceMode;
            this.veniceWebSearch = veniceWebSearch == null ? Prefs.WEB_SEARCH_OFF : veniceWebSearch;
            this.veniceWebCitations = veniceWebCitations;
            this.veniceWebScraping = veniceWebScraping;
            this.veniceIncludeSystemPrompt = veniceIncludeSystemPrompt;
            this.veniceCharacterSlug = veniceCharacterSlug == null ? "" : veniceCharacterSlug;
            this.researchEnabled = researchEnabled;
            this.researchMode = researchMode == null ? Prefs.RESEARCH_MODE_AGENTIC : researchMode;
            this.searchConfig = searchConfig != null
                    ? searchConfig
                    : new WebResearcher.SearchConfig(WebResearcher.BACKEND_BUILTIN, "", "");
        }
    }

    public static final class ModelsResult {
        public final boolean ok;
        public final List<String> models;
        public final String error;

        public ModelsResult(boolean ok, List<String> models, String error) {
            this.ok = ok;
            this.models = models;
            this.error = error;
        }
    }

    public interface StreamCallback {
        void onStatus(String statusLine);
        void onThinking(String thinkingText);
        void onAnswer(String answerText);
        void onDone(String finalAnswer, String errorMessage);
    }

    public static ModelsResult fetchModels(Config config) {
        if (config.baseUrl.isEmpty()) {
            return new ModelsResult(false, Collections.emptyList(), "No endpoint configured");
        }

        HttpURLConnection conn = null;
        try {
            URL url = new URL(config.baseUrl + "/models");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(7000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("Accept", "application/json");
            if (!config.apiKey.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + config.apiKey);
            }

            int code = conn.getResponseCode();
            String body = readAll(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
            if (code >= 200 && code < 300) {
                List<String> models = parseModelIds(body, config.veniceMode);
                return new ModelsResult(true, models, null);
            }

            String err = extractError(body, "HTTP " + code);
            if (code == 401 || code == 403) {
                return new ModelsResult(false, Collections.emptyList(),
                        config.apiKey.isEmpty() ? "API key required (HTTP " + code + ")" : err);
            }

            if (!config.veniceMode && checkLocalHealth(config)) {
                return new ModelsResult(true, Collections.emptyList(), null);
            }

            return new ModelsResult(false, Collections.emptyList(), err);
        } catch (Exception e) {
            return new ModelsResult(false, Collections.emptyList(),
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static boolean checkLocalHealth(Config config) {
        HttpURLConnection conn = null;
        try {
            String root = config.baseUrl.endsWith("/v1")
                    ? config.baseUrl.substring(0, config.baseUrl.length() - 3)
                    : config.baseUrl;
            URL url = new URL(root + "/health");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(4000);
            int code = conn.getResponseCode();
            return code >= 200 && code < 300;
        } catch (Exception ignored) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static List<String> parseModelIds(String json, boolean veniceMode) {
        List<String> ids = new ArrayList<>();
        try {
            JSONObject root = new JSONObject(json);
            JSONArray data = root.optJSONArray("data");
            if (data != null) {
                for (int i = 0; i < data.length(); i++) {
                    JSONObject item = data.optJSONObject(i);
                    if (item == null) continue;
                    if (veniceMode && item.has("type")) {
                        String type = item.optString("type", "");
                        if (!type.isEmpty() && !"text".equalsIgnoreCase(type)) {
                            continue;
                        }
                    }
                    String id = item.optString("id", "").trim();
                    if (!id.isEmpty()) {
                        ids.add(id);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return ids;
    }

    /**
     * Entry point for chat turns. Runs either:
     *  - Standard streaming chat (when research is OFF)
     *  - Always-Search harness (searches + reads top pages before answering)
     *  - Agentic Tool Loop harness (exposes web_search + fetch_webpage OpenAI tools,
     *    executes up to MAX_TOOL_ROUNDS, and automatically falls back to Always-Search
     *    if the endpoint rejects tool definitions).
     */
    public static void streamChat(
            Config config,
            List<ChatMessage> history,
            StreamCallback callback,
            AtomicBoolean cancelled,
            HttpURLConnection[] activeConnHolder
    ) {
        try {
            if (!config.researchEnabled) {
                JSONArray msgs = buildBaseMessages(config.systemPrompt, history);
                TurnResult res = executeSingleTurn(config, msgs, false, callback, cancelled, activeConnHolder);
                callback.onDone(res.answer, res.error);
                return;
            }

            if (Prefs.RESEARCH_MODE_ALWAYS.equals(config.researchMode)) {
                runAlwaysSearchTurn(config, history, callback, cancelled, activeConnHolder);
                return;
            }

            // Agentic tool-calling research loop
            String sysPrompt = appendResearchInstructions(config.systemPrompt);
            JSONArray workingMsgs = buildBaseMessages(sysPrompt, history);

            for (int round = 0; round < MAX_TOOL_ROUNDS; round++) {
                if (cancelled.get()) {
                    callback.onDone("", null);
                    return;
                }

                TurnResult res = executeSingleTurn(config, workingMsgs, true, callback, cancelled, activeConnHolder);

                // If the server/model doesn't support OpenAI tools, fall back to pre-search seamlessly!
                if (round == 0 && res.httpStatus >= 400 && res.httpStatus < 500
                        && res.toolCalls.isEmpty() && res.answer.isEmpty()) {
                    callback.onStatus("Endpoint doesn't support tools — running web research…");
                    runAlwaysSearchTurn(config, history, callback, cancelled, activeConnHolder);
                    return;
                }

                if (cancelled.get()) {
                    callback.onDone(res.answer, null);
                    return;
                }

                if (res.error != null && res.toolCalls.isEmpty()) {
                    callback.onDone(res.answer, res.error);
                    return;
                }

                if (res.toolCalls.isEmpty()) {
                    callback.onDone(res.answer, res.error);
                    return;
                }

                // Append assistant message containing tool_calls
                JSONObject assistantToolMsg = new JSONObject();
                assistantToolMsg.put("role", "assistant");
                if (!res.answer.isEmpty()) {
                    assistantToolMsg.put("content", res.answer);
                } else {
                    assistantToolMsg.put("content", JSONObject.NULL);
                }
                JSONArray tcArray = new JSONArray();
                for (ToolCall tc : res.toolCalls) {
                    JSONObject tcObj = new JSONObject();
                    tcObj.put("id", tc.id);
                    tcObj.put("type", "function");
                    JSONObject fn = new JSONObject();
                    fn.put("name", tc.name);
                    fn.put("arguments", tc.arguments);
                    tcObj.put("function", fn);
                    tcArray.put(tcObj);
                }
                assistantToolMsg.put("tool_calls", tcArray);
                workingMsgs.put(assistantToolMsg);

                // Execute each tool call on-device
                for (ToolCall tc : res.toolCalls) {
                    if (cancelled.get()) {
                        callback.onDone("", null);
                        return;
                    }
                    String toolOutput = executeResearchTool(config.searchConfig, tc, callback);
                    JSONObject toolMsg = new JSONObject();
                    toolMsg.put("role", "tool");
                    toolMsg.put("tool_call_id", tc.id);
                    toolMsg.put("content", toolOutput);
                    workingMsgs.put(toolMsg);
                }

                callback.onStatus("Synthesizing research…");
            }

            // Final synthesis pass without tools if we hit MAX_TOOL_ROUNDS
            TurnResult finalRes = executeSingleTurn(config, workingMsgs, false, callback, cancelled, activeConnHolder);
            callback.onDone(finalRes.answer, finalRes.error);
        } catch (Exception e) {
            if (cancelled.get()) {
                callback.onDone("", null);
            } else {
                String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                callback.onDone("", "Error: " + msg);
            }
        }
    }

    private static void runAlwaysSearchTurn(
            Config config,
            List<ChatMessage> history,
            StreamCallback callback,
            AtomicBoolean cancelled,
            HttpURLConnection[] activeConnHolder
    ) throws Exception {
        String latestUserMsg = "";
        for (int i = history.size() - 1; i >= 0; i--) {
            if (history.get(i).role == ChatMessage.ROLE_USER) {
                latestUserMsg = history.get(i).content;
                break;
            }
        }

        StringBuilder researchBlock = new StringBuilder();
        researchBlock.append("=== LIVE INTERNET RESEARCH CONTEXT ===\n");

        // 1. Fetch any direct URLs the user pasted
        List<String> pastedUrls = WebResearcher.extractUrls(latestUserMsg);
        for (String u : pastedUrls) {
            if (cancelled.get()) {
                callback.onDone("", null);
                return;
            }
            callback.onStatus("Reading: " + shortUrl(u));
            researchBlock.append("\n--- Fetched Page ---\n")
                    .append(WebResearcher.fetchWebpage(u, 4000))
                    .append("\n");
        }

        // 2. Search the web for the user's question
        if (!latestUserMsg.trim().isEmpty()) {
            String query = latestUserMsg.trim();
            if (query.length() > 220) {
                query = query.substring(0, 220);
            }
            callback.onStatus("Searching: \"" + shorten(query, 48) + "\"");
            WebResearcher.SearchResponse sr = WebResearcher.search(config.searchConfig, query, 5);
            researchBlock.append("\n").append(WebResearcher.formatSearchResults(query, sr)).append("\n");

            // 3. Read top 2 result pages for deeper context
            int fetched = 0;
            for (WebResearcher.SearchResult r : sr.results) {
                if (cancelled.get()) {
                    callback.onDone("", null);
                    return;
                }
                if (fetched >= 2) break;
                if (r.url.isEmpty() || pastedUrls.contains(r.url)) continue;
                callback.onStatus("Reading: " + shortUrl(r.url));
                String page = WebResearcher.fetchWebpage(r.url, 3200);
                if (!page.startsWith("Error")) {
                    researchBlock.append("\n--- Source Excerpt: ").append(r.title).append(" ---\n")
                            .append(page).append("\n");
                    fetched++;
                }
            }
        }

        if (cancelled.get()) {
            callback.onDone("", null);
            return;
        }

        callback.onStatus("Answering with research…");
        String combinedSys = (config.systemPrompt.isEmpty() ? "" : config.systemPrompt + "\n\n")
                + "Use the live internet research below to answer accurately. Cite relevant source URLs in your reply.\n\n"
                + researchBlock;
        JSONArray msgs = buildBaseMessages(combinedSys, history);
        TurnResult res = executeSingleTurn(config, msgs, false, callback, cancelled, activeConnHolder);
        callback.onDone(res.answer, res.error);
    }

    private static String executeResearchTool(
            WebResearcher.SearchConfig searchCfg,
            ToolCall tc,
            StreamCallback callback
    ) {
        try {
            JSONObject args = tc.arguments != null && !tc.arguments.trim().isEmpty()
                    ? new JSONObject(tc.arguments)
                    : new JSONObject();

            if ("web_search".equals(tc.name)) {
                String query = args.optString("query", "").trim();
                int maxResults = args.optInt("max_results", 5);
                callback.onStatus("Searching: \"" + shorten(query, 48) + "\"");
                WebResearcher.SearchResponse resp = WebResearcher.search(searchCfg, query, maxResults);
                return WebResearcher.formatSearchResults(query, resp);
            } else if ("fetch_webpage".equals(tc.name)) {
                String url = args.optString("url", "").trim();
                callback.onStatus("Reading: " + shortUrl(url));
                return WebResearcher.fetchWebpage(url, 6000);
            } else {
                return "Unknown tool: " + tc.name;
            }
        } catch (Exception e) {
            return "Tool error (" + tc.name + "): " + e.getMessage();
        }
    }

    private static String appendResearchInstructions(String userSysPrompt) {
        String base = userSysPrompt == null ? "" : userSysPrompt.trim();
        String instr = "You have internet research tools available: `web_search` (search the web) and `fetch_webpage` (read a URL's text). "
                + "When the user asks for current facts, documentation, or research, call `web_search` and `fetch_webpage` to verify before answering, and cite source URLs.";
        return base.isEmpty() ? instr : base + "\n\n" + instr;
    }

    private static JSONArray buildBaseMessages(String systemPrompt, List<ChatMessage> history) throws Exception {
        JSONArray msgs = new JSONArray();
        if (systemPrompt != null && !systemPrompt.trim().isEmpty()) {
            JSONObject sys = new JSONObject();
            sys.put("role", "system");
            sys.put("content", systemPrompt.trim());
            msgs.put(sys);
        }
        for (ChatMessage m : history) {
            if (m.role != ChatMessage.ROLE_USER && m.role != ChatMessage.ROLE_ASSISTANT) continue;
            JSONObject item = new JSONObject();
            item.put("role", m.apiRole());
            item.put("content", m.content);
            msgs.put(item);
        }
        return msgs;
    }

    private static JSONArray buildResearchToolsSchema() throws Exception {
        JSONArray tools = new JSONArray();

        // web_search tool
        JSONObject searchProps = new JSONObject();
        searchProps.put("query", new JSONObject()
                .put("type", "string")
                .put("description", "Search query to look up on the internet"));
        searchProps.put("max_results", new JSONObject()
                .put("type", "integer")
                .put("description", "Maximum number of results to return (1-8, default 5)"));
        JSONObject searchParams = new JSONObject()
                .put("type", "object")
                .put("properties", searchProps)
                .put("required", new JSONArray().put("query"));
        tools.put(new JSONObject()
                .put("type", "function")
                .put("function", new JSONObject()
                        .put("name", "web_search")
                        .put("description", "Search the internet and return matching titles, URLs, and snippets.")
                        .put("parameters", searchParams)));

        // fetch_webpage tool
        JSONObject fetchProps = new JSONObject();
        fetchProps.put("url", new JSONObject()
                .put("type", "string")
                .put("description", "Full http:// or https:// URL of the webpage to read"));
        JSONObject fetchParams = new JSONObject()
                .put("type", "object")
                .put("properties", fetchProps)
                .put("required", new JSONArray().put("url"));
        tools.put(new JSONObject()
                .put("type", "function")
                .put("function", new JSONObject()
                        .put("name", "fetch_webpage")
                        .put("description", "Fetch and extract readable plain text from a webpage URL.")
                        .put("parameters", fetchParams)));

        return tools;
    }

    private static final class ToolCall {
        String id;
        String name;
        String arguments;

        ToolCall(String id, String name, String arguments) {
            this.id = id;
            this.name = name;
            this.arguments = arguments;
        }
    }

    private static final class ToolCallAccumulator {
        String id = "";
        String name = "";
        final StringBuilder args = new StringBuilder();
    }

    private static final class TurnResult {
        final int httpStatus;
        final String answer;
        final String error;
        final List<ToolCall> toolCalls;

        TurnResult(int httpStatus, String answer, String error, List<ToolCall> toolCalls) {
            this.httpStatus = httpStatus;
            this.answer = answer == null ? "" : answer;
            this.error = error;
            this.toolCalls = toolCalls == null ? Collections.emptyList() : toolCalls;
        }
    }

    private static TurnResult executeSingleTurn(
            Config config,
            JSONArray messages,
            boolean includeTools,
            StreamCallback callback,
            AtomicBoolean cancelled,
            HttpURLConnection[] activeConnHolder
    ) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(config.baseUrl + "/chat/completions");
            conn = (HttpURLConnection) url.openConnection();
            if (activeConnHolder != null && activeConnHolder.length > 0) {
                activeConnHolder[0] = conn;
            }
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(120000);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "text/event-stream");
            if (!config.apiKey.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + config.apiKey);
            }

            JSONObject payload = buildChatPayload(config, messages, includeTools);
            byte[] bodyBytes = payload.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bodyBytes);
                os.flush();
            }

            if (cancelled.get()) {
                return new TurnResult(0, "", null, null);
            }

            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                String errBody = readAll(conn.getErrorStream());
                String err = extractError(errBody, "HTTP " + code);
                return new TurnResult(code, "", err, null);
            }

            String contentType = conn.getContentType();
            boolean isJsonNonStream = contentType != null
                    && contentType.toLowerCase().contains("application/json")
                    && !contentType.toLowerCase().contains("text/event-stream");

            if (isJsonNonStream) {
                String body = readAll(conn.getInputStream());
                return parseNonStreamingResponse(code, body, callback);
            }

            StringBuilder raw = new StringBuilder();
            StringBuilder reasoning = new StringBuilder();
            Map<Integer, ToolCallAccumulator> tcMap = new TreeMap<>();
            String streamErr = null;
            String lastAnswer = "";

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while (!cancelled.get() && (line = reader.readLine()) != null) {
                    String trimmed = line.trim();
                    if (!trimmed.startsWith("data:")) continue;
                    String data = trimmed.substring(5).trim();
                    if ("[DONE]".equals(data)) break;
                    if (data.isEmpty()) continue;

                    try {
                        JSONObject obj = new JSONObject(data);
                        if (obj.has("error") && !obj.isNull("error")) {
                            Object errObj = obj.get("error");
                            if (errObj instanceof JSONObject) {
                                streamErr = ((JSONObject) errObj).optString("message", errObj.toString());
                            } else {
                                streamErr = String.valueOf(errObj);
                            }
                            continue;
                        }

                        JSONArray choices = obj.optJSONArray("choices");
                        if (choices == null || choices.length() == 0) continue;
                        JSONObject choice0 = choices.optJSONObject(0);
                        if (choice0 == null) continue;
                        JSONObject delta = choice0.optJSONObject("delta");
                        if (delta == null) continue;

                        // Accumulate streaming tool_calls
                        JSONArray deltaTcs = delta.optJSONArray("tool_calls");
                        if (deltaTcs != null) {
                            for (int i = 0; i < deltaTcs.length(); i++) {
                                JSONObject tcChunk = deltaTcs.optJSONObject(i);
                                if (tcChunk == null) continue;
                                int idx = tcChunk.optInt("index", i);
                                ToolCallAccumulator acc = tcMap.get(idx);
                                if (acc == null) {
                                    acc = new ToolCallAccumulator();
                                    tcMap.put(idx, acc);
                                }
                                String id = tcChunk.optString("id", "");
                                if (!id.isEmpty()) acc.id = id;
                                JSONObject fn = tcChunk.optJSONObject("function");
                                if (fn != null) {
                                    String name = fn.optString("name", "");
                                    if (!name.isEmpty()) acc.name += name;
                                    if (fn.has("arguments") && !fn.isNull("arguments")) {
                                        acc.args.append(fn.optString("arguments", ""));
                                    }
                                }
                            }
                        }

                        boolean changed = false;
                        String rDelta = delta.optString("reasoning_content", "");
                        if (rDelta.isEmpty()) {
                            rDelta = delta.optString("reasoning", "");
                        }
                        if (!rDelta.isEmpty()) {
                            reasoning.append(rDelta);
                            changed = true;
                        }
                        if (delta.has("content") && !delta.isNull("content")) {
                            String cDelta = delta.optString("content", "");
                            if (!cDelta.isEmpty()) {
                                raw.append(cDelta);
                                changed = true;
                            }
                        }

                        if (changed && tcMap.isEmpty()) {
                            ParsedStream parsed = splitThinkTags(raw.toString(), reasoning.toString());
                            if (!parsed.answer.isEmpty()) {
                                lastAnswer = parsed.answer;
                                callback.onAnswer(parsed.answer);
                            } else if (!parsed.thinking.trim().isEmpty()) {
                                callback.onThinking(parsed.thinking.replaceFirst("^\\s+", ""));
                            }
                        }
                    } catch (Exception ignored) {
                    }
                }
            }

            List<ToolCall> toolCalls = new ArrayList<>();
            int fallbackIdx = 0;
            for (ToolCallAccumulator acc : tcMap.values()) {
                if (acc.name.isEmpty()) continue;
                String id = acc.id.isEmpty() ? ("call_" + (++fallbackIdx)) : acc.id;
                toolCalls.add(new ToolCall(id, acc.name, acc.args.toString()));
            }

            ParsedStream finalParsed = splitThinkTags(raw.toString(), reasoning.toString());
            String finalAnswer = cancelled.get() ? lastAnswer : finalParsed.answer;
            return new TurnResult(code, finalAnswer, streamErr, toolCalls);
        } catch (Exception e) {
            if (cancelled.get()) {
                return new TurnResult(0, "", null, null);
            }
            String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            return new TurnResult(0, "", "Network error: " + msg, null);
        } finally {
            if (activeConnHolder != null && activeConnHolder.length > 0 && activeConnHolder[0] == conn) {
                activeConnHolder[0] = null;
            }
            if (conn != null) conn.disconnect();
        }
    }

    private static TurnResult parseNonStreamingResponse(int code, String body, StreamCallback callback) {
        try {
            JSONObject obj = new JSONObject(body);
            if (obj.has("error") && !obj.isNull("error")) {
                return new TurnResult(code, "", extractError(body, "API error"), null);
            }
            JSONArray choices = obj.optJSONArray("choices");
            if (choices != null && choices.length() > 0) {
                JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
                if (msg != null) {
                    List<ToolCall> toolCalls = new ArrayList<>();
                    JSONArray tcs = msg.optJSONArray("tool_calls");
                    if (tcs != null) {
                        for (int i = 0; i < tcs.length(); i++) {
                            JSONObject tc = tcs.optJSONObject(i);
                            if (tc == null) continue;
                            JSONObject fn = tc.optJSONObject("function");
                            if (fn == null) continue;
                            String id = tc.optString("id", "call_" + (i + 1));
                            String name = fn.optString("name", "");
                            String args = fn.optString("arguments", "{}");
                            if (!name.isEmpty()) {
                                toolCalls.add(new ToolCall(id, name, args));
                            }
                        }
                    }

                    String content = msg.isNull("content") ? "" : msg.optString("content", "");
                    String reasoning = msg.optString("reasoning_content", "");
                    ParsedStream parsed = splitThinkTags(content, reasoning);
                    if (toolCalls.isEmpty() && !parsed.answer.isEmpty()) {
                        callback.onAnswer(parsed.answer);
                    }
                    return new TurnResult(code, parsed.answer, null, toolCalls);
                }
            }
            return new TurnResult(code, "", "Empty response from server", null);
        } catch (Exception e) {
            return new TurnResult(code, "", "Invalid JSON response: " + e.getMessage(), null);
        }
    }

    private static JSONObject buildChatPayload(
            Config config,
            JSONArray messages,
            boolean includeTools
    ) throws Exception {
        JSONObject payload = new JSONObject();
        if (!config.model.isEmpty()) {
            payload.put("model", config.model);
        } else if (!config.veniceMode) {
            payload.put("model", "local");
        }
        payload.put("stream", true);
        payload.put("messages", messages);

        if (includeTools) {
            payload.put("tools", buildResearchToolsSchema());
            payload.put("tool_choice", "auto");
        }

        if (config.veniceMode) {
            JSONObject vp = new JSONObject();
            if (!Prefs.WEB_SEARCH_OFF.equals(config.veniceWebSearch)) {
                vp.put("enable_web_search", config.veniceWebSearch);
            }
            if (config.veniceWebCitations) {
                vp.put("enable_web_citations", true);
            }
            if (config.veniceWebScraping) {
                vp.put("enable_web_scraping", true);
            }
            if (!config.veniceIncludeSystemPrompt) {
                vp.put("include_venice_system_prompt", false);
            }
            if (!config.veniceCharacterSlug.isEmpty()) {
                vp.put("character_slug", config.veniceCharacterSlug);
            }
            if (vp.length() > 0) {
                payload.put("venice_parameters", vp);
            }
        }

        return payload;
    }

    private static final class ParsedStream {
        final String thinking;
        final String answer;

        ParsedStream(String thinking, String answer) {
            this.thinking = thinking;
            this.answer = answer;
        }
    }

    private static ParsedStream splitThinkTags(String raw, String reasoning) {
        String think = reasoning;
        String answer = raw;
        int open = raw.indexOf("<think>");
        if (open >= 0) {
            int close = raw.indexOf("</think>", open);
            if (close >= 0) {
                think = think + raw.substring(open + 7, close);
                answer = raw.substring(0, open) + raw.substring(close + 8);
            } else {
                think = think + raw.substring(open + 7);
                answer = raw.substring(0, open);
            }
        }
        answer = answer.replaceFirst("^\\s+", "");
        return new ParsedStream(think, answer);
    }

    private static String shortUrl(String url) {
        if (url == null) return "";
        String s = url.replaceFirst("^https?://", "");
        return shorten(s, 48);
    }

    private static String shorten(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) + "…" : s;
    }

    private static String readAll(InputStream is) throws IOException {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            char[] buf = new char[4096];
            int n;
            while ((n = br.read(buf)) >= 0) {
                sb.append(buf, 0, n);
            }
        }
        return sb.toString();
    }

    private static String extractError(String body, String fallback) {
        if (body == null || body.trim().isEmpty()) return fallback;
        try {
            JSONObject obj = new JSONObject(body);
            if (obj.has("error") && !obj.isNull("error")) {
                Object err = obj.get("error");
                if (err instanceof JSONObject) {
                    String msg = ((JSONObject) err).optString("message", "");
                    if (!msg.isEmpty()) return msg;
                }
                return String.valueOf(err);
            }
            if (obj.has("message")) {
                String msg = obj.optString("message", "");
                if (!msg.isEmpty()) return msg;
            }
        } catch (Exception ignored) {
        }
        String trimmed = body.trim();
        return trimmed.length() > 200 ? trimmed.substring(0, 200) + "…" : trimmed;
    }
}
