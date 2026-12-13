package dev.albert.lltalk;

import java.net.URI;

public final class EndpointUtils {
    public static final String VENICE_BASE_URL = "https://api.venice.ai/api/v1";
    public static final String ADMIN_BASE_URL = "http://198.245.59.3:1778/v1";

    private EndpointUtils() {}

    /**
     * Normalizes user-entered endpoints into a clean OpenAI-compatible base URL
     * (without trailing slash, ready for "/models" or "/chat/completions").
     *
     * Examples:
     *   "192.168.1.50"                     -> "http://192.168.1.50:8080/v1"
     *   "192.168.1.50:11434"               -> "http://192.168.1.50:11434/v1"
     *   "http://127.0.0.1:8080"            -> "http://127.0.0.1:8080/v1"
     *   "https://api.venice.ai/api/v1"     -> "https://api.venice.ai/api/v1"
     *   "https://api.openai.com/v1/chat/completions" -> "https://api.openai.com/v1"
     */
    public static String normalizeBaseUrl(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";

        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }

        boolean hadScheme = s.startsWith("http://") || s.startsWith("https://");
        if (!hadScheme) {
            if (s.toLowerCase().contains("venice.ai") || s.toLowerCase().contains("openai.com")
                    || s.toLowerCase().contains("openrouter.ai")) {
                s = "https://" + s;
            } else {
                s = "http://" + s;
            }
        }

        // Strip trailing /chat/completions or /models if pasted in full
        if (s.endsWith("/chat/completions")) {
            s = s.substring(0, s.length() - "/chat/completions".length());
        } else if (s.endsWith("/models")) {
            s = s.substring(0, s.length() - "/models".length());
        }

        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }

        try {
            URI uri = URI.create(s);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            int port = uri.getPort();
            String path = uri.getRawPath();

            if (scheme == null || host == null) {
                return s;
            }

            if (path == null) path = "";
            while (path.endsWith("/")) {
                path = path.substring(0, path.length() - 1);
            }

            // If the user typed a bare LAN IP/host like "192.168.1.50" without scheme/port/path,
            // match LLTalk's llmserve convention (port 8080).
            if (!hadScheme && port == -1 && path.isEmpty() && "http".equalsIgnoreCase(scheme)) {
                port = 8080;
            }

            // Venice.ai uses /api/v1
            if (host.toLowerCase().endsWith("venice.ai") && path.isEmpty()) {
                path = "/api/v1";
            } else if (path.isEmpty()) {
                path = "/v1";
            }

            StringBuilder out = new StringBuilder();
            out.append(scheme).append("://").append(host);
            if (port != -1) {
                out.append(":").append(port);
            }
            out.append(path);
            return out.toString();
        } catch (IllegalArgumentException e) {
            return s;
        }
    }

    public static boolean isVeniceEndpoint(String baseUrl) {
        if (baseUrl == null || baseUrl.isEmpty()) return false;
        try {
            URI uri = URI.create(baseUrl);
            String host = uri.getHost();
            return host != null && host.toLowerCase().endsWith("venice.ai");
        } catch (IllegalArgumentException e) {
            return baseUrl.toLowerCase().contains("venice.ai");
        }
    }

    public static String displayHost(String baseUrl) {
        if (baseUrl == null || baseUrl.isEmpty()) return "";
        return baseUrl.replaceFirst("^https?://", "");
    }
}
