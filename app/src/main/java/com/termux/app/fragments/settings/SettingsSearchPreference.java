package com.termux.app.fragments.settings;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.view.View;
import android.widget.EditText;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.termux.R;

/**
 * The search field: on the Settings root, and on the search screen any other screen opens. What a
 * query shows stays with the owner (trmx/TrmxSearchResults); this row only reports the query
 * as it changes and when the keyboard's search key submits it.
 */
@Keep
public final class SettingsSearchPreference extends Preference {

    public interface OnQueryChangedListener {
        void onQueryChanged(@NonNull String query);
    }

    /** The keyboard's search (or Enter) key on a query: open the first result. */
    public interface OnQuerySubmitListener {
        void onQuerySubmit(@NonNull String query);
    }

    private String mQuery = "";
    private OnQueryChangedListener mListener;
    @Nullable private OnQuerySubmitListener mSubmitListener;
    @Nullable private CharSequence mHint;
    private boolean mUserFocused;
    /** Set by {@link #requestFocusOnBind}: the next bind brings the keyboard up, once. */
    private boolean mShowImeOnNextBind;

    public SettingsSearchPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.preference_settings_search);
        setSelectable(false);
        setPersistent(false);
        setIconSpaceReserved(false);
    }

    public void setOnQueryChangedListener(@Nullable OnQueryChangedListener listener) {
        mListener = listener;
    }

    public void setOnQuerySubmitListener(@Nullable OnQuerySubmitListener listener) {
        mSubmitListener = listener;
    }

    /** Exposed for tests driving a submit without a bound view. */
    @Nullable
    public OnQuerySubmitListener getOnQuerySubmitListener() {
        return mSubmitListener;
    }

    @Nullable private CharSequence mChipText;
    @Nullable private Runnable mChipTap;

    /**
     * A chip beside the field ({@code text}), {@code onTap} its tap: Trmx's Changed filter, as the
     * prototype's root shows it. Null takes it away; a screen that sets none shows none.
     */
    public void setChip(@Nullable CharSequence text, @Nullable Runnable onTap) {
        mChipText = text;
        mChipTap = onTap;
        notifyChanged();
    }

    /** Exposed for tests: the chip's tap, or null when there is no chip. */
    @Nullable
    public Runnable getChipTap() {
        return mChipText == null ? null : mChipTap;
    }

    /** The field's placeholder, such as "Search Home"; null keeps the layout's own. */
    public void setHint(@Nullable CharSequence hint) {
        mHint = hint;
        notifyChanged();
    }

    /**
     * Opens with the field focused and the keyboard up: the search screen is opened to type in,
     * unlike the root, where the field waits for a tap.
     */
    public void requestFocusOnBind() {
        mUserFocused = true;
        mShowImeOnNextBind = true;
    }

    /**
     * Empties the field and reports the empty query, so the screen's own rows come back. The field
     * goes back to waiting for a tap, as on a fresh visit.
     */
    public void clearQuery() {
        if (mQuery.isEmpty()) return;
        mQuery = "";
        mUserFocused = false;
        mShowImeOnNextBind = false;
        if (mListener != null) mListener.onQueryChanged(mQuery);
        notifyChanged();
    }

    /** Types {@code query} into the field and reports it, as if it had been typed. */
    public void setQuery(@NonNull String query) {
        if (query.equals(mQuery)) return;
        mQuery = query;
        if (mListener != null) mListener.onQueryChanged(mQuery);
        notifyChanged();
    }

    /** Exposed for tests driving a query without a bound view. */
    @Nullable
    public OnQueryChangedListener getOnQueryChangedListener() {
        return mListener;
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        // This row takes focus below (to keep the IME shut on entry), and the preference row's
        // default selectable background paints its focused state as a light full-width band
        // behind the pill. The pill drawable is the only chrome this row should show.
        holder.itemView.setBackground(null);
        // A focused row with no background gets a band from Android itself when a neighbour comes or goes.
        holder.itemView.setDefaultFocusHighlightEnabled(false);
        View chip = holder.findViewById(R.id.settings_search_chip);
        if (chip instanceof android.widget.TextView) {
            Runnable tap = mChipTap;
            boolean shown = mChipText != null;
            if (shown) ((android.widget.TextView) chip).setText(mChipText);
            chip.setOnClickListener(shown && tap != null ? v -> tap.run() : null);
            chip.setVisibility(shown ? View.VISIBLE : View.GONE);
        }
        EditText input = (EditText) holder.findViewById(R.id.settings_search_input);
        if (input == null) return;
        Object oldWatcher = input.getTag(R.id.settings_search_input);
        if (oldWatcher instanceof TextWatcher) input.removeTextChangedListener((TextWatcher) oldWatcher);
        if (mHint != null && !mHint.equals(input.getHint())) input.setHint(mHint);
        input.setOnEditorActionListener((view, actionId, event) -> {
            boolean enter = event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER
                && event.getAction() == android.view.KeyEvent.ACTION_DOWN;
            if (actionId != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                && actionId != android.view.inputmethod.EditorInfo.IME_ACTION_DONE && !enter) return false;
            if (mSubmitListener != null) mSubmitListener.onQuerySubmit(mQuery);
            return true;
        });
        if (!mQuery.contentEquals(input.getText())) {
            input.setText(mQuery);
            input.setSelection(input.length());
        }
        // Every keystroke filters the list, and the list binds this row again. The first bind
        // keeps the IME shut by parking focus on the row; a bind while the reader is typing must
        // do the opposite and hand the field its focus and caret back, or the keyboard drops
        // mid-word. A tap into the field does not always arrive as a click, so focus itself is
        // what marks the reader's interest.
        View.OnFocusChangeListener own = input.getOnFocusChangeListener();
        if (own instanceof FocusWatch) own = ((FocusWatch) own).mFieldsOwn;
        input.setOnFocusChangeListener(new FocusWatch(this, own));
        if (mUserFocused || !mQuery.isEmpty()) {
            mUserFocused = true;
            if (!input.hasFocus()) input.requestFocus();
            input.setSelection(input.length());
            // Only the search screen's first bind asks for the keyboard; a rebind (Back to the
            // screen, a results refresh) leaves it as the reader left it.
            if (mShowImeOnNextBind) {
                mShowImeOnNextBind = false;
                input.post(() -> {
                    android.view.inputmethod.InputMethodManager ime = (android.view.inputmethod.InputMethodManager)
                        input.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (ime != null && input.hasFocus()) ime.showSoftInput(input, 0);
                });
            }
        } else {
            input.clearFocus();
            holder.itemView.setFocusableInTouchMode(true);
            holder.itemView.requestFocus();
        }
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                mQuery = value == null ? "" : value.toString();
                if (mListener != null) mListener.onQueryChanged(mQuery);
            }
            @Override public void afterTextChanged(Editable editable) {}
        };
        input.addTextChangedListener(watcher);
        input.setTag(R.id.settings_search_input, watcher);
    }

    /** Notes the reader's interest, and passes the focus on to the field's own listener (its clear button's). */
    private static final class FocusWatch implements View.OnFocusChangeListener {
        @NonNull private final SettingsSearchPreference mSearch;
        @Nullable final View.OnFocusChangeListener mFieldsOwn;

        FocusWatch(@NonNull SettingsSearchPreference search, @Nullable View.OnFocusChangeListener fieldsOwn) {
            mSearch = search;
            mFieldsOwn = fieldsOwn;
        }

        @Override
        public void onFocusChange(View view, boolean hasFocus) {
            if (hasFocus) mSearch.mUserFocused = true;
            if (mFieldsOwn != null) mFieldsOwn.onFocusChange(view, hasFocus);
        }
    }
}
