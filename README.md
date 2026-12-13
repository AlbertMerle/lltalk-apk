# LLTalk for Android

Minimal, dark, native Android chat client for **OpenAI-compatible AI endpoints** — local LAN servers (`llmserve`, `llama.cpp`, `llama-apk`, Ollama, LM Studio), custom remote APIs, and built-in **Venice.ai** support.

## Features

- **Custom / Local Endpoints**:
  - Enter a bare LAN IP (e.g. `192.168.1.50` → auto-expands to `http://192.168.1.50:8080/v1`), a localhost port (`127.0.0.1:8080` for `llama-apk`), a [`route-to-route-api`](https://github.com/AlbertMerle/route-to-route-api) relay/tunnel URL (`https://your-tunnel.example.com/v1`), or any full OpenAI-compatible URL (`https://openrouter.ai/api/v1`, Ollama `:11434/v1`, etc.).
  - Optional API key (`Authorization: Bearer …`).
  - Cleartext HTTP enabled so local/LAN servers work out of the box.
- **Admin-Endpoint Preset**:
  - One-tap **Admin-Endpoint** tab that automatically routes to `http://198.245.59.3:1778/v1` (matching [`route-to-route-api`](https://github.com/AlbertMerle/route-to-route-api)'s default port `1778`).
- **Venice.ai Built-In Preset**:
  - One-tap **Venice.ai** tab (`https://api.venice.ai/api/v1`).
  - Fetches available Venice text models via `/models` (plus manual model ID override).
  - Supports `venice_parameters`:
    - Web search (`off` / `auto` / `on`)
    - Web citations
    - URL web scraping
    - Venice default system prompt toggle
    - Character slug
- **On-Device Internet Research Harness** (works with *any* local or remote model):
  - Quick **Globe** toggle in the top bar turns internet research ON/OFF per chat.
  - **Agentic (Tool Loop)** mode: exposes OpenAI `web_search` and `fetch_webpage` tools to the model (up to 5 rounds per turn) with live progress (`Searching: "…"`, `Reading: …`). Automatically falls back to pre-search if the endpoint doesn't support OpenAI `tools`.
  - **Always Search + Read Pages** mode: searches the web, fetches pasted URLs + top result pages, and feeds the extracted text to the model — works even on small local models without tool calling.
  - Search backends: **Built-in** (zero-key Wikipedia + DuckDuckGo Instant Answer), **SearXNG** (custom/LAN URL), **Tavily API**, or **Brave Search API**.
- **LLTalk Chat UX**:
  - Streaming SSE replies with Stop button (`■`) and New chat (`+`).
  - Live **Thinking…** spinner and 3-line reasoning preview for both `reasoning_content` and `<think>…</think>` blocks.
  - Per-provider saved credentials (switching between Custom/Local and Venice.ai keeps both keys/models saved).

## Build

Requires JDK 17 and Android SDK (API 35):

```bash
./gradlew assembleDebug
```

The APK is output to `app/build/outputs/apk/debug/app-debug.apk`.
