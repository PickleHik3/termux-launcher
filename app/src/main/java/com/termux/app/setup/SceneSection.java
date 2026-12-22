package com.termux.app.setup;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.shared.logger.Logger;

import java.io.IOException;
import java.io.InputStream;

/**
 * One {@link FlowScene} on its own page: its still and what it shows. The still is drawn here until
 * a poster takes its place. A recording plays at a tap, never by itself.
 */
final class SceneSection implements SetupSection {

    /** A poster is decoded no wider than this: what a phone's page can show of it. */
    private static final int POSTER_MAX_PX = 1080;

    @NonNull private final FlowScene mScene;
    @Nullable private DemoClipView mClip;

    SceneSection(@NonNull FlowScene scene) {
        mScene = scene;
    }

    @Override
    public int nameRes() {
        return mScene.title;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        LinearLayout page = FlowRows.page(context);
        FlowRows.heading(page, mScene.title, 0);
        SetupUi.lead(page, context.getString(mScene.line));
        SceneFrame frame = new SceneFrame(context, mScene);
        Bitmap poster = poster(context);
        if (poster != null) {
            ImageView picture = new ImageView(context);
            picture.setImageBitmap(poster);
            picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
            picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            frame.addView(picture, fill());
        } else {
            frame.addView(drawn(context, page), fill());
        }
        page.addView(frame, WelcomeSection.preview(context));
        if (mScene.hasClip(context)) {
            MaterialButton play = new MaterialButton(context, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
            play.setAllCaps(false);
            play.setText(R.string.flow_scene_play);
            play.setOnClickListener(view -> {
                if (mClip == null) {
                    mClip = new DemoClipView(context);
                    mClip.setClip(mScene.clip());
                    mClip.setPlayOnce(null);
                    frame.addView(mClip, fill());
                } else {
                    mClip.stop();
                }
                mClip.start();
            });
            page.addView(play, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (mScene == FlowScene.FISH_GUIDE) {
            LinearLayout rows = FlowRows.section(page, 0);
            FlowRows.row(rows, R.string.flow_fish_prompt, R.string.flow_fish_prompt_line);
            FlowRows.row(rows, R.string.flow_fish_cd, R.string.flow_fish_cd_line);
            FlowRows.row(rows, R.string.flow_fish_list, R.string.flow_fish_list_line);
            FlowRows.row(rows, R.string.flow_fish_suggest, R.string.flow_fish_suggest_line);
        }
        return page;
    }

    @Override
    public void onHidden() {
        if (mClip != null) mClip.stop();
        mClip = null;
    }

    @Nullable
    private Bitmap poster(@NonNull Context context) {
        try (InputStream size = context.getAssets().open(mScene.poster());
             InputStream pixels = context.getAssets().open(mScene.poster())) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(size, null, options);
            options.inSampleSize = 1;
            while (options.outWidth / options.inSampleSize > POSTER_MAX_PX) options.inSampleSize *= 2;
            options.inJustDecodeBounds = false;
            return BitmapFactory.decodeStream(pixels, null, options);
        } catch (IOException none) {
            return null;
        } catch (RuntimeException unreadable) {
            Logger.logStackTraceWithMessage("SceneSection", "No poster of " + mScene.id, unreadable);
            return null;
        }
    }

    // ---- the drawn stills ---------------------------------------------------------------------

    @NonNull
    private View drawn(@NonNull Context context, @NonNull View ink) {
        LinearLayout panes = new LinearLayout(context);
        panes.setOrientation(LinearLayout.VERTICAL);
        switch (mScene) {
            case ROOM_TO_WORK:
                pane(panes, ink, 1.2f, true, terminal(context, ink, "~/site", "ls", "index.html  notes.md  photos"));
                pane(panes, ink, 1f, false, terminal(context, ink, "~", "date", "09:41"));
                break;
            case LINUX_APPS:
                pane(panes, ink, 1f, false, words(context, ink, R.string.flow_scene_linux_files, false));
                pane(panes, ink, 1.4f, true, words(context, ink, R.string.flow_scene_linux_note, true));
                break;
            case STORE:
                pane(panes, ink, 1f, true, terminal(context, ink, "~", "tlstore", ""));
                break;
            default:
                pane(panes, ink, 1f, true, terminal(context, ink, "~/Music", "ls",
                    "\uf07b demos  \uf07b live  \uf001 set.flac"));
                break;
        }
        return panes;
    }

    private static void pane(@NonNull LinearLayout panes, @NonNull View ink, float weight, boolean focused,
                             @NonNull View content) {
        Context context = panes.getContext();
        FrameLayout pane = new FrameLayout(context);
        GradientDrawable ground = new GradientDrawable();
        ground.setCornerRadius(SetupUi.dp(context, 18));
        ground.setColor(FlowRows.tonal(ink));
        ground.setStroke(SetupUi.dp(context, focused ? 2 : 1), focused ? SetupUi.accent(ink)
            : ColorUtils.setAlphaComponent(SetupUi.onSurface(ink), 60));
        pane.setBackground(ground);
        int pad = SetupUi.dp(context, 16);
        pane.setPadding(pad, pad, pad, pad);
        pane.addView(content);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, weight);
        if (panes.getChildCount() > 0) params.topMargin = SetupUi.dp(context, 8);
        panes.addView(pane, params);
    }

    @NonNull
    private static View terminal(@NonNull Context context, @NonNull View ink, @NonNull String folder,
                                 @NonNull String command, @NonNull String output) {
        TextView view = SetupUi.text(context, 15f, false, SetupUi.onSurface(ink));
        view.setTypeface(Typeface.MONOSPACE);
        SpannableStringBuilder text = new SpannableStringBuilder("\uf07c " + folder);
        text.setSpan(new ForegroundColorSpan(SetupUi.accent(ink)), 0, text.length(), 0);
        text.append("\n❯ ").append(command);
        if (!output.isEmpty()) text.append('\n').append(output);
        view.setText(com.termux.shared.termux.font.NerdFontSpans.span(context, text));
        view.setLineSpacing(SetupUi.dp(context, 4), 1f);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    @NonNull
    private static View words(@NonNull Context context, @NonNull View ink, @StringRes int words, boolean document) {
        TextView view = SetupUi.text(context, document ? 17f : 15f, false, SetupUi.onSurface(ink));
        view.setText(words);
        view.setLineSpacing(SetupUi.dp(context, 4), 1f);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    @NonNull
    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT);
    }

    /** Holds a scene in its own shape: as large as the page allows, never cut and never stretched. */
    private static final class SceneFrame extends FrameLayout {
        @NonNull private final FlowScene mScene;

        SceneFrame(@NonNull Context context, @NonNull FlowScene scene) {
            super(context);
            mScene = scene;
            setMinimumHeight(SetupUi.dp(context, 200));
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int height = MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY
                ? MeasureSpec.getSize(heightSpec) : getSuggestedMinimumHeight();
            int wanted = Math.round(width * (float) mScene.ratioHeight / mScene.ratioWidth);
            int fit = Math.min(height, wanted);
            int across = Math.round(fit * (float) mScene.ratioWidth / mScene.ratioHeight);
            // The frame takes the page's width and the picture stands in its middle.
            int side = Math.max(0, (width - Math.max(across, Math.min(width, SetupUi.dp(getContext(), 260)))) / 2);
            setPadding(side, 0, side, height - fit);
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        }
    }
}
