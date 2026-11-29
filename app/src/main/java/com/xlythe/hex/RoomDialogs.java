package com.xlythe.hex;

import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

final class RoomDialogs {
    interface Join { void enter(String code); }
    interface Rules { void apply(String size, String time, String increment, boolean rated); }

    private RoomDialogs() {}

    static AlertDialog.Builder join(Context context, Join join) {
        AlertDialog.Builder dialog = new AlertDialog.Builder(context);
        LinearLayout content = column(dialog.getContext());
        EditText code = new EditText(content.getContext());
        code.setHint(R.string.room_code);
        code.setSingleLine();
        code.setId(R.id.room_invite_code);
        content.addView(code);
        return dialog.setTitle(R.string.join_code).setView(content)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.join_code, (d, w) -> join.enter(code.getText().toString()));
    }

    static AlertDialog.Builder waiting(Context context, boolean hidden, String code, Runnable rules, Runnable color,
                                       Runnable chat, Runnable cancel) {
        AlertDialog.Builder dialog = new AlertDialog.Builder(context);
        LinearLayout panel = column(dialog.getContext());
        label(panel, R.string.room_code);
        TextView invite = new TextView(panel.getContext());
        invite.setText(code);
        invite.setTextSize(22);
        invite.setTextIsSelectable(true);
        panel.addView(invite);
        TextView summary = new TextView(panel.getContext());
        summary.setId(R.id.room_summary);
        panel.addView(summary);
        LinearLayout actions = new LinearLayout(panel.getContext());
        panel.addView(actions);
        button(actions, R.string.room_rules, rules);
        button(actions, R.string.room_color, color);
        button(actions, R.string.game_chat_button, chat);
        return dialog.setTitle(hidden ? R.string.online_selection_button_invite : R.string.room_waiting_title).setView(scroll(panel))
                .setNegativeButton(android.R.string.cancel, (d, w) -> cancel.run())
                .setPositiveButton(R.string.room_ready, null).setCancelable(false);
    }

    static AlertDialog.Builder rules(Context context, long size, long time, long increment,
                                     boolean rated, Rules apply) {
        AlertDialog.Builder dialog = new AlertDialog.Builder(context);
        LinearLayout panel = column(dialog.getContext());
        EditText board = number(panel, R.string.room_size, size);
        EditText clock = number(panel, R.string.room_time, time);
        EditText bonus = number(panel, R.string.room_increment, increment);
        CheckBox scored = new CheckBox(panel.getContext());
        scored.setText(R.string.room_rated);
        scored.setChecked(rated);
        panel.addView(scored);
        return dialog.setTitle(R.string.room_rules).setView(scroll(panel))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, w) -> apply.apply(
                        board.getText().toString(), clock.getText().toString(),
                        bonus.getText().toString(), scored.isChecked()));
    }

    private static LinearLayout column(Context context) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(16 * context.getResources().getDisplayMetrics().density);
        column.setPadding(padding, 0, padding, 0);
        return column;
    }

    private static ScrollView scroll(View view) {
        ScrollView scroll = new ScrollView(view.getContext());
        scroll.addView(view);
        return scroll;
    }

    private static void label(LinearLayout panel, int resource) {
        TextView label = new TextView(panel.getContext());
        label.setText(resource);
        panel.addView(label);
    }

    private static EditText number(LinearLayout panel, int resource, long value) {
        label(panel, resource);
        EditText number = new EditText(panel.getContext());
        number.setSingleLine();
        number.setInputType(InputType.TYPE_CLASS_NUMBER);
        number.setText(panel.getContext().getString(R.string.room_number, value));
        panel.addView(number);
        return number;
    }

    private static void button(LinearLayout panel, int resource, Runnable action) {
        Button button = new Button(panel.getContext());
        button.setText(resource);
        button.setOnClickListener(v -> action.run());
        panel.addView(button);
    }
}
