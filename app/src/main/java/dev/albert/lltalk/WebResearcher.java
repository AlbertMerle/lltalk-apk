package dev.albert.lltalk;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * On-device internet research engine for LLTalk.
 * Supports zero-key built-in APIs (Wikipedia + DuckDuckGo Instant Answer),
 * self-hosted SearXNG, Tavily Search API, Brave Search API, and direct webpage fetching.
 */
public final class WebResearcher {

    public static final String BACKEND_BUILTIN = "builtin";
    public static final String BACKEND_SEARXNG = "searxng";
    public static final String BACKEND_TAVILY = "tavily";
    public static final String BACKEND_BRAVE = "brave";

    private static final String USER_AGENT = "LLTalk-Android/0.1 (Internet Research Harness)";
    private static final int MAX_DOWNLOAD_BYTES = 256 * 1024;
    private static final Pattern URL_PATTERN = Pattern.compile("https?://[^\\s<>\"'\\)\\]]+");

    public static final class SearchConfig {
        public final String backend;
        public final String searxngUrl;
        public final String searchApiKey;

        public SearchConfig(String backend, String searxngUrl, String searchApiKey) {
            this.backend = backend == null ? BACKEND_BUILTIN : backend;
            this.searxngUrl = searxngUrl == null ? "" : searxngUrl.trim();
            this.searchApiKey = searchApiKey == null ? "" : searchApiKey.trim();
        }
    }

    public static final class SearchResult {
        public final String title;
        public final String url;
        public final String snippet;

        public SearchResult(String title, String url, String snippet) {
            this.title = title == null ? "" : title.trim();
            this.url = url == null ? "" : url.trim();
            this.snippet = snippet == null ? "" : snippet.trim();
        }
    }

    public static final class SearchResponse {
        public final List<SearchResult> results;
        public final String error;

        public SearchResponse(List<SearchResult> results, String error) {
            this.results = results;
            this.error = error;
        }
    }

    private WebResearcher() {}

    public static SearchResponse search(SearchConfig cfg, String query, int maxResults) {
        if (query == null || query.trim().isEmpty()) {
            return new SearchResponse(new ArrayList<>(), "Empty search query");
        }
        String q = query.trim();
        int limit = Math.max(1, Math.min(maxResults, 8));

        if (BACKEND_SEARXNG.equals(cfg.backend)) {
            return searchSearxng(cfg.searxngUrl, q, limit);
        } else if (BACKEND_TAVILY.equals(cfg.backend)) {
            return searchTavily(cfg.searchApiKey, q, limit);
        } else if (BACKEND_BRAVE.equals(cfg.backend)) {
            return searchBrave(cfg.searchApiKey, q, limit);
        } else {
            return searchBuiltIn(q, limit);
        }
    }

    private static SearchResponse searchBuiltIn(String query, int limit) {
        List<SearchResult> results = new ArrayList<>();
        Set<String> seenUrls = new LinkedHashSet<>();

        // 1. DuckDuckGo Instant Answer API (official JSON API, no key)
        try {
            String encoded = URLEncoder.encode(query, "UTF-8");
            String url = "https://api.duckduckgo.com/?q=" + encoded
                    + "&format=json&no_html=1&skip_disambig=1&t=lltalk";
            String body = httpGet(url, null, null);
            if (!body.isEmpty()) {
                JSONObject obj = new JSONObject(body);
                String abs = obj.optString("AbstractText", "").trim();
                String absUrl = obj.optString("AbstractURL", "").trim();
                String heading = obj.optString("Heading", "").trim();
                if (!abs.isEmpty() && !absUrl.isEmpty() && seenUrls.add(absUrl)) {
                    results.add(new SearchResult(
                            heading.isEmpty() ? query : heading, absUrl, abs));
                }

                JSONArray related = obj.optJSONArray("RelatedTopics");
                if (related != null) {
                    collectDdgRelated(related, results, seenUrls, Math.min(limit, 3));
                }
            }
        } catch (Exception ignored) {
        }

        // 2. Wikipedia Search API (official JSON API, reliable & fast)
        if (results.size() < limit) {
            try {
                String encoded = URLEncoder.encode(query, "UTF-8");
                int remaining = limit - results.size();
                String url = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch="
                        + encoded + "&format=json&srlimit=" + remaining;
                String body = httpGet(url, null, null);
                if (!body.isEmpty()) {
                    JSONObject root = new JSONObject(body);
                    JSONObject qObj = root.optJSONObject("query");
                    JSONArray arr = qObj != null ? qObj.optJSONArray("search") : null;
                    if (arr != null) {
                        for (int i = 0; i < arr.length() && results.size() < limit; i++) {
                            JSONObject item = arr.optJSONObject(i);
                            if (item == null) continue;
                            String title = item.optString("title", "").trim();
                            String snippet = stripHtml(item.optString("snippet", ""));
                            if (title.isEmpty()) continue;
                            String pageUrl = "https://en.wikipedia.org/wiki/"
                                    + URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
                                    .replace("%2F", "/");
                            if (seenUrls.add(pageUrl)) {
                                results.add(new SearchResult(title + " — Wikipedia", pageUrl, snippet));
                            }
                        }
                    }
                }
            } catch (Exception e) {
                if (results.isEmpty()) {
                    return new SearchResponse(results, "Search failed: " + e.getMessage());
                }
            }
        }

        return new SearchResponse(results, null);
    }

