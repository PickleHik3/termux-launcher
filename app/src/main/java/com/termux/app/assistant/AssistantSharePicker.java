package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.ImageViewCompat;

import com.termux.R;
import com.termux.app.launcher.popup.ConfirmCard;
import com.termux.app.launcher.popup.LayerPopupWindow;
import com.termux.app.launcher.popup.PopupGlass;
import com.termux.app.launcher.popup.PopupGlassPolicy;
import com.termux.app.window.WindowLayers;

import java.util.List;
import java.util.function.Consumer;

/** The user's open terminals in a card over the composer, to pick the one a chat may see. */
final class AssistantSharePicker {
    private static final float WIDTH_DP = 320f, EDGE_DP = 16f, GAP_DP = 8f, SIDE_DP = 20f, ROW_DP = 52f, CORNER_DP = 24f, MOST_DP = 424f;
    /** Less room than this over the composer, and the card stands over it. */
    private static final float LEAST_DP = 180f;

    @NonNull private final View owner;
    @Nullable private PopupWindow popup;

    /** {@code owner}: a view of the page. */
    AssistantSharePicker(@NonNull View owner) {
        this.owner = owner;
    }

    void dismiss() {
        if (popup != null) popup.dismiss();
        popup = null;
    }

    /** Where {@code terminal} stands, "Workspace 2" or the Workspace's name. */
    @NonNull
    static String placeOf(@NonNull Context context, @NonNull OpenTerminal terminal) {
        if (terminal.workspace == 0) return context.getString(R.string.window_menu_home);
        return terminal.workspaceName == null || terminal.workspaceName.isEmpty()
            ? context.getString(R.string.window_menu_workspace, terminal.workspace) : terminal.workspaceName;
    }

