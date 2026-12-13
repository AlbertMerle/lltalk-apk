package dev.albert.lltalk;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public final class ChatAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private final List<ChatMessage> items = new ArrayList<>();

    public int addMessage(ChatMessage msg) {
        items.add(msg);
        int idx = items.size() - 1;
        notifyItemInserted(idx);
        return idx;
    }

    public void removeAt(int index) {
        if (index < 0 || index >= items.size()) return;
        items.remove(index);
        notifyItemRemoved(index);
    }

    public void updateThinkingStatus(int index, String label) {
        if (index < 0 || index >= items.size()) return;
        ChatMessage m = items.get(index);
        m.statusLabel = label == null ? "" : label;
        notifyItemChanged(index);
    }

    public void updateThinking(int index, String preview) {
        if (index < 0 || index >= items.size()) return;
        ChatMessage m = items.get(index);
        m.thinkingPreview = preview == null ? "" : preview;
        notifyItemChanged(index);
    }

    public void convertThinkingToAssistant(int index, String answer) {
        if (index < 0 || index >= items.size()) return;
        ChatMessage m = items.get(index);
        if (m.role != ChatMessage.ROLE_ASSISTANT) {
            m.role = ChatMessage.ROLE_ASSISTANT;
            m.content = answer;
            notifyItemChanged(index);
        } else {
            m.content = answer;
            notifyItemChanged(index, "text");
        }
    }

    public void clear() {
        int size = items.size();
        items.clear();
        if (size > 0) {
            notifyItemRangeRemoved(0, size);
        }
    }

    public List<ChatMessage> snapshotConversation() {
        List<ChatMessage> out = new ArrayList<>();
        for (ChatMessage m : items) {
            if (m.role == ChatMessage.ROLE_USER || m.role == ChatMessage.ROLE_ASSISTANT) {
                out.add(new ChatMessage(m.role, m.content));
            }
        }
        return out;
    }

    @Override
    public int getItemViewType(int position) {
        return items.get(position).role;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        if (viewType == ChatMessage.ROLE_USER) {
            return new TextHolder(inf.inflate(R.layout.item_msg_user, parent, false));
        } else if (viewType == ChatMessage.ROLE_ASSISTANT) {
            return new TextHolder(inf.inflate(R.layout.item_msg_assistant, parent, false));
        } else if (viewType == ChatMessage.ROLE_THINKING) {
            return new ThinkingHolder(inf.inflate(R.layout.item_msg_thinking, parent, false));
        } else {
            return new TextHolder(inf.inflate(R.layout.item_msg_system, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        ChatMessage msg = items.get(position);
        if (holder instanceof TextHolder) {
            ((TextHolder) holder).textView.setText(msg.content);
        } else if (holder instanceof ThinkingHolder) {
            ThinkingHolder th = (ThinkingHolder) holder;
            if (msg.statusLabel != null && !msg.statusLabel.isEmpty()) {
                th.labelView.setText(msg.statusLabel);
            } else {
                th.labelView.setText(R.string.thinking);
            }
            if (msg.thinkingPreview != null && !msg.thinkingPreview.isEmpty()) {
                th.previewView.setVisibility(View.VISIBLE);
                String t = msg.thinkingPreview;
                if (t.length() > 360) {
                    t = "…" + t.substring(t.length() - 360);
                }
                th.previewView.setText(t);
            } else {
                th.previewView.setVisibility(View.GONE);
            }
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private static final class TextHolder extends RecyclerView.ViewHolder {
        final TextView textView;

        TextHolder(@NonNull View itemView) {
            super(itemView);
            textView = itemView.findViewById(R.id.msgText);
        }
    }

    private static final class ThinkingHolder extends RecyclerView.ViewHolder {
        final TextView labelView;
        final TextView previewView;

        ThinkingHolder(@NonNull View itemView) {
            super(itemView);
            labelView = itemView.findViewById(R.id.thinkingLabel);
            previewView = itemView.findViewById(R.id.thinkingPreview);
        }
    }
}
