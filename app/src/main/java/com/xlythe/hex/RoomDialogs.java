package com.xlythe.hex;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.xlythe.hex.server.IgGameCenterModels.BoardRef;

/** Shared panel for the room, its rules and invitations. */
final class RoomDialogs extends Dialog {
    interface Join { void enter(String code); }
    interface Rules { void apply(String size, String time, String increment, boolean rated); }

    private static final int INK = 0xffeff4fc;
    private static final int MUTED = 0xffbdcada;
    private static final int SURFACE = 0xff202936;
    private static final int TILE = 0xff303e50;
    private static final int ACCENT = 0xffa3d7ff;
    final LinearLayout panel;
    private final LinearLayout body;
    private final LinearLayout footer;
    private Button primary;

    private RoomDialogs(Context context, int title) {
        super(context);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        panel = column();
        panel.setBackground(shape(SURFACE, 18));
        panel.setPadding(dp(20), dp(14), dp(20), dp(12));
        panel.setFocusableInTouchMode(true);
        TextView heading = label(panel, title, 23, INK);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        androidx.core.view.ViewCompat.setAccessibilityHeading(heading, true);
        ScrollView scroll = new ScrollView(context);
        body = column();
        body.setPadding(0, dp(9), 0, dp(4));
        scroll.addView(body);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1));
        footer = row(panel);
        footer.setGravity(Gravity.END);
        setContentView(panel);
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        window.setDimAmount(0.55f);
        window.setLayout(panelWidth(context), -2);
    }

    static int panelWidth(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        int available = context.getResources().getConfiguration().screenWidthDp;
        return Math.round(Math.min(620, Math.max(1, available - 40)) * density);
    }

    static RoomDialogs join(Context context, Join join) {
        RoomDialogs d = new RoomDialogs(context, R.string.join_code);
        EditText code = d.field(d.body, R.string.room_code, "gc1:2748", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        d.body.getChildAt(0).setLabelFor(R.id.room_invite_code);
        code.setId(R.id.room_invite_code);
        code.setTypeface(Typeface.MONOSPACE);
        d.footer.setPadding(0, d.dp(16), 0, 0);
        d.actions(R.string.join_code, () -> {
            String value = code.getText().toString();
            if (BoardRef.fromJoinCode(value) == null) {
                code.setError(context.getString(R.string.room_invalid));
                code.requestFocus();
                return;
            }
            d.dismiss();
            join.enter(value.trim());
        });
        return d;
    }

    static RoomDialogs waiting(Context context, boolean hidden, String code, Runnable rules, Runnable color,
                               Runnable chat, Runnable cancel) {
        RoomDialogs d = new RoomDialogs(context, hidden ? R.string.online_selection_button_invite : R.string.room_waiting_title);
        LinearLayout invite = d.row(d.body);
        invite.setBackground(d.shape(TILE, 12));
        invite.setPadding(d.dp(14), d.dp(6), d.dp(4), d.dp(6));
        LinearLayout text = d.column();
        invite.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        d.label(text, R.string.room_code, 13, MUTED);
        TextView value = d.text(22, INK);
        value.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        value.setText(code);
        value.setTextIsSelectable(true);
        text.addView(value);
        d.button(invite, android.R.string.copy, false, () -> {
            ClipboardManager clipboard = context.getSystemService(ClipboardManager.class);
            clipboard.setPrimaryClip(ClipData.newPlainText(context.getText(R.string.room_code), code));
        });
        TextView summary = d.text(16, INK);
        summary.setId(R.id.room_summary);
        summary.setPadding(0, d.dp(8), 0, d.dp(6));
        summary.setLineSpacing(d.dp(3), 1f);
        d.body.addView(summary);
        LinearLayout tools = d.row(d.body);
        d.button(tools, R.string.room_rules, false, rules);
        d.button(tools, R.string.room_color, false, color);
        d.button(tools, R.string.game_chat_button, false, chat);
        d.button(d.footer, R.string.room_leave, false, cancel);
        d.primary = d.button(d.footer, R.string.room_ready, true, () -> {});
        d.setCancelable(false);
        return d;
    }

    Button readyButton() { return primary; }

    static RoomDialogs rules(Context context, long size, long time, long increment, boolean rated, Rules apply) {
        RoomDialogs d = new RoomDialogs(context, R.string.room_rules);
        boolean wide = context.getResources().getConfiguration().screenWidthDp >= 480;
        LinearLayout fields = wide ? d.row(d.body) : d.body;
        EditText board = d.number(fields, R.string.room_size, size, wide);
        EditText clock = d.number(fields, R.string.room_time, time, wide);
        EditText bonus = d.number(fields, R.string.room_increment, increment, wide);
        CheckBox scored = new CheckBox(context);
        scored.setText(R.string.room_rated);
        scored.setTextColor(INK);
        scored.setButtonTintList(ColorStateList.valueOf(ACCENT));
        scored.setMinHeight(d.dp(48));
        scored.setChecked(rated);
        d.body.addView(scored);
        d.actions(android.R.string.ok, () -> {
            if (!d.valid(board, 3, 19) || !d.valid(clock, 0, 86400) || !d.valid(bonus, 0, 3600)) return;
            d.dismiss();
            apply.apply(wireNumber(board), wireNumber(clock), wireNumber(bonus), scored.isChecked());
        });
        return d;
    }

    private static String wireNumber(EditText field) {
        return Integer.toString(Integer.parseInt(field.getText().toString()));
    }

    private boolean valid(EditText field, int min, int max) {
        try {
            int value = Integer.parseInt(field.getText().toString());
            if (value >= min && value <= max) return true;
        } catch (NumberFormatException ignored) {
            // An empty or overflowing field needs the same range hint.
        }
        field.requestFocus();
        field.setError(getContext().getString(R.string.room_range, min, max));
        return false;
    }

    private void actions(int positive, Runnable apply) {
        button(footer, android.R.string.cancel, false, this::dismiss);
        button(footer, positive, true, apply);
    }

    private EditText number(LinearLayout parent, int title, long value, boolean wide) {
        LinearLayout group = column();
        LinearLayout.LayoutParams params = wide ? new LinearLayout.LayoutParams(0, -2, 1)
                : new LinearLayout.LayoutParams(-1, -2);
        if (wide && parent.getChildCount() > 0) params.setMarginStart(dp(10));
        parent.addView(group, params);
        EditText field = field(group, title, "", InputType.TYPE_CLASS_NUMBER);
        field.setText(getContext().getString(R.string.room_number, value));
        return field;
    }

    private EditText field(LinearLayout parent, int title, String hint, int input) {
        TextView caption = label(parent, title, 14, MUTED);
        EditText field = new EditText(getContext());
        field.setId(View.generateViewId());
        field.setSingleLine();
        field.setInputType(input);
        field.setTextColor(INK);
        field.setHintTextColor(MUTED);
        field.setHint(hint);
        field.setTextSize(20);
        field.setMinHeight(dp(48));
        field.setPadding(dp(12), 0, dp(12), 0);
        field.setBackground(shape(TILE, 8));
        caption.setLabelFor(field.getId());
        parent.addView(field);
        return field;
    }

    private Button button(LinearLayout parent, int title, boolean highlighted, Runnable action) {
        Button b = new Button(getContext(), null, android.R.attr.borderlessButtonStyle);
        b.setAllCaps(false);
        b.setText(title);
        b.setTextSize(15);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(13), 0, dp(13), 0);
        b.setMinHeight(dp(48));
        b.setTextColor(highlighted ? SURFACE : ACCENT);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x448899aa),
                shape(highlighted ? ACCENT : SURFACE, 12), null));
        b.setOnClickListener(v -> action.run());
        parent.addView(b, new LinearLayout.LayoutParams(-2, -2));
        return b;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(row);
        return row;
    }

    private TextView label(LinearLayout parent, int res, int size, int color) {
        TextView text = text(size, color);
        text.setText(res);
        parent.addView(text);
        return text;
    }

    private TextView text(int size, int color) {
        TextView text = new TextView(getContext());
        text.setTextColor(color);
        text.setTextSize(size);
        return text;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(color);
        result.setCornerRadius(dp(radius));
        return result;
    }

    private int dp(int value) {
        return Math.round(value * getContext().getResources().getDisplayMetrics().density);
    }
}
