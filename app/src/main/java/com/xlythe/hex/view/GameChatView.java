package com.xlythe.hex.view;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.xlythe.hex.R;
import com.xlythe.hex.server.GameChatMessage;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;

public final class GameChatView extends LinearLayout {
    private final ChatAdapter adapter = new ChatAdapter();
    private EditText input;
    private Consumer<String> onSend;

    public GameChatView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        ListView list = findViewById(R.id.chat_messages);
        list.setAdapter(adapter);
        list.setEmptyView(findViewById(R.id.chat_empty));
        input = findViewById(R.id.chat_input);
        View send = findViewById(R.id.chat_send);
        send.setOnClickListener(v -> send());
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEND) return false;
            send();
            return true;
        });
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                send.setEnabled(!s.toString().trim().isEmpty());
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        ViewCompat.setOnApplyWindowInsetsListener(this, (v, insets) -> {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            setPadding(0, safe.top, safe.right, safe.bottom);
            return insets;
        });
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int maxWidth = Math.round(352 * getResources().getDisplayMetrics().density);
        int width = Math.min(maxWidth, MeasureSpec.getSize(widthMeasureSpec));
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightMeasureSpec);
    }

    public void setOnSendListener(Consumer<String> onSend) {
        this.onSend = onSend;
    }

    public void setMessages(List<GameChatMessage> messages) {
        adapter.setMessages(messages);
    }

    private void send() {
        String message = input.getText().toString().trim();
        if (onSend == null || message.isEmpty()) return;
        onSend.accept(message);
        input.setText("");
    }

    private final class ChatAdapter extends BaseAdapter {
        private final List<GameChatMessage> messages = new ArrayList<>();

        void setMessages(List<GameChatMessage> updated) {
            messages.clear();
            messages.addAll(updated);
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return messages.size();
        }

        @Override
        public GameChatMessage getItem(int position) {
            return messages.get(position);
        }

        @Override
        public long getItemId(int position) {
            return getItem(position).id.hashCode();
        }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            View row = recycled;
            if (row == null) {
                row = LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.item_game_chat_message, parent, false);
            }
            GameChatMessage message = getItem(position);
            LinearLayout bubble = row.findViewById(R.id.chat_bubble);
            TextView sender = row.findViewById(R.id.chat_sender);
            TextView text = row.findViewById(R.id.chat_message);
            TextView metadata = row.findViewById(R.id.chat_metadata);

            ((LinearLayout) row).setGravity(
                    message.ownMessage ? Gravity.END : Gravity.START);
            sender.setText(message.ownMessage
                    ? getResources().getString(R.string.game_chat_you)
                    : message.sender);
            text.setText(message.text);

            String time = DateFormat.getTimeFormat(getContext())
                    .format(new Date(message.timestampMillis));
            if (message.delivery == GameChatMessage.Delivery.SENDING) {
                metadata.setText(getResources().getString(R.string.game_chat_sending, time));
            } else if (message.delivery == GameChatMessage.Delivery.FAILED) {
                metadata.setText(getResources().getString(R.string.game_chat_failed, time));
            } else {
                metadata.setText(time);
            }

            bubble.setBackgroundResource(message.ownMessage ? R.drawable.chat_outgoing : R.drawable.chat_incoming);
            return row;
        }
    }
}
