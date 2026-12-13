package dev.albert.lltalk;

public final class ChatMessage {
    public static final int ROLE_USER = 0;
    public static final int ROLE_ASSISTANT = 1;
    public static final int ROLE_SYSTEM = 2;
    public static final int ROLE_THINKING = 3;

    public int role;
    public String content;
    public String thinkingPreview;
    public String statusLabel;

    public ChatMessage(int role, String content) {
        this.role = role;
        this.content = content == null ? "" : content;
        this.thinkingPreview = "";
        this.statusLabel = "";
    }

    public String apiRole() {
        if (role == ROLE_USER) return "user";
        if (role == ROLE_ASSISTANT) return "assistant";
        return "system";
    }
}