    private static void collectDdgRelated(
            JSONArray related,
            List<SearchResult> results,
            Set<String> seenUrls,
            int maxCount
    ) {
        for (int i = 0; i < related.length() && results.size() < maxCount; i++) {
            JSONObject item = related.optJSONObject(i);
            if (item == null) continue;
            if (item.has("Topics")) {
                JSONArray nested = item.optJSONArray("Topics");
                if (nested != null) {
                    collectDdgRelated(nested, results, seenUrls, maxCount);
                }
                continue;
            }
            String text = item.optString("Text", "").trim();
            String firstUrl = item.optString("FirstURL", "").trim();
            if (!text.isEmpty() && !firstUrl.isEmpty() && seenUrls.add(firstUrl)) {
                String title = text.length() > 70 ? text.substring(0, 70) + "…" : text;
                results.add(new SearchResult(title, firstUrl, text));
            }
        }
    }

    private static SearchResponse searchSearxng(String baseUrl, String query, int limit) {
        if (baseUrl.isEmpty()) {
            return new SearchResponse(new ArrayList<>(), "SearXNG URL is not configured");
        }
        String base = baseUrl.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        if (!base.startsWith("http://") && !base.startsWith("https://")) {
            base = "http://" + base;
        }
        try {
            String encoded = URLEncoder.encode(query, "UTF-8");
            String url = base + "/search?q=" + encoded + "&format=json";
            String body = httpGet(url, null, null);
            JSONObject root = new JSONObject(body);
            JSONArray arr = root.optJSONArray("results");
            List<SearchResult> out = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.length() && out.size() < limit; i++) {
                    JSONObject item = arr.optJSONObject(i);
                    if (item == null) continue;
                    String title = item.optString("title", "");
                    String rUrl = item.optString("url", "");
                    String snippet = stripHtml(item.optString("content", ""));
                    if (!rUrl.isEmpty()) {
                        out.add(new SearchResult(title, rUrl, snippet));
                    }
                }
            }
            return new SearchResponse(out, null);
        } catch (Exception e) {
            return new SearchResponse(new ArrayList<>(), "SearXNG error: " + e.getMessage());
        }
    }

    private static SearchResponse searchTavily(String apiKey, String query, int limit) {
        if (apiKey.isEmpty()) {
            return new SearchResponse(new ArrayList<>(), "Tavily API key is not configured");
        }
        HttpURLConnection conn = null;
        try {
            URL url = new URL("https://api.tavily.com/search");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");

            JSONObject req = new JSONObject();
            req.put("api_key", apiKey);
            req.put("query", query);
            req.put("max_results", limit);
            req.put("search_depth", "basic");
            req.put("include_answer", false);

            byte[] payload = req.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }

            int code = conn.getResponseCode();
            String body = readBounded(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
            if (code < 200 || code >= 300) {
                return new SearchResponse(new ArrayList<>(), "Tavily HTTP " + code + ": " + body);
            }

            JSONObject root = new JSONObject(body);
            JSONArray arr = root.optJSONArray("results");
            List<SearchResult> out = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.length() && out.size() < limit; i++) {
                    JSONObject item = arr.optJSONObject(i);
                    if (item == null) continue;
                    out.add(new SearchResult(
                            item.optString("title", ""),
                            item.optString("url", ""),
                            item.optString("content", "")
                    ));
                }
            }
            return new SearchResponse(out, null);
        } catch (Exception e) {
            return new SearchResponse(new ArrayList<>(), "Tavily error: " + e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static SearchResponse searchBrave(String apiKey, String query, int limit) {
        if (apiKey.isEmpty()) {
            return new SearchResponse(new ArrayList<>(), "Brave Search API key is not configured");
        }
        try {
            String encoded = URLEncoder.encode(query, "UTF-8");
            String url = "https://api.search.brave.com/res/v1/web/search?q=" + encoded + "&count=" + limit;
            String body = httpGet(url, "X-Subscription-Token", apiKey);
            JSONObject root = new JSONObject(body);
            JSONObject web = root.optJSONObject("web");
            JSONArray arr = web != null ? web.optJSONArray("results") : null;
            List<SearchResult> out = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.length() && out.size() < limit; i++) {
                    JSONObject item = arr.optJSONObject(i);
                    if (item == null) continue;
                    out.add(new SearchResult(
                            item.optString("title", ""),
                            item.optString("url", ""),
                            stripHtml(item.optString("description", ""))
                    ));
                }
            }
            return new SearchResponse(out, null);
        } catch (Exception e) {
            return new SearchResponse(new ArrayList<>(), "Brave Search error: " + e.getMessage());
        }
    }

    /**
     * Fetches a webpage and extracts readable plain text, capped to maxChars.
     */
    public static String fetchWebpage(String rawUrl, int maxChars) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return "Error: empty URL";
        }
        String urlStr = rawUrl.trim();
        if (!urlStr.startsWith("http://") && !urlStr.startsWith("https://")) {
            return "Error: URL must start with http:// or https://";
        }

        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Accept", "text/html,text/plain,application/json;q=0.9,*/*;q=0.5");

            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                return "Error fetching " + urlStr + ": HTTP " + code;
            }

            String contentType = conn.getContentType();
            String raw = readBounded(conn.getInputStream());
            String text;
            if (contentType != null && (contentType.contains("text/plain")
                    || contentType.contains("application/json")
                    || contentType.contains("text/markdown"))) {
                text = raw.trim();
            } else {
                text = htmlToReadableText(raw);
            }

            if (text.isEmpty()) {
                return "Fetched " + urlStr + " but no readable text content was found.";
            }
            int limit = Math.max(500, maxChars);
            if (text.length() > limit) {
                text = text.substring(0, limit) + "\n…[truncated]";
            }
            return "URL: " + urlStr + "\n\n" + text;
        } catch (Exception e) {
            return "Error fetching " + urlStr + ": " + e.getMessage();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static List<String> extractUrls(String text) {
        List<String> urls = new ArrayList<>();
        if (text == null || text.isEmpty()) return urls;
        Matcher m = URL_PATTERN.matcher(text);
        while (m.find() && urls.size() < 3) {
            String u = m.group();
            while (u.endsWith(".") || u.endsWith(",") || u.endsWith(";") || u.endsWith(")")) {
                u = u.substring(0, u.length() - 1);
            }
            if (!urls.contains(u)) {
                urls.add(u);
            }
        }
        return urls;
    }

    public static String formatSearchResults(String query, SearchResponse resp) {
        StringBuilder sb = new StringBuilder();
        sb.append("Web search results for: \"").append(query).append("\"\n");
        if (resp.error != null && !resp.error.isEmpty()) {
            sb.append("Note: ").append(resp.error).append("\n");
        }
        if (resp.results.isEmpty()) {
            sb.append("No results found.\n");
            return sb.toString();
        }
        for (int i = 0; i < resp.results.size(); i++) {
            SearchResult r = resp.results.get(i);
            sb.append("\n[").append(i + 1).append("] ").append(r.title).append("\n");
            sb.append("URL: ").append(r.url).append("\n");
            if (!r.snippet.isEmpty()) {
                sb.append(r.snippet).append("\n");
            }
        }
        return sb.toString();
    }

    private static String httpGet(String urlStr, String headerName, String headerValue) throws IOException {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Accept", "application/json");
            if (headerName != null && headerValue != null) {
                conn.setRequestProperty(headerName, headerValue);
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                String err = readBounded(conn.getErrorStream());
                throw new IOException("HTTP " + code + (err.isEmpty() ? "" : ": " + err));
            }
            return readBounded(conn.getInputStream());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readBounded(InputStream is) throws IOException {
        if (is == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int total = 0;
        int n;
        while ((n = is.read(buf)) >= 0) {
            int toWrite = Math.min(n, MAX_DOWNLOAD_BYTES - total);
            if (toWrite > 0) {
                out.write(buf, 0, toWrite);
                total += toWrite;
            }
            if (total >= MAX_DOWNLOAD_BYTES) break;
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String htmlToReadableText(String html) {
        if (html == null || html.isEmpty()) return "";
        String s = html;
        // Remove non-content blocks
        s = s.replaceAll("(?is)<script[^>]*>.*?</script>", " ");
        s = s.replaceAll("(?is)<style[^>]*>.*?</style>", " ");
        s = s.replaceAll("(?is)<noscript[^>]*>.*?</noscript>", " ");
        s = s.replaceAll("(?is)<svg[^>]*>.*?</svg>", " ");
        s = s.replaceAll("(?is)<!--.*?-->", " ");
        // Preserve basic paragraph/line structure
        s = s.replaceAll("(?i)<(br|p|div|li|tr|h[1-6]|section|article)[^>]*>", "\n");
        s = stripHtml(s);
        // Normalize whitespace
        s = s.replaceAll("[ \\t\\x0B\\f\\r]+", " ");
        s = s.replaceAll("\\n\\s*\\n+", "\n\n");
        return s.trim();
    }

    private static String stripHtml(String s) {
        if (s == null || s.isEmpty()) return "";
        String out = s.replaceAll("(?s)<[^>]+>", "");
        out = out.replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&#039;", "'")
                .replace("&apos;", "'")
                .replace("&nbsp;", " ");
        return out.trim();
    }
}
