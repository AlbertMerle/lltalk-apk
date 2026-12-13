package dev.albert.lltalk;

import android.content.Context;
import android.graphics.ColorFilter;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MainActivity extends AppCompatActivity {

    private static final String[] RESEARCH_BACKEND_VALUES = new String[]{
            WebResearcher.BACKEND_BUILTIN,
            WebResearcher.BACKEND_SEARXNG,
            WebResearcher.BACKEND_TAVILY,
            WebResearcher.BACKEND_BRAVE
    };

    private static final String[] RESEARCH_BACKEND_LABELS = new String[]{
            "Built-in (Wikipedia + DDG Instant)",
            "SearXNG (Custom / LAN URL)",
            "Tavily Search API",
            "Brave Search API"
    };

    private static final String[] RESEARCH_MODE_VALUES = new String[]{
            Prefs.RESEARCH_MODE_AGENTIC,
            Prefs.RESEARCH_MODE_ALWAYS
    };

    private static final String[] RESEARCH_MODE_LABELS = new String[]{
            "Agentic (Tool Loop + Auto-Fallback)",
            "Always Search + Read Pages"
    };

    private Prefs prefs;
    private ChatAdapter adapter;
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // Header
    private TextView statusText;
    private ImageButton researchToggleBtn;
    private ImageButton newChatBtn;
    private ImageButton settingsBtn;

    // Settings views
    private ScrollView settingsPanel;
    private TextView tabCustom;
    private TextView tabVenice;
    private TextView tabAdmin;
    private LinearLayout endpointContainer;
    private EditText endpointInput;
    private TextView veniceEndpointBadge;
    private EditText apiKeyInput;
    private EditText modelInput;
    private Spinner modelSpinner;
    private TextView refreshModelsBtn;
    private LinearLayout veniceOptionsContainer;
    private Spinner veniceWebSearchSpinner;
    private CheckBox veniceWebCitationsCheck;
    private CheckBox veniceWebScrapingCheck;
    private CheckBox veniceSysPromptCheck;
    private EditText veniceCharacterInput;

    // Research Harness Settings views
    private CheckBox researchEnableCheck;
    private Spinner researchModeSpinner;
    private Spinner researchBackendSpinner;
    private LinearLayout researchSearxngContainer;
    private EditText researchSearxngInput;
    private LinearLayout researchApiKeyContainer;
    private EditText researchApiKeyInput;

    private EditText systemPromptInput;
    private TextView doneSettingsBtn;
    private TextView testConnectionBtn;
    private TextView resetSettingsBtn;

    // Chat views
    private RecyclerView chatRecycler;
    private LinearLayout composerLayout;
    private EditText messageInput;
    private TextView sendBtn;

    private boolean settingsOpen = false;
    private boolean busy = false;
    private boolean suppressModelSpinnerCallback = false;
    private final List<String> fetchedModels = new ArrayList<>();

    private AtomicBoolean activeCancelFlag = null;
    private final HttpURLConnection[] activeConnHolder = new HttpURLConnection[1];

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = new Prefs(this);
        bindViews();
        setupInsets();
        setupRecycler();
        setupSpinners();
        setupListeners();

        loadSettingsIntoForm();
        updateResearchButtonStyle();

        ApiClient.Config cfg = prefs.buildActiveConfig();
        boolean isAdmin = Prefs.PROVIDER_ADMIN.equals(cfg.provider);
        boolean needsSetup = cfg.baseUrl.isEmpty() || (cfg.veniceMode && cfg.apiKey.isEmpty());
        if (needsSetup) {
            setSettingsOpen(true);
            setStatus(cfg.veniceMode
                    ? "Enter your Venice.ai API key in Settings"
                    : "Enter a custom endpoint, Venice.ai, or Admin-Endpoint", false);
        } else if (isAdmin && cfg.apiKey.isEmpty()) {
            setSettingsOpen(true);
            setStatus("Enter your Admin-Endpoint API key in Settings", false);
        } else {
            setSettingsOpen(false);
            testConnectionAndFetchModels(false);
        }
    }

    private void bindViews() {
        statusText = findViewById(R.id.statusText);
        researchToggleBtn = findViewById(R.id.researchToggleBtn);
        newChatBtn = findViewById(R.id.newChatBtn);
        settingsBtn = findViewById(R.id.settingsBtn);

        settingsPanel = findViewById(R.id.settingsPanel);
        tabCustom = findViewById(R.id.tabCustom);
        tabVenice = findViewById(R.id.tabVenice);
        tabAdmin = findViewById(R.id.tabAdmin);
        endpointContainer = findViewById(R.id.endpointContainer);
        endpointInput = findViewById(R.id.endpointInput);
        veniceEndpointBadge = findViewById(R.id.veniceEndpointBadge);
        apiKeyInput = findViewById(R.id.apiKeyInput);
        modelInput = findViewById(R.id.modelInput);
        modelSpinner = findViewById(R.id.modelSpinner);
        refreshModelsBtn = findViewById(R.id.refreshModelsBtn);
        veniceOptionsContainer = findViewById(R.id.veniceOptionsContainer);
        veniceWebSearchSpinner = findViewById(R.id.veniceWebSearchSpinner);
        veniceWebCitationsCheck = findViewById(R.id.veniceWebCitationsCheck);
        veniceWebScrapingCheck = findViewById(R.id.veniceWebScrapingCheck);
        veniceSysPromptCheck = findViewById(R.id.veniceSysPromptCheck);
        veniceCharacterInput = findViewById(R.id.veniceCharacterInput);

        researchEnableCheck = findViewById(R.id.researchEnableCheck);
        researchModeSpinner = findViewById(R.id.researchModeSpinner);
        researchBackendSpinner = findViewById(R.id.researchBackendSpinner);
        researchSearxngContainer = findViewById(R.id.researchSearxngContainer);
        researchSearxngInput = findViewById(R.id.researchSearxngInput);
        researchApiKeyContainer = findViewById(R.id.researchApiKeyContainer);
        researchApiKeyInput = findViewById(R.id.researchApiKeyInput);

        systemPromptInput = findViewById(R.id.systemPromptInput);
        doneSettingsBtn = findViewById(R.id.doneSettingsBtn);
        testConnectionBtn = findViewById(R.id.testConnectionBtn);
        resetSettingsBtn = findViewById(R.id.resetSettingsBtn);

        chatRecycler = findViewById(R.id.chatRecycler);
        composerLayout = findViewById(R.id.composerLayout);
        messageInput = findViewById(R.id.messageInput);
        sendBtn = findViewById(R.id.sendBtn);
    }

    private void setupInsets() {
        View root = findViewById(R.id.rootLayout);
        final int basePadH = dp(12);
        final int basePadV = dp(10);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets sys = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(
                    basePadH + sys.left,
                    basePadV + sys.top,
                    basePadH + sys.right,
                    basePadV + sys.bottom
            );
            return windowInsets;
        });
    }

    private void setupRecycler() {
        adapter = new ChatAdapter();
        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        chatRecycler.setLayoutManager(lm);
        chatRecycler.setAdapter(adapter);
        chatRecycler.setItemAnimator(null);
    }

    private void setupSpinners() {
        ArrayAdapter<String> veniceWsAdapter = new ArrayAdapter<>(
                this, R.layout.item_spinner_dropdown, new String[]{"off", "auto", "on"});
        veniceWsAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        veniceWebSearchSpinner.setAdapter(veniceWsAdapter);

        ArrayAdapter<String> researchModeAdapter = new ArrayAdapter<>(
                this, R.layout.item_spinner_dropdown, RESEARCH_MODE_LABELS);
        researchModeAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        researchModeSpinner.setAdapter(researchModeAdapter);

        ArrayAdapter<String> researchBackendAdapter = new ArrayAdapter<>(
                this, R.layout.item_spinner_dropdown, RESEARCH_BACKEND_LABELS);
        researchBackendAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        researchBackendSpinner.setAdapter(researchBackendAdapter);
    }

    private void setupListeners() {
        researchToggleBtn.setOnClickListener(v -> {
            boolean next = !prefs.isResearchEnabled();
            prefs.setResearchEnabled(next);
            researchEnableCheck.setChecked(next);
            updateResearchButtonStyle();
            Toast.makeText(
                    this,
                    next ? "Internet Research: ON" : "Internet Research: OFF",
                    Toast.LENGTH_SHORT
            ).show();
        });

        newChatBtn.setOnClickListener(v -> startNewChat());

        settingsBtn.setOnClickListener(v -> {
            if (settingsOpen) {
                saveFormToPrefs();
                setSettingsOpen(false);
                testConnectionAndFetchModels(false);
            } else {
                loadSettingsIntoForm();
                setSettingsOpen(true);
            }
        });

        tabCustom.setOnClickListener(v -> switchProvider(Prefs.PROVIDER_CUSTOM));
        tabVenice.setOnClickListener(v -> switchProvider(Prefs.PROVIDER_VENICE));
        tabAdmin.setOnClickListener(v -> switchProvider(Prefs.PROVIDER_ADMIN));

        researchEnableCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.setResearchEnabled(isChecked);
            updateResearchButtonStyle();
        });

        researchBackendSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                updateResearchBackendFields(position);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        doneSettingsBtn.setOnClickListener(v -> {
            saveFormToPrefs();
            hideKeyboard();
            setSettingsOpen(false);
            testConnectionAndFetchModels(false);
        });

        testConnectionBtn.setOnClickListener(v -> {
            saveFormToPrefs();
            hideKeyboard();
            testConnectionAndFetchModels(true);
        });

        refreshModelsBtn.setOnClickListener(v -> {
            saveFormToPrefs();
            hideKeyboard();
            testConnectionAndFetchModels(true);
        });

        resetSettingsBtn.setOnClickListener(v -> {
            prefs.resetActiveProvider();
            fetchedModels.clear();
            modelSpinner.setVisibility(View.GONE);
            loadSettingsIntoForm();
            setStatus("Settings reset", false);
        });

        modelSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (suppressModelSpinnerCallback) return;
                if (position >= 0 && position < fetchedModels.size()) {
                    String selected = fetchedModels.get(position);
                    modelInput.setText(selected);
                    saveFormToPrefs();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        sendBtn.setOnClickListener(v -> {
            if (busy) {
                cancelActiveStream();
            } else {
                sendCurrentMessage();
            }
        });
    }

    private void switchProvider(String nextProvider) {
        if (nextProvider.equals(prefs.getProvider())) return;
        saveFormToPrefs();
        prefs.setProvider(nextProvider);
        fetchedModels.clear();
        modelSpinner.setVisibility(View.GONE);
        loadSettingsIntoForm();
    }

    private void loadSettingsIntoForm() {
        String provider = prefs.getProvider();
        boolean venice = Prefs.PROVIDER_VENICE.equals(provider);
        boolean admin = Prefs.PROVIDER_ADMIN.equals(provider);
        updateProviderTabStyles(provider);

        endpointContainer.setVisibility((venice || admin) ? View.GONE : View.VISIBLE);
        veniceEndpointBadge.setVisibility((venice || admin) ? View.VISIBLE : View.GONE);
        veniceOptionsContainer.setVisibility(venice ? View.VISIBLE : View.GONE);

        if (venice) {
            veniceEndpointBadge.setText(EndpointUtils.VENICE_BASE_URL);
            apiKeyInput.setHint(R.string.api_key_hint_venice);
            apiKeyInput.setText(prefs.getVeniceApiKey());
            modelInput.setText(prefs.getVeniceModel());

            String ws = prefs.getVeniceWebSearch();
            int wsIdx = Prefs.WEB_SEARCH_AUTO.equals(ws) ? 1 : (Prefs.WEB_SEARCH_ON.equals(ws) ? 2 : 0);
            veniceWebSearchSpinner.setSelection(wsIdx);
            veniceWebCitationsCheck.setChecked(prefs.isVeniceWebCitations());
            veniceWebScrapingCheck.setChecked(prefs.isVeniceWebScraping());
            veniceSysPromptCheck.setChecked(prefs.isVeniceIncludeSystemPrompt());
            veniceCharacterInput.setText(prefs.getVeniceCharacterSlug());
        } else if (admin) {
            veniceEndpointBadge.setText(EndpointUtils.ADMIN_BASE_URL);
            apiKeyInput.setHint(R.string.api_key_hint_admin);
            apiKeyInput.setText(prefs.getAdminApiKey());
            modelInput.setText(prefs.getAdminModel());
        } else {
            endpointInput.setText(prefs.getCustomEndpoint());
            apiKeyInput.setHint(R.string.api_key_hint_custom);
            apiKeyInput.setText(prefs.getCustomApiKey());
            modelInput.setText(prefs.getCustomModel());
        }

        researchEnableCheck.setChecked(prefs.isResearchEnabled());
        int modeIdx = Prefs.RESEARCH_MODE_ALWAYS.equals(prefs.getResearchMode()) ? 1 : 0;
        researchModeSpinner.setSelection(modeIdx);

        String backend = prefs.getResearchBackend();
        int backendIdx = 0;
        for (int i = 0; i < RESEARCH_BACKEND_VALUES.length; i++) {
            if (RESEARCH_BACKEND_VALUES[i].equals(backend)) {
                backendIdx = i;
                break;
            }
        }
        researchBackendSpinner.setSelection(backendIdx);
        updateResearchBackendFields(backendIdx);
        researchSearxngInput.setText(prefs.getResearchSearxngUrl());
        researchApiKeyInput.setText(prefs.getResearchApiKey());

        systemPromptInput.setText(prefs.getSystemPrompt());
        updateResearchButtonStyle();
    }

    private void updateResearchBackendFields(int backendIdx) {
        String val = (backendIdx >= 0 && backendIdx < RESEARCH_BACKEND_VALUES.length)
                ? RESEARCH_BACKEND_VALUES[backendIdx]
                : WebResearcher.BACKEND_BUILTIN;
        researchSearxngContainer.setVisibility(
                WebResearcher.BACKEND_SEARXNG.equals(val) ? View.VISIBLE : View.GONE);
        boolean needsKey = WebResearcher.BACKEND_TAVILY.equals(val)
                || WebResearcher.BACKEND_BRAVE.equals(val);
        researchApiKeyContainer.setVisibility(needsKey ? View.VISIBLE : View.GONE);
    }

    private void saveFormToPrefs() {
        if (prefs.isVeniceProvider()) {
            prefs.setVeniceApiKey(apiKeyInput.getText().toString());
            prefs.setVeniceModel(modelInput.getText().toString());
            Object wsObj = veniceWebSearchSpinner.getSelectedItem();
            prefs.setVeniceWebSearch(wsObj != null ? wsObj.toString() : Prefs.WEB_SEARCH_OFF);
            prefs.setVeniceWebCitations(veniceWebCitationsCheck.isChecked());
            prefs.setVeniceWebScraping(veniceWebScrapingCheck.isChecked());
            prefs.setVeniceIncludeSystemPrompt(veniceSysPromptCheck.isChecked());
            prefs.setVeniceCharacterSlug(veniceCharacterInput.getText().toString());
        } else if (prefs.isAdminProvider()) {
            prefs.setAdminApiKey(apiKeyInput.getText().toString());
            prefs.setAdminModel(modelInput.getText().toString());
        } else {
            prefs.setCustomEndpoint(endpointInput.getText().toString());
            prefs.setCustomApiKey(apiKeyInput.getText().toString());
            prefs.setCustomModel(modelInput.getText().toString());
        }

        prefs.setResearchEnabled(researchEnableCheck.isChecked());
        int modeIdx = researchModeSpinner.getSelectedItemPosition();
        prefs.setResearchMode(modeIdx >= 0 && modeIdx < RESEARCH_MODE_VALUES.length
                ? RESEARCH_MODE_VALUES[modeIdx]
                : Prefs.RESEARCH_MODE_AGENTIC);
        int backendIdx = researchBackendSpinner.getSelectedItemPosition();
        prefs.setResearchBackend(backendIdx >= 0 && backendIdx < RESEARCH_BACKEND_VALUES.length
                ? RESEARCH_BACKEND_VALUES[backendIdx]
                : WebResearcher.BACKEND_BUILTIN);
        prefs.setResearchSearxngUrl(researchSearxngInput.getText().toString());
        prefs.setResearchApiKey(researchApiKeyInput.getText().toString());

        prefs.setSystemPrompt(systemPromptInput.getText().toString());
        updateResearchButtonStyle();
    }

    private void updateResearchButtonStyle() {
        boolean on = prefs.isResearchEnabled();
        researchToggleBtn.setBackgroundResource(on ? R.drawable.bg_icon_btn_active : R.drawable.bg_icon_btn);
        int iconColor = ContextCompat.getColor(this, on ? R.color.ll_accent_text : R.color.ll_muted);
        researchToggleBtn.setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN));
    }

    private void updateProviderTabStyles(String provider) {
        int activeText = ContextCompat.getColor(this, R.color.ll_accent_text);
        int inactiveText = ContextCompat.getColor(this, R.color.ll_text);

        boolean custom = Prefs.PROVIDER_CUSTOM.equals(provider);
        boolean venice = Prefs.PROVIDER_VENICE.equals(provider);
        boolean admin = Prefs.PROVIDER_ADMIN.equals(provider);

        tabCustom.setBackgroundResource(custom ? R.drawable.bg_accent_btn : R.drawable.bg_secondary_btn);
        tabCustom.setTextColor(custom ? activeText : inactiveText);

        tabVenice.setBackgroundResource(venice ? R.drawable.bg_accent_btn : R.drawable.bg_secondary_btn);
        tabVenice.setTextColor(venice ? activeText : inactiveText);

        tabAdmin.setBackgroundResource(admin ? R.drawable.bg_accent_btn : R.drawable.bg_secondary_btn);
        tabAdmin.setTextColor(admin ? activeText : inactiveText);
    }

    private void setSettingsOpen(boolean open) {
        settingsOpen = open;
        settingsPanel.setVisibility(open ? View.VISIBLE : View.GONE);
        chatRecycler.setVisibility(open ? View.GONE : View.VISIBLE);
        composerLayout.setVisibility(open ? View.GONE : View.VISIBLE);

        settingsBtn.setBackgroundResource(open ? R.drawable.bg_icon_btn_active : R.drawable.bg_icon_btn);
        int iconColor = ContextCompat.getColor(this, open ? R.color.ll_accent_text : R.color.ll_muted);
        ColorFilter cf = new PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN);
        settingsBtn.setColorFilter(cf);
    }

    private void setStatus(String text, Boolean ok) {
        statusText.setText(text);
        int colorRes;
        if (ok == null) {
            colorRes = R.color.ll_muted;
        } else if (ok) {
            colorRes = R.color.ll_ok;
        } else {
            colorRes = R.color.ll_warn;
        }
        statusText.setTextColor(ContextCompat.getColor(this, colorRes));
    }

    private void testConnectionAndFetchModels(boolean explicitRefresh) {
        ApiClient.Config cfg = prefs.buildActiveConfig();
        if (cfg.baseUrl.isEmpty()) {
            setStatus("Set an endpoint URL or LAN IP in Settings", false);
            return;
        }
        if (cfg.veniceMode && cfg.apiKey.isEmpty()) {
            setStatus("Venice.ai requires an API key", false);
            return;
        }

        boolean isAdmin = Prefs.PROVIDER_ADMIN.equals(cfg.provider);
        String label = cfg.veniceMode
                ? "Venice.ai"
                : (isAdmin ? "Admin-Endpoint" : EndpointUtils.displayHost(cfg.baseUrl));
        setStatus("Connecting to " + label + "…", null);

        executor.execute(() -> {
            ApiClient.ModelsResult res = ApiClient.fetchModels(cfg);
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!res.ok) {
                    setStatus(label + " — " + (res.error != null ? res.error : "unreachable"), false);
                    return;
                }

                fetchedModels.clear();
                fetchedModels.addAll(res.models);

                String activeModel = cfg.model;
                if (!fetchedModels.isEmpty()) {
                    if (activeModel.isEmpty() || ((cfg.veniceMode || isAdmin) && !fetchedModels.contains(activeModel) && explicitRefresh)) {
                        activeModel = fetchedModels.get(0);
                        if (cfg.veniceMode) {
                            prefs.setVeniceModel(activeModel);
                        } else if (isAdmin) {
                            prefs.setAdminModel(activeModel);
                        } else {
                            prefs.setCustomModel(activeModel);
                        }
                        modelInput.setText(activeModel);
                    }
                    populateModelSpinner(activeModel);
                } else {
                    modelSpinner.setVisibility(View.GONE);
                }

                String modelSuffix = activeModel.isEmpty() ? "" : " · " + activeModel;
                String countNote = explicitRefresh && !fetchedModels.isEmpty()
                        ? " (" + fetchedModels.size() + " models)"
                        : "";
                setStatus(label + " — connected" + modelSuffix + countNote, true);
            });
        });
    }

    private void populateModelSpinner(String currentModel) {
        suppressModelSpinnerCallback = true;
        ArrayAdapter<String> spAdapter = new ArrayAdapter<>(
                this, R.layout.item_spinner_dropdown, fetchedModels);
        spAdapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        modelSpinner.setAdapter(spAdapter);
        modelSpinner.setVisibility(View.VISIBLE);

        int idx = fetchedModels.indexOf(currentModel);
        if (idx >= 0) {
            modelSpinner.setSelection(idx, false);
        }
        mainHandler.post(() -> suppressModelSpinnerCallback = false);
    }

    private void sendCurrentMessage() {
        String text = messageInput.getText().toString().trim();
        if (text.isEmpty()) return;

        ApiClient.Config cfg = prefs.buildActiveConfig();
        if (cfg.baseUrl.isEmpty()) {
            setSettingsOpen(true);
            setStatus("Configure an endpoint first", false);
            return;
        }
        if (cfg.veniceMode && cfg.apiKey.isEmpty()) {
            setSettingsOpen(true);
            setStatus("Enter your Venice.ai API key first", false);
            return;
        }

        messageInput.setText("");
        adapter.addMessage(new ChatMessage(ChatMessage.ROLE_USER, text));
        List<ChatMessage> history = adapter.snapshotConversation();
        int thinkingIdx = adapter.addMessage(new ChatMessage(ChatMessage.ROLE_THINKING, ""));
        scrollToBottom();

        setBusy(true);
        AtomicBoolean cancelFlag = new AtomicBoolean(false);
        activeCancelFlag = cancelFlag;

        executor.execute(() -> ApiClient.streamChat(
                cfg,
                history,
                new ApiClient.StreamCallback() {
                    @Override
                    public void onStatus(String statusLine) {
                        mainHandler.post(() -> {
                            if (cancelFlag.get()) return;
                            adapter.updateThinkingStatus(thinkingIdx, statusLine);
                            scrollToBottom();
                        });
                    }

                    @Override
                    public void onThinking(String thinkingText) {
                        mainHandler.post(() -> {
                            if (cancelFlag.get()) return;
                            adapter.updateThinking(thinkingIdx, thinkingText);
                            scrollToBottom();
                        });
                    }

                    @Override
                    public void onAnswer(String answerText) {
                        mainHandler.post(() -> {
                            if (cancelFlag.get()) return;
                            adapter.convertThinkingToAssistant(thinkingIdx, answerText);
                            scrollToBottom();
                        });
                    }

                    @Override
                    public void onDone(String finalAnswer, String errorMessage) {
                        mainHandler.post(() -> {
                            setBusy(false);
                            if (cancelFlag.get()) {
                                if (finalAnswer == null || finalAnswer.isEmpty()) {
                                    adapter.removeAt(thinkingIdx);
                                }
                                return;
                            }
                            if (finalAnswer != null && !finalAnswer.isEmpty()) {
                                adapter.convertThinkingToAssistant(thinkingIdx, finalAnswer);
                            } else {
                                adapter.removeAt(thinkingIdx);
                                if (errorMessage != null && !errorMessage.isEmpty()) {
                                    adapter.addMessage(new ChatMessage(ChatMessage.ROLE_SYSTEM, "Error: " + errorMessage));
                                } else {
                                    adapter.addMessage(new ChatMessage(ChatMessage.ROLE_SYSTEM, "(empty reply — try again)"));
                                }
                            }
                            if (errorMessage != null && !errorMessage.isEmpty() && finalAnswer != null && !finalAnswer.isEmpty()) {
                                adapter.addMessage(new ChatMessage(ChatMessage.ROLE_SYSTEM, "Error: " + errorMessage));
                            }
                            scrollToBottom();
                        });
                    }
                },
                cancelFlag,
                activeConnHolder
        ));
    }

    private void cancelActiveStream() {
        if (activeCancelFlag != null) {
            activeCancelFlag.set(true);
        }
        HttpURLConnection conn = activeConnHolder[0];
        if (conn != null) {
            executor.execute(conn::disconnect);
        }
        setBusy(false);
    }

    private void startNewChat() {
        cancelActiveStream();
        adapter.clear();
        if (settingsOpen) {
            saveFormToPrefs();
            setSettingsOpen(false);
        }
    }

    private void setBusy(boolean isBusy) {
        busy = isBusy;
        sendBtn.setText(isBusy ? "■" : "↑");
        sendBtn.setContentDescription(getString(isBusy ? R.string.stop : R.string.send));
    }

    private void scrollToBottom() {
        int count = adapter.getItemCount();
        if (count > 0) {
            chatRecycler.scrollToPosition(count - 1);
        }
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
            }
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (settingsOpen) {
            saveFormToPrefs();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelActiveStream();
        executor.shutdownNow();
    }
}