    /** {@code model}: who will read it. {@code over}: the composer. */
    void show(@NonNull List<OpenTerminal> terminals, @NonNull String model, @NonNull View over,
              @NonNull AssistantUi.Palette p, @NonNull Consumer<OpenTerminal> picked) {
        dismiss();
        Context context = owner.getContext();
        boolean layered = PopupGlassPolicy.hostedInLayer(WindowLayers.layerOf(owner));
        ViewGroup host = layered ? WindowLayers.host(owner.getRootView()::findViewById, PopupGlassPolicy.LAYER) : null;
        int edge = AssistantUi.dp(context, EDGE_DP), gap = AssistantUi.dp(context, GAP_DP);
        Rect room = ConfirmCard.viewport(owner, host);
        int[] at = new int[2];
        if (host != null) over.getLocationInWindow(at);
        else over.getLocationOnScreen(at);

        View content = content(context, terminals, model, p, picked);
        int width = Math.min(AssistantUi.dp(context, WIDTH_DP), over.getWidth());
        content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int bottom = at[1] - gap, wanted = Math.min(content.getMeasuredHeight(), AssistantUi.dp(context, MOST_DP));
        // On its side with the keyboard up there is no room above: down over the composer and the launcher's keyboard then.
        if (bottom - room.top - edge < Math.min(wanted, AssistantUi.dp(context, LEAST_DP))) {
            bottom = Math.min(room.bottom - gap, room.top + edge + wanted);
        }
        int height = Math.min(wanted, bottom - room.top - edge);

        PopupGlass.Look trmx = PopupGlass.trmxLook(context, p.surfaceHigh);
        PopupGlass.Look look = trmx != null ? trmx
            : new PopupGlass.Look(100, 0, 0, AssistantUi.dp(context, CORNER_DP), p.surfaceHigh);
        FrameLayout slab = new PopupGlass(context, owner, look, PopupGlassPolicy.kind(layered, look.blurDp)).root();
        slab.addView(content, new FrameLayout.LayoutParams(width, height));
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            slab.setAccessibilityPaneTitle(context.getString(R.string.assistant_share_terminal));
        }
        PopupWindow card = layered ? new LayerPopupWindow(owner, slab, width, height) : new PopupWindow(slab, width, height, true);
        if (layered) card.setBackgroundDrawable(null);
        card.setFocusable(true);
        card.setOutsideTouchable(true);
        card.setOnDismissListener(() -> {
            if (popup == card) popup = null;
        });
        popup = card;
        boolean rtl = owner.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        card.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, rtl ? at[0] + over.getWidth() - width : at[0], bottom - height);
    }

    @NonNull
    private View content(@NonNull Context context, @NonNull List<OpenTerminal> terminals, @NonNull String model,
                         @NonNull AssistantUi.Palette p, @NonNull Consumer<OpenTerminal> picked) {
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        int side = AssistantUi.dp(context, SIDE_DP);
        list.setPadding(0, AssistantUi.dp(context, 18), 0, AssistantUi.dp(context, 8));
        TextView title = AssistantUi.text(context);
        AssistantUi.typeWeight(title, 16f, 22f, 600, p.onSurface);
        title.setText(R.string.assistant_share_terminal);
        title.setPadding(side, 0, side, 0);
        list.addView(title);
        TextView note = AssistantUi.text(context);
        AssistantUi.bodySmall(note, p.onSurfaceVariant);
        note.setText(terminals.isEmpty() ? context.getString(R.string.assistant_share_none)
            : context.getString(R.string.assistant_share_sent, model));
        note.setPadding(side, AssistantUi.dp(context, 4), side, AssistantUi.dp(context, terminals.isEmpty() ? 12 : 8));
        list.addView(note);
        for (OpenTerminal terminal : terminals) {
            list.addView(row(context, terminal, alike(terminal, terminals), p, () -> {
                dismiss();
                picked.accept(terminal);
            }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        ScrollView scroll = new ScrollView(context);
        scroll.addView(list);
        return scroll;
    }

    /** Whether another row would read the same. */
    private static boolean alike(@NonNull OpenTerminal terminal, @NonNull List<OpenTerminal> terminals) {
        for (OpenTerminal other : terminals) {
            if (other != terminal && other.name.equals(terminal.name) && other.workspace == terminal.workspace) return true;
        }
        return false;
    }

    /** {@code told}: with the last thing it printed, to tell it from one that reads the same. */
    @NonNull
    private static View row(@NonNull Context context, @NonNull OpenTerminal terminal, boolean told,
                            @NonNull AssistantUi.Palette p, @NonNull Runnable onTap) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int side = AssistantUi.dp(context, SIDE_DP), v = AssistantUi.dp(context, 8);
        row.setPadding(side, v, side, v);
        row.setMinimumHeight(AssistantUi.dp(context, ROW_DP));
        row.setBackground(androidx.appcompat.content.res.AppCompatResources.getDrawable(context,
            selectable(context)));
        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.ic_ms_terminal);
        ImageViewCompat.setImageTintList(icon, android.content.res.ColorStateList.valueOf(p.onSurfaceVariant));
        row.addView(icon, new LinearLayout.LayoutParams(AssistantUi.dp(context, 24), AssistantUi.dp(context, 24)));
        TextView name = AssistantUi.text(context);
        AssistantUi.body(name, p.onSurface);
        name.setSingleLine(true);
        // A path is told by its end.
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        name.setText(terminal.name);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        np.setMarginStart(AssistantUi.dp(context, 16));
        np.setMarginEnd(AssistantUi.dp(context, 12));
        com.termux.terminal.TerminalEmulator screen = told ? terminal.shell.getEmulator() : null;
        String said = screen == null ? "" : AssistantShellText.lastSaid(screen);
        if (said.isEmpty()) {
            row.addView(name, np);
        } else {
            LinearLayout both = new LinearLayout(context);
            both.setOrientation(LinearLayout.VERTICAL);
            both.addView(name);
            TextView last = AssistantUi.text(context);
            AssistantUi.bodySmall(last, p.onSurfaceVariant);
            last.setSingleLine(true);
            last.setEllipsize(android.text.TextUtils.TruncateAt.END);
            last.setText(said);
            both.addView(last);
            row.addView(both, np);
        }
        TextView place = AssistantUi.text(context);
        AssistantUi.bodySmall(place, p.onSurfaceVariant);
        place.setSingleLine(true);
        place.setMaxWidth(AssistantUi.dp(context, 130));
        place.setEllipsize(android.text.TextUtils.TruncateAt.END);
        place.setText(placeOf(context, terminal));
        row.addView(place);
        row.setOnClickListener(view -> onTap.run());
        return row;
    }

    private static int selectable(@NonNull Context context) {
        android.util.TypedValue value = new android.util.TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return value.resourceId;
    }
}
