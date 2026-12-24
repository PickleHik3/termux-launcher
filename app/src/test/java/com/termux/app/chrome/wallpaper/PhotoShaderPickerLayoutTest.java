package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.chrome.scene.ShaderStore;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The two entry buttons and the Depth row at a ~360dp width and font scale 1.3, with real text
 * metrics: the buttons are equal and single line, and the longest Depth row (a picked image after
 * the photo changed, with its second line) keeps its label clear of its buttons.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {android.os.Build.VERSION_CODES.TIRAMISU}, qualifiers = "w360dp-h780dp-xxhdpi", application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PhotoShaderPickerLayoutTest {

    private Activity mActivity;
    private ContextThemeWrapper mThemed;
    private float mDensity;

    @Before
    public void setUp() {
        RuntimeEnvironment.setFontScale(1.3f);
        mActivity = Robolectric.buildActivity(Activity.class).setup().get();
        mThemed = new ContextThemeWrapper(mActivity, R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        mDensity = mThemed.getResources().getDisplayMetrics().density;
    }

    private void layOut(@NonNull View v) {
        int w = Math.round(360 * mDensity);
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
    }

    @Test
    public void entryButtonsAreEqualWidthAndSingleLine() {
        ShaderListPage page = new ShaderListPage(mThemed, new ShaderListPage.Listener() {
            @Override public void onPick(@NonNull String id) {}
            @Override public void onPickExample(@NonNull String slug) {}
            @Override public void onOpen(@NonNull String id) {}
            @Override public void onOpenExample(@NonNull String slug) {}
            @Override public void onNew() {}
            @Override public void onFromPhoto() {}
            @Override public void onBackToPhoto() {}
        });
        layOut(page.root());
        TextView a = (TextView) page.newButton();
        TextView b = (TextView) page.fromPhotoButton();
        assertTrue(a.getWidth() > 0);
        assertEquals(a.getWidth(), b.getWidth());
        assertEquals(1, a.getLineCount());
        assertEquals(1, b.getLineCount());
        assertEquals(a.getTop(), b.getTop());
    }

    private final java.util.List<SceneGallery.Entry> mGot = new java.util.ArrayList<>();

    private ShaderListPage shaderPage() {
        return new ShaderListPage(mThemed, new ShaderListPage.Listener() {
            @Override public void onGetScene(@NonNull SceneGallery.Entry entry) { mGot.add(entry); }
            @Override public void onPick(@NonNull String id) {}
            @Override public void onPickExample(@NonNull String slug) {}
            @Override public void onOpen(@NonNull String id) {}
            @Override public void onOpenExample(@NonNull String slug) {}
            @Override public void onNew() {}
            @Override public void onFromPhoto() {}
            @Override public void onBackToPhoto() {}
        });
    }

    private void layOutPage(@NonNull View v, int widthDp, int heightDp) {
        int w = Math.round(widthDp * mDensity);
        int h = Math.round(heightDp * mDensity);
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
    }

    @Test
    public void shaderRowFitsInsideCard() {
        int[][] phones = {{360, 780}, {411, 919}};
        float[] scales = {1f, 1.3f};
        for (int[] phone : phones) {
            for (float scale : scales) {
                RuntimeEnvironment.setFontScale(scale);
                ShaderListPage page = shaderPage();
                // The picker's 280dp less the kind row: what the page is laid out in.
                layOutPage(page.root(), phone[0], 228);
                page.showForTest(java.util.Arrays.asList("Waves", "A rather long shader name", "Rain"),
                    com.termux.app.chrome.scene.WallpaperMotion.photo());
                layOutPage(page.root(), phone[0], 228);
                String what = phone[0] + "dp, font " + scale;
                assertTrue(what + ": no vertical swipe, content " + page.scrollContent().getMeasuredHeight()
                        + " page " + page.root().getHeight() + " tile " + page.tile(0).getHeight()
                        + " w " + page.tile(0).getWidth(),
                    page.scrollContent().getMeasuredHeight() <= page.root().getHeight());
                for (int i = 0; i < page.tileCount(); i++) {
                    View tile = page.tile(i);
                    assertTrue(what + ": tile and its name end inside the page",
                        page.scrollContent().getTop() + ((View) page.rowScroll()).getTop()
                            + tile.getBottom() <= page.root().getHeight());
                    assertTrue(what + ": a thumbnail still shows", tile.getWidth() > 0);
                }
            }
        }
    }

    @Test
    public void theGalleryEndsTheRow_aTileGetsItsScene_andOfflineIsOneLine() {
        ShaderListPage page = shaderPage();
        layOutPage(page.root(), 360, 228);
        page.showForTest(java.util.Collections.singletonList("Waves"), com.termux.app.chrome.scene.WallpaperMotion.photo());
        SceneGallery.Entry fog = new SceneGallery.Entry("fog", "Harbour Fog", "", null,
            "https://picklehik3.github.io/scenes/fog/fog.tlscene", "ab");
        page.galleryForTest(java.util.Collections.singletonList(fog), false);
        layOutPage(page.root(), 360, 228);
        assertEquals("the saved shader and the gallery's scene", 2, page.tileCount());
        View tile = page.tile(1);
        assertEquals("Harbour Fog, from the gallery", tile.getContentDescription().toString());
        assertTrue("the gallery tile fits the card like the others",
            page.scrollContent().getTop() + ((View) page.rowScroll()).getTop() + tile.getBottom()
                <= page.root().getHeight());
        tile.performClick();
        assertEquals(java.util.Collections.singletonList(fog), mGot);
        assertTrue(rowTexts(page).contains("Gallery"));

        page.galleryForTest(null, true);
        assertEquals("offline: no gallery tiles", 1, page.tileCount());
        assertTrue(rowTexts(page).contains("The gallery can't be reached right now"));

        page.galleryForTest(java.util.Collections.emptyList(), false);
        assertFalse("a gallery with nothing to add shows no heading", rowTexts(page).contains("Gallery"));

        java.util.List<SceneGallery.Entry> many = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) {
            many.add(new SceneGallery.Entry("s" + i, "Scene " + i, "", null, "https://picklehik3.github.io/scenes/x", "ab"));
        }
        page.galleryForTest(many, false);
        assertEquals("each tile holds a poster: the row stops at its cap",
            1 + ShaderListPage.MAX_GALLERY_TILES, page.tileCount());
    }

    private static java.util.List<String> rowTexts(ShaderListPage page) {
        java.util.List<String> out = new java.util.ArrayList<>();
        android.view.ViewGroup row = (android.view.ViewGroup) ((android.view.ViewGroup) page.rowScroll()).getChildAt(0);
        for (int i = 0; i < row.getChildCount(); i++) {
            View v = row.getChildAt(i);
            if (v instanceof android.widget.TextView) out.add(((android.widget.TextView) v).getText().toString());
        }
        return out;
    }

    /** The page's own side margin, that of the Photo, Video and Shader tabs over it. */
    private int margin() {
        return mThemed.getResources().getDimensionPixelSize(R.dimen.settings_gutter);
    }

    private static final java.util.List<String> MANY = java.util.Arrays.asList(
        "a", "b", "c", "d", "e", "f", "g", "h", "i", "j");

    @Test
    public void overflowingRtlRowOpensOnFirstSavedShader() {
        ShaderListPage page = shaderPage();
        page.root().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        layOutPage(page.root(), 360, 228);
        page.showForTest(MANY, com.termux.app.chrome.scene.WallpaperMotion.photo());
        layOutPage(page.root(), 360, 228);
        View row = (View) page.tile(0).getParent();
        View scroll = page.rowScroll();
        assertTrue("the row overflows", row.getWidth() > scroll.getWidth());
        View first = page.tile(0);
        int visibleRight = first.getRight() - scroll.getScrollX();
        assertEquals("the first shader sits on the right margin", scroll.getWidth() - margin(), visibleRight);
        assertEquals("a leading offset of zero", 0, page.scrollX());
    }

    @Test
    public void shaderRowFitsWithBackToPhotoVisible() {
        int[][] phones = {{360, 780}, {411, 919}};
        for (int[] phone : phones) {
            for (float scale : new float[] {1f, 1.3f}) {
                RuntimeEnvironment.setFontScale(scale);
                ShaderListPage page = shaderPage();
                layOutPage(page.root(), phone[0], 228);
                page.showForTest(java.util.Arrays.asList("Waves", "Rain"),
                    com.termux.app.chrome.scene.WallpaperMotion.shader("Waves"));
                layOutPage(page.root(), phone[0], 228);
                assertEquals(View.VISIBLE, page.backToPhotoButton().getVisibility());
                String what = phone[0] + "dp, font " + scale;
                assertTrue(what + ": content " + page.scrollContent().getMeasuredHeight() + " page "
                        + page.root().getHeight(),
                    page.scrollContent().getMeasuredHeight() <= page.root().getHeight());
                assertTrue(what + ": Back to photo ends inside the page",
                    page.scrollContent().getTop() + page.backToPhotoButton().getBottom() <= page.root().getHeight());
                assertTrue(what + ": a thumbnail still shows", page.tile(0).getWidth() > 0);
            }
        }
    }

    @Test
    public void shaderPencilKeepsItsTouchTarget() {
        for (float scale : new float[] {1f, 1.3f}) {
            RuntimeEnvironment.setFontScale(scale);
            ShaderListPage page = shaderPage();
            layOutPage(page.root(), 360, 228);
            page.showForTest(java.util.Arrays.asList("Waves", "Rain"),
                com.termux.app.chrome.scene.WallpaperMotion.photo());
            layOutPage(page.root(), 360, 228);
            View pencil = page.tile(0).findViewById(R.id.live_scene_edit);
            View frame = page.tile(0).findViewById(R.id.live_scene_frame);
            int target = Math.round(48 * mDensity);
            assertEquals("the pencil is 48dp tall, or half the thumbnail", Math.min(target, frame.getHeight() / 2),
                pencil.getHeight(), 1);
            assertEquals("and 48dp wide, or half the thumbnail", Math.min(target, frame.getWidth() / 2),
                pencil.getWidth(), 1);
            View art = ((android.view.ViewGroup) pencil).getChildAt(0);
            assertEquals("its artwork keeps its own 28dp", Math.round(28 * mDensity), art.getLayoutParams().width);
        }
    }

    private int picked;
    private int opened;

    /** Where {@code v}'s point (x, y) is in {@code root}, px. */
    private static float[] inRoot(@NonNull View v, float x, float y, @NonNull View root) {
        float px = x;
        float py = y;
        View cur = v;
        while (cur != root) {
            View parent = (View) cur.getParent();
            px += cur.getLeft() - parent.getScrollX();
            py += cur.getTop() - parent.getScrollY();
            cur = parent;
        }
        return new float[] {px, py};
    }

    private void tapAt(@NonNull View root, float[] at) {
        long t = android.os.SystemClock.uptimeMillis();
        root.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, at[0], at[1], 0));
        root.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 20, android.view.MotionEvent.ACTION_UP, at[0], at[1], 0));
    }

    @Test
    public void compactShaderTileRoutesPreviewAndPencilTapsSeparately() {
        RuntimeEnvironment.setFontScale(1.3f);
        ShaderListPage page = new ShaderListPage(mThemed, new ShaderListPage.Listener() {
            @Override public void onPick(@NonNull String id) { picked++; }
            @Override public void onPickExample(@NonNull String slug) {}
            @Override public void onOpen(@NonNull String id) { opened++; }
            @Override public void onOpenExample(@NonNull String slug) {}
            @Override public void onNew() {}
            @Override public void onFromPhoto() {}
            @Override public void onBackToPhoto() {}
        });
        // Attached, so a tap's click (posted by the view) runs when the looper idles.
        mActivity.setContentView(page.root());
        layOutPage(page.root(), 411, 228);
        page.showForTest(java.util.Arrays.asList("Waves", "Rain"),
            com.termux.app.chrome.scene.WallpaperMotion.shader("Waves"));
        layOutPage(page.root(), 411, 228);
        View frame = page.tile(0).findViewById(R.id.live_scene_frame);
        View pencil = page.tile(0).findViewById(R.id.live_scene_edit);
        picked = 0;
        opened = 0;
        tapAt(page.root(), inRoot(frame, frame.getWidth() / 2f, frame.getHeight() / 2f, page.root()));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals("a centre tap applies", 1, picked);
        assertEquals(0, opened);
        tapAt(page.root(), inRoot(pencil, pencil.getWidth() / 2f, pencil.getHeight() / 2f, page.root()));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals("a corner tap edits", 1, opened);
        assertEquals(1, picked);
    }

    @Test
    public void firstShaderTileStartsOnTheLeadingEdge() {
        for (int dir : new int[] {View.LAYOUT_DIRECTION_LTR, View.LAYOUT_DIRECTION_RTL}) {
            ShaderListPage page = shaderPage();
            page.root().setLayoutDirection(dir);
            layOutPage(page.root(), 360, 228);
            page.showForTest(java.util.Arrays.asList("Waves", "Rain"),
                com.termux.app.chrome.scene.WallpaperMotion.photo());
            layOutPage(page.root(), 360, 228);
            View first = page.tile(0);
            View frame = first.findViewById(R.id.live_scene_frame);
            View row = (View) first.getParent();
            if (dir == View.LAYOUT_DIRECTION_LTR) {
                assertEquals("LTR: the first thumbnail is on the page's left margin", margin(),
                    first.getLeft() + frame.getLeft());
            } else {
                assertEquals("RTL: the first thumbnail is on the page's right margin",
                    row.getWidth() - margin(), first.getLeft() + frame.getRight());
            }
        }
    }

    @Test
    public void depthRowWithItsSecondLineKeepsLabelAndButtonsApart() {
        View row = LayoutInflater.from(mThemed).inflate(R.layout.shader_image_row, null, false);
        ImageRowView view = new ImageRowView(mThemed, row, action -> {});
        view.bind(ImageRowLogic.depth(true, "depth.png", true, ImageRowLogic.Run.IDLE, 0, false), "depth.png", null);
        layOut(row);
        View first = view.firstButton();
        View second = view.secondButton();
        View labelColumn = (View) view.labelView().getParent();
        assertTrue(first.getWidth() > 0 && second.getWidth() > 0);
        assertTrue("label clears the first button", labelColumn.getRight() <= first.getLeft());
        assertTrue("buttons do not overlap", first.getRight() <= second.getLeft());
        assertTrue("buttons stay in the row", second.getRight() <= row.getWidth());
        assertTrue("the label keeps some width", labelColumn.getWidth() > 0);
        assertEquals(1, view.labelView().getLineCount());
        assertTrue(view.noteView().getLineCount() <= 2);
    }

    @Test
    public void everyDepthStateLaysOutWithoutOverlap() {
        for (ImageRowLogic.Run run : ImageRowLogic.Run.values()) {
            for (String name : new String[] {null, "depth.png", ShaderStore.MADE_DEPTH_FILE}) {
                for (boolean failed : new boolean[] {false, true}) {
                    View row = LayoutInflater.from(mThemed).inflate(R.layout.shader_image_row, null, false);
                    ImageRowView view = new ImageRowView(mThemed, row, action -> {});
                    view.bind(ImageRowLogic.depth(true, name, true, run, 42, failed), name, null);
                    layOut(row);
                    assertEquals(View.VISIBLE, row.getVisibility());
                    View labelColumn = (View) view.labelView().getParent();
                    View first = view.firstButton();
                    assertTrue(labelColumn.getRight() <= first.getLeft());
                    if (view.secondButton().getVisibility() == View.VISIBLE) {
                        assertTrue(first.getRight() <= view.secondButton().getLeft());
                    }
                }
            }
        }
    }

    // --- the editor page ---

    private int pickTexture;
    private int pickDepth;
    private int sent;

    private ShaderEditorPage editor() {
        return new ShaderEditorPage(mThemed, false, new ShaderEditorPage.Actions() {
            @Override public void onApply(@NonNull ShaderEditorPage.Draft draft) {}
            @Override public void onBackToPhoto() {}
            @Override public void onAlsoPhone(boolean on) {}
            @Override public void onImport() {}
            @Override public void onPickTexture(@NonNull String id) { pickTexture++; }
            @Override public void onPickDepth(@NonNull String id) { pickDepth++; }
            @Override public void onDropFile(@NonNull String id, @NonNull String name) {}
            @Override public void onDelete(@NonNull String id) {}
            @Override public void onSendToAi(@NonNull ShaderEditorPage.Draft draft) { sent++; }
        });
    }

    private static int indexOf(@NonNull ViewGroup content, @NonNull View v) {
        View child = v;
        while (child.getParent() != content) child = (View) child.getParent();
        return content.indexOfChild(child);
    }

    @Test
    public void editorOrderIsKnobsThenPhotoAndDepthThenTheShaderLast() {
        ShaderEditorPage page = editor();
        page.show(null, null, null, false, false, null, false);
        View root = page.root();
        ViewGroup content = root.findViewById(R.id.shader_editor_content);
        int name = indexOf(content, root.findViewById(R.id.shader_name));
        int quality = indexOf(content, root.findViewById(R.id.shader_knob_quality));
        int rate = indexOf(content, root.findViewById(R.id.shader_knob_rate));
        int copy = indexOf(content, root.findViewById(R.id.shader_photo_flow_copy));
        int photo = indexOf(content, root.findViewById(R.id.shader_photo_row));
        int depth = indexOf(content, root.findViewById(R.id.shader_depth_row));
        int also = indexOf(content, root.findViewById(R.id.live_also_row));
        int heading = indexOf(content, root.findViewById(R.id.shader_code_heading));
        int code = indexOf(content, root.findViewById(R.id.shader_code));
        int paste = indexOf(content, root.findViewById(R.id.shader_paste));
        int errors = indexOf(content, root.findViewById(R.id.shader_errors));
        int heavy = indexOf(content, root.findViewById(R.id.shader_too_heavy));
        assertTrue(name < quality && quality < rate && rate < photo && photo < depth && depth < copy);
        assertTrue(copy < also && also < heading && heading < code && code < paste);
        assertTrue(paste < errors && errors < heavy);
        assertEquals(content.getChildCount() - 1, heavy);
    }

    @Test
    public void keepMovingShowsTheSavedChoiceAndGoesWhileTheRateIsStill() {
        ShaderEditorPage page = editor();
        View row = page.root().findViewById(R.id.shader_keep_moving_row);
        com.google.android.material.materialswitch.MaterialSwitch toggle =
            page.root().findViewById(R.id.shader_keep_moving_switch);
        page.show("saved", new com.termux.app.chrome.scene.ShaderStore.Meta("Sea", com.termux.app.chrome.scene.ShaderSafety.Quality.HALF, 30,
            null, null, true), "void mainImage(out vec4 c, in vec2 p) { c = vec4(1.0); }", false, false, null, true);
        assertEquals(View.VISIBLE, row.getVisibility());
        assertTrue(toggle.isChecked());
        page.root().findViewById(R.id.shader_knob_rate).findViewById(R.id.segmented_pill_default).performClick();
        assertEquals("nothing moves at Still", View.GONE, row.getVisibility());
        page.show("saved", new com.termux.app.chrome.scene.ShaderStore.Meta("Sea", com.termux.app.chrome.scene.ShaderSafety.Quality.HALF, 30,
            null, null, false), "void mainImage(out vec4 c, in vec2 p) { c = vec4(1.0); }", false, false, null, true);
        assertEquals(View.VISIBLE, row.getVisibility());
        assertFalse(toggle.isChecked());
    }

    @Test
    public void knobRowsShowOnlyWhatTheShaderReadsWithTheSavedValues() {
        ShaderEditorPage page = editor();
        View speed = page.root().findViewById(R.id.shader_knob_speed);
        View intensity = page.root().findViewById(R.id.shader_knob_intensity);
        View colors = page.root().findViewById(R.id.shader_knob_colors);
        View own = page.root().findViewById(R.id.shader_knob_param0);
        View second = page.root().findViewById(R.id.shader_knob_param1);
        com.termux.app.chrome.scene.ShaderKnobs knobs = com.termux.app.chrome.scene.ShaderKnobs.DEFAULT
            .withSpeed(1.5f).withParam("uStorm", 1.2f);
        page.show("saved", new com.termux.app.chrome.scene.ShaderStore.Meta("Storm", com.termux.app.chrome.scene.ShaderSafety.Quality.HALF, 30,
            null, null, false, knobs), "uniform float uStorm; // @param \"Lightning\" 0 1.5 0.75\n"
            + "void mainImage(out vec4 c, in vec2 p) { c = vec4(uStorm * tlIntensity * sin(iTime)); }",
            false, false, null, true);
        assertEquals(View.VISIBLE, speed.getVisibility());
        assertEquals("1.5×", ((TextView) speed.findViewById(R.id.seekbar_value)).getText().toString());
        assertEquals(View.VISIBLE, intensity.getVisibility());
        assertEquals("the text names no colour", View.GONE, colors.getVisibility());
        assertEquals(View.VISIBLE, own.getVisibility());
        assertEquals("Lightning", ((TextView) own.findViewById(android.R.id.title)).getText().toString());
        assertEquals("1.2", ((TextView) own.findViewById(R.id.seekbar_value)).getText().toString());
        assertEquals(View.GONE, second.getVisibility());

        page.root().findViewById(R.id.shader_knob_rate).findViewById(R.id.segmented_pill_default).performClick();
        assertEquals("the clock does not move at Still", View.GONE, speed.getVisibility());

        page.show("saved", new com.termux.app.chrome.scene.ShaderStore.Meta("Plain", com.termux.app.chrome.scene.ShaderSafety.Quality.HALF, 30,
            null, null, false), "void mainImage(out vec4 c, in vec2 p) { c = vec4(tlColor0, 1.0); }",
            false, false, null, true);
        assertEquals("no clock read", View.GONE, speed.getVisibility());
        assertEquals(View.GONE, intensity.getVisibility());
        assertEquals(View.VISIBLE, colors.getVisibility());
        assertEquals(mThemed.getString(R.string.shader_colors_look),
            ((TextView) colors.findViewById(R.id.shader_colors_summary)).getText().toString());
        assertEquals(View.GONE, own.getVisibility());
    }

    @Test
    public void sendToAiShowsOnlyInThePhotoFlowOnceAPhotoIsChosen() {
        ShaderEditorPage page = editor();
        View send = page.root().findViewById(R.id.shader_photo_flow_copy);
        View heading = page.root().findViewById(R.id.shader_code_heading);
        page.show(null, null, null, false, false, null, false);
        assertEquals(View.GONE, send.getVisibility());
        assertEquals(View.GONE, heading.getVisibility());
        page.setPhotoFlow(true);
        assertEquals("no photo yet: nothing to send", View.GONE, send.getVisibility());
        assertEquals(View.VISIBLE, heading.getVisibility());
        page.setTexture("photo.jpg");
        assertEquals(View.VISIBLE, send.getVisibility());
        assertEquals(mThemed.getString(R.string.photo_shader_send), ((TextView) page.root()
            .findViewById(R.id.shader_photo_flow_copy_button)).getText().toString());
        page.setTexture(null);
        assertEquals(View.GONE, send.getVisibility());
        page.setTexture("photo.jpg");
        page.show(null, null, null, false, false, null, false);
        assertEquals(View.GONE, send.getVisibility());
        assertEquals(View.GONE, heading.getVisibility());
    }

    @Test
    public void sendToAiHandsTheDraftOverAndItsNoteGoesWithTheFlow() {
        ShaderEditorPage page = editor();
        page.show(null, null, null, false, false, null, false);
        page.setPhotoFlow(true);
        page.setTexture("photo.jpg");
        page.root().findViewById(R.id.shader_photo_flow_copy_button).performClick();
        assertEquals(1, sent);
        TextView note = page.root().findViewById(R.id.shader_photo_flow_note);
        page.showSendNote(R.string.photo_shader_send_blocked);
        assertEquals(View.VISIBLE, note.getVisibility());
        assertEquals(mThemed.getString(R.string.photo_shader_send_blocked), note.getText().toString());
        page.setPhotoFlow(true);
        assertEquals(View.GONE, note.getVisibility());
        assertTrue(page.copyPrompt(false));
    }

    @Test
    public void depthShowsNothingUntilAPhotoIsChosenAndGoesWithIt() {
        ShaderEditorPage page = editor();
        page.show(null, null, null, false, false, null, false);
        View depthRoot = page.root().findViewById(R.id.shader_depth_row);
        assertEquals(View.GONE, depthRoot.getVisibility());
        page.setTexture("photo.jpg");
        assertEquals(View.VISIBLE, depthRoot.getVisibility());
        assertEquals(mThemed.getString(R.string.shader_depth_generate),
            ((TextView) page.depthRow().firstButton()).getText().toString());
        assertEquals(mThemed.getString(R.string.shader_depth_choose),
            ((TextView) page.depthRow().secondButton()).getText().toString());
        page.setTexture(null);
        assertEquals(View.GONE, depthRoot.getVisibility());
    }

    @Test
    public void choosingAPhotoLeavesFocusOnThePageNotOnATextField() {
        ShaderEditorPage page = editor();
        page.show(null, null, null, false, false, null, false);
        mActivity.setContentView(page.root());
        View name = page.root().findViewById(R.id.shader_name);
        View content = page.root().findViewById(R.id.shader_editor_content);
        name.requestFocus();
        assertTrue(name.hasFocus());
        page.photoRow().firstButton().performClick();
        assertEquals(1, pickTexture);
        assertFalse("the name field must not take focus back", name.hasFocus());
        assertFalse(page.codeBox().hasFocus());
        assertTrue("the page's content holds focus", content.hasFocus());
        page.setTexture("photo.jpg");
        assertFalse(name.hasFocus());
        assertFalse(page.codeBox().hasFocus());
        page.codeBox().requestFocus();
        page.depthRow().secondButton().performClick();
        assertEquals(1, pickDepth);
        assertFalse(page.codeBox().hasFocus());
        assertTrue(content.hasFocus());
    }
}
