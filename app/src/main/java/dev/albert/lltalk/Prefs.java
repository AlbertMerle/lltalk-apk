package dev.albert.lltalk;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    public static final String PROVIDER_CUSTOM = "custom";
    public static final String PROVIDER_VENICE = "venice";
    public static final String PROVIDER_ADMIN = "admin";

    public static final String WEB_SEARCH_OFF = "off";
    public static final String WEB_SEARCH_AUTO = "auto";
    public static final String WEB_SEARCH_ON = "on";

    public static final String RESEARCH_MODE_AGENTIC = "agentic";
    public static final String RESEARCH_MODE_ALWAYS = "always";

    private static final String PREFS_NAME = "lltalk_prefs";

    private static final String KEY_PROVIDER = "provider";

    private static final String KEY_CUSTOM_ENDPOINT = "custom_endpoint";
    private static final String KEY_CUSTOM_API_KEY = "custom_api_key";
    private static final String KEY_CUSTOM_MODEL = "custom_model";

    private static final String KEY_ADMIN_API_KEY = "admin_api_key";
    private static final String KEY_ADMIN_MODEL = "admin_model";

    private static final String KEY_VENICE_API_KEY = "venice_api_key";
    private static final String KEY_VENICE_MODEL = "venice_model";
    private static final String KEY_VENICE_WEB_SEARCH = "venice_web_search";
    private static final String KEY_VENICE_WEB_CITATIONS = "venice_web_citations";
    private static final String KEY_VENICE_WEB_SCRAPING = "venice_web_scraping";
    private static final String KEY_VENICE_INCLUDE_SYS_PROMPT = "venice_include_sys_prompt";
    private static final String KEY_VENICE_CHARACTER_SLUG = "venice_character_slug";

    private static final String KEY_SYSTEM_PROMPT = "system_prompt";

    // On-device Internet Research Harness
    private static final String KEY_RESEARCH_ENABLED = "research_enabled";
    private static final String KEY_RESEARCH_MODE = "research_mode";
    private static final String KEY_RESEARCH_BACKEND = "research_backend";
    private static final String KEY_RESEARCH_SEARXNG_URL = "research_searxng_url";
    private static final String KEY_RESEARCH_API_KEY = "research_api_key";

    private final SharedPreferences sp;

    public Prefs(Context context) {
        this.sp = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public String getProvider() {
        String p = sp.getString(KEY_PROVIDER, PROVIDER_CUSTOM);
        if (PROVIDER_VENICE.equals(p)) return PROVIDER_VENICE;
        if (PROVIDER_ADMIN.equals(p)) return PROVIDER_ADMIN;
        return PROVIDER_CUSTOM;
    }

    public void setProvider(String provider) {
        String normalized = PROVIDER_CUSTOM;
        if (PROVIDER_VENICE.equals(provider)) {
            normalized = PROVIDER_VENICE;
        } else if (PROVIDER_ADMIN.equals(provider)) {
            normalized = PROVIDER_ADMIN;
        }
        sp.edit().putString(KEY_PROVIDER, normalized).apply();
    }

    public boolean isVeniceProvider() {
        return PROVIDER_VENICE.equals(getProvider());
    }

    public boolean isAdminProvider() {
        return PROVIDER_ADMIN.equals(getProvider());
    }

    public String getCustomEndpoint() {
        return sp.getString(KEY_CUSTOM_ENDPOINT, "");
    }

    public void setCustomEndpoint(String endpoint) {
        sp.edit().putString(KEY_CUSTOM_ENDPOINT, endpoint == null ? "" : endpoint.trim()).apply();
    }

    public String getCustomApiKey() {
        return sp.getString(KEY_CUSTOM_API_KEY, "");
    }

    public void setCustomApiKey(String key) {
        sp.edit().putString(KEY_CUSTOM_API_KEY, key == null ? "" : key.trim()).apply();
    }

    public String getCustomModel() {
        return sp.getString(KEY_CUSTOM_MODEL, "");
    }

    public void setCustomModel(String model) {
        sp.edit().putString(KEY_CUSTOM_MODEL, model == null ? "" : model.trim()).apply();
    }

    public String getAdminApiKey() {
        return sp.getString(KEY_ADMIN_API_KEY, "");
    }

    public void setAdminApiKey(String key) {
        sp.edit().putString(KEY_ADMIN_API_KEY, key == null ? "" : key.trim()).apply();
    }

    public String getAdminModel() {
        return sp.getString(KEY_ADMIN_MODEL, "");
    }

    public void setAdminModel(String model) {
        sp.edit().putString(KEY_ADMIN_MODEL, model == null ? "" : model.trim()).apply();
    }

    public String getVeniceApiKey() {
        return sp.getString(KEY_VENICE_API_KEY, "");
    }

    public void setVeniceApiKey(String key) {
        sp.edit().putString(KEY_VENICE_API_KEY, key == null ? "" : key.trim()).apply();
    }

    public String getVeniceModel() {
        return sp.getString(KEY_VENICE_MODEL, "llama-3.3-70b");
    }

    public void setVeniceModel(String model) {
        sp.edit().putString(KEY_VENICE_MODEL, model == null ? "" : model.trim()).apply();
    }

    public String getVeniceWebSearch() {
        return sp.getString(KEY_VENICE_WEB_SEARCH, WEB_SEARCH_OFF);
    }

    public void setVeniceWebSearch(String mode) {
        sp.edit().putString(KEY_VENICE_WEB_SEARCH, mode == null ? WEB_SEARCH_OFF : mode).apply();
    }

    public boolean isVeniceWebCitations() {
        return sp.getBoolean(KEY_VENICE_WEB_CITATIONS, false);
    }

    public void setVeniceWebCitations(boolean enabled) {
        sp.edit().putBoolean(KEY_VENICE_WEB_CITATIONS, enabled).apply();
    }

    public boolean isVeniceWebScraping() {
        return sp.getBoolean(KEY_VENICE_WEB_SCRAPING, false);
    }

    public void setVeniceWebScraping(boolean enabled) {
        sp.edit().putBoolean(KEY_VENICE_WEB_SCRAPING, enabled).apply();
    }

    public boolean isVeniceIncludeSystemPrompt() {
        return sp.getBoolean(KEY_VENICE_INCLUDE_SYS_PROMPT, true);
    }

    public void setVeniceIncludeSystemPrompt(boolean include) {
        sp.edit().putBoolean(KEY_VENICE_INCLUDE_SYS_PROMPT, include).apply();
    }

    public String getVeniceCharacterSlug() {
        return sp.getString(KEY_VENICE_CHARACTER_SLUG, "");
    }

    public void setVeniceCharacterSlug(String slug) {
        sp.edit().putString(KEY_VENICE_CHARACTER_SLUG, slug == null ? "" : slug.trim()).apply();
    }

    public String getSystemPrompt() {
        return sp.getString(KEY_SYSTEM_PROMPT, "");
    }

    public void setSystemPrompt(String prompt) {
        sp.edit().putString(KEY_SYSTEM_PROMPT, prompt == null ? "" : prompt.trim()).apply();
    }

    public boolean isResearchEnabled() {
        return sp.getBoolean(KEY_RESEARCH_ENABLED, false);
    }

    public void setResearchEnabled(boolean enabled) {
        sp.edit().putBoolean(KEY_RESEARCH_ENABLED, enabled).apply();
    }

    public String getResearchMode() {
        String m = sp.getString(KEY_RESEARCH_MODE, RESEARCH_MODE_AGENTIC);
        return RESEARCH_MODE_ALWAYS.equals(m) ? RESEARCH_MODE_ALWAYS : RESEARCH_MODE_AGENTIC;
    }

    public void setResearchMode(String mode) {
        sp.edit().putString(KEY_RESEARCH_MODE,
                RESEARCH_MODE_ALWAYS.equals(mode) ? RESEARCH_MODE_ALWAYS : RESEARCH_MODE_AGENTIC).apply();
    }

    public String getResearchBackend() {
        return sp.getString(KEY_RESEARCH_BACKEND, WebResearcher.BACKEND_BUILTIN);
    }

    public void setResearchBackend(String backend) {
        sp.edit().putString(KEY_RESEARCH_BACKEND,
                backend == null ? WebResearcher.BACKEND_BUILTIN : backend).apply();
    }

    public String getResearchSearxngUrl() {
        return sp.getString(KEY_RESEARCH_SEARXNG_URL, "");
    }

    public void setResearchSearxngUrl(String url) {
        sp.edit().putString(KEY_RESEARCH_SEARXNG_URL, url == null ? "" : url.trim()).apply();
    }

    public String getResearchApiKey() {
        return sp.getString(KEY_RESEARCH_API_KEY, "");
    }

    public void setResearchApiKey(String key) {
        sp.edit().putString(KEY_RESEARCH_API_KEY, key == null ? "" : key.trim()).apply();
    }

    public ApiClient.Config buildActiveConfig() {
        String provider = getProvider();
        boolean venice = PROVIDER_VENICE.equals(provider);
        boolean admin = PROVIDER_ADMIN.equals(provider);

        String baseUrl;
        String apiKey;
        String model;
        if (venice) {
            baseUrl = EndpointUtils.VENICE_BASE_URL;
            apiKey = getVeniceApiKey();
            model = getVeniceModel();
        } else if (admin) {
            baseUrl = EndpointUtils.ADMIN_BASE_URL;
            apiKey = getAdminApiKey();
            model = getAdminModel();
        } else {
            baseUrl = EndpointUtils.normalizeBaseUrl(getCustomEndpoint());
            apiKey = getCustomApiKey();
            model = getCustomModel();
        }
        boolean useVeniceParams = venice || EndpointUtils.isVeniceEndpoint(baseUrl);

        WebResearcher.SearchConfig searchCfg = new WebResearcher.SearchConfig(
                getResearchBackend(),
                getResearchSearxngUrl(),
                getResearchApiKey()
        );

        return new ApiClient.Config(
                provider,
                baseUrl,
                apiKey,
                model,
                getSystemPrompt(),
                useVeniceParams,
                getVeniceWebSearch(),
                isVeniceWebCitations(),
                isVeniceWebScraping(),
                isVeniceIncludeSystemPrompt(),
                getVeniceCharacterSlug(),
                isResearchEnabled(),
                getResearchMode(),
                searchCfg
        );
    }

    public void resetActiveProvider() {
        if (isVeniceProvider()) {
            sp.edit()
                    .remove(KEY_VENICE_API_KEY)
                    .remove(KEY_VENICE_MODEL)
                    .remove(KEY_VENICE_WEB_SEARCH)
                    .remove(KEY_VENICE_WEB_CITATIONS)
                    .remove(KEY_VENICE_WEB_SCRAPING)
                    .remove(KEY_VENICE_INCLUDE_SYS_PROMPT)
                    .remove(KEY_VENICE_CHARACTER_SLUG)
                    .apply();
        } else if (isAdminProvider()) {
            sp.edit()
                    .remove(KEY_ADMIN_API_KEY)
                    .remove(KEY_ADMIN_MODEL)
                    .apply();
        } else {
            sp.edit()
                    .remove(KEY_CUSTOM_ENDPOINT)
                    .remove(KEY_CUSTOM_API_KEY)
                    .remove(KEY_CUSTOM_MODEL)
                    .apply();
        }
    }
}
