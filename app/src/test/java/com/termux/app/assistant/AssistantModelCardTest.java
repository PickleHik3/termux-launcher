package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.app.assistant.link.AgentModel;
import com.termux.app.assistant.link.CodingAgent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** The model card with a service of hundreds of models: it makes the rows it shows; and one list of all that can answer. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantModelCardTest {
    private static final int IN_USE = 60;

    private static AssistantModelMenu.Online online(List<String> all) {
        return new AssistantModelMenu.Online(true, "model-" + IN_USE, Collections.emptyList(), all);
    }

    private Activity activity;
    private FrameLayout page;
    private final Host host = new Host();

    private AssistantModelMenu menu() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_Light);
        page = new FrameLayout(activity);
        activity.setContentView(page);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        return new AssistantModelMenu(new AssistantPopupCard(page, null), host, host);
    }

    private static List<String> hundreds() {
        List<String> all = new ArrayList<>();
        for (int i = 0; i < 500; i++) all.add("model-" + i);
        return all;
    }

    @Test
    public void ofHundredsOnlyTheRowsThatShowAreMade() {
        AssistantModelMenu menu = menu();
        open(menu, activity, page, online(null));
        RecyclerView list = settled(menu);
        // What stands over the models, the one in use, the phone's two, and that the rest is being fetched.
        assertEquals(5, list.getAdapter().getItemCount());
        assertTrue("the one in use is the first", row(list, 1).isSelected());

        menu.onOnline(online(hundreds()));
        // At once, for it is measured to find its place: all of them are never made.
        assertTrue(list.getChildCount() + " rows made", list.getChildCount() < 30);
        settled(menu);
        assertEquals(3 + 500, list.getAdapter().getItemCount());
        assertTrue(row(list, 1).isSelected() && shows(list, 1));

        // Asked again, the list stays where the user took it.
        list.scrollToPosition(300);
        settled(menu);
        menu.onOnline(online(hundreds()));
        settled(menu);
        assertTrue(shows(list, 300));
    }

    private static void open(AssistantModelMenu menu, Activity activity, View page, AssistantModelMenu.Online online) {
        AssistantModelStatus.Entry remote = new AssistantModelStatus.Entry("remote/model-" + IN_USE,
            new AssistantModelStatus.State(AssistantModelStatus.Kind.REMOTE_READY, -1));
        AssistantModelStatus.State away = new AssistantModelStatus.State(AssistantModelStatus.Kind.NOT_DOWNLOADED, -1);
        menu.show(activity, AssistantPopupCard.Anchor.of(page), new AssistantModelStatus.Snapshot(remote,
            new AssistantModelStatus.Entry(AssistantModelStatus.MODEL_E2B, away),
            new AssistantModelStatus.Entry(AssistantModelStatus.MODEL_E4B, away)), online, AssistantModelMenu.Agents.NONE, null, null, AssistantUi.Palette.read(page));
    }

    private static AgentModel model(String id, String name, String... efforts) {
        return new AgentModel(id, name, Arrays.asList(efforts));
    }

    private static AssistantModelMenu.Agents agents(AgentPick chosen, CodingAgent... signedOut) {
        Map<CodingAgent, List<AgentModel>> models = new HashMap<>();
        models.put(CodingAgent.CLAUDE, Arrays.asList(model("opus", "Opus", "low", "ultra"), model("haiku", "Haiku")));
        models.put(CodingAgent.CODEX, Arrays.asList(model("gpt", "GPT", "low", "high")));
        return new AssistantModelMenu.Agents(Arrays.asList(CodingAgent.CLAUDE, CodingAgent.CODEX), chosen, new HashSet<>(Arrays.asList(signedOut)), models);
    }

    @Test
    public void eachModelOfAnAgentHasARowAndOnlyOneOfAllIsChosen() {
        AssistantModelMenu menu = menu();
        open(menu, activity, page, online(Arrays.asList("model-" + IN_USE)));
        assertEquals("[model-60*, Gemma]", said(settled(menu)));
        menu.onAgents(agents(null));
        assertEquals("[model-60*, Opus, Haiku, GPT, Gemma]", said(settled(menu)));
        assertEquals("[Online, Claude Code, Claude Code, Codex, Local]", from(settled(menu)));
        row(settled(menu), 3).performClick();
        assertEquals(new AgentPick(CodingAgent.CLAUDE, "haiku", null), host.agent);

        open(menu, activity, page, online(Arrays.asList("model-" + IN_USE)));
        menu.onAgents(agents(new AgentPick(CodingAgent.CODEX, "gpt", "low")));
        assertEquals("[GPT*, Opus, Haiku, Gemma, model-60]", said(settled(menu)));
        row(settled(menu), 2).performClick();
        assertEquals("told as hard, for it knows that word", new AgentPick(CodingAgent.CLAUDE, "opus", "low"), host.agent);
    }

    @Test
    public void oneThatIsNotInstalledCanBeInstalledFromTheList() {
        AssistantModelMenu menu = menu();
        open(menu, activity, page, online(Arrays.asList("model-" + IN_USE)));
        AssistantModelMenu.Agents none = new AssistantModelMenu.Agents(Collections.emptyList(), null, Collections.emptySet(), Collections.emptyMap());
        menu.onAgents(none.andStore(Collections.singletonList(CodingAgent.CODEX), null));
        RecyclerView list = settled(menu);
        assertEquals("[model-60*, Codex, Gemma]", said(list));
        assertTrue(words(list, 2), words(list, 2).contains("Not installed, "));
        row(list, 2).performClick();
        assertEquals(CodingAgent.CODEX, host.installs);
        assertTrue("it says how that goes", menu.isShowing());

        none = new AssistantModelMenu.Agents(Collections.emptyList(), null, Collections.emptySet(), Collections.emptyMap());
        menu.onAgents(none.andStore(Collections.singletonList(CodingAgent.CODEX), CodingAgent.CODEX));
        assertTrue(words(settled(menu), 2), words(list, 2).contains("Installing"));
        row(settled(menu), 2).performClick();
        assertEquals(null, host.installs);
    }

    @Test
    public void theOnesUsedLastComeFirst() {
        AssistantModelMenu menu = menu();
        host.used.addAll(Arrays.asList(UsedModels.online("model-7"), UsedModels.of(CodingAgent.CODEX, "gpt"), UsedModels.online("gone")));
        open(menu, activity, page, online(Arrays.asList("model-7", "model-" + IN_USE)));
        menu.onAgents(agents(null));
        assertEquals("[model-60*, Model 7, GPT, Opus, Haiku, Gemma]", said(settled(menu)));
    }

    @Test
    public void anAgentThatCannotAnswerYetHasOneRow() {
        AssistantModelMenu menu = menu();
        open(menu, activity, page, online(Arrays.asList("model-" + IN_USE)));
        menu.onAgents(agents(null, CodingAgent.CLAUDE));
        RecyclerView list = settled(menu);
        assertEquals("[model-60*, Claude Code, GPT, Gemma]", said(list));
        assertEquals("Not signed in", second(list, 2));
        assertEquals("", second(list, 3));
        // Chosen before it could say its models; and one it does not list any more.
        Map<CodingAgent, List<AgentModel>> none = new HashMap<>();
        List<CodingAgent> one = Collections.singletonList(CodingAgent.CLAUDE);
        menu.onAgents(new AssistantModelMenu.Agents(one, new AgentPick(CodingAgent.CLAUDE, null, null), Collections.emptySet(), none));
        assertEquals("[Claude Code*, Gemma, model-60]", said(settled(menu)));
        assertEquals("", second(settled(menu), 1));
        none.put(CodingAgent.CLAUDE, Arrays.asList(model("opus", "Opus")));
        menu.onAgents(new AssistantModelMenu.Agents(one, new AgentPick(CodingAgent.CLAUDE, "old-one", null), Collections.emptySet(), new HashMap<>(none)));
        assertEquals("[Old One*, Opus, Gemma, model-60]", said(settled(menu)));
    }

    @Test
    public void howHardToThinkIsAskedOfTheModelInUseOnly() {
        AssistantModelMenu menu = menu();
        open(menu, activity, page, online(Arrays.asList("model-" + IN_USE)));
        assertEquals("[Default*, Low, Medium, High]", levels(settled(menu)));
        menu.onAgents(agents(new AgentPick(CodingAgent.CLAUDE, "opus", "ultra")));
        assertEquals("[Default, Low, Ultra*]", levels(settled(menu)));
        think(settled(menu), 1);
        assertEquals("low", host.thinks);
        think(settled(menu), 0);
        assertEquals(null, host.thinks);
        menu.onAgents(agents(new AgentPick(CodingAgent.CLAUDE, "haiku", null)));
        assertEquals("one that has no choice", "[]", levels(settled(menu)));
    }

    @Test
    public void theSearchLeavesWhatHasAllTheWords() {
        AssistantModelMenu menu = menu();
        open(menu, activity, page, online(hundreds()));
        menu.onAgents(agents(null));
        android.widget.EditText field = find(menu.listForTest().getRootView(), android.widget.EditText.class);
        field.setText("claude OP");
        assertEquals("by where it comes from too", "[Opus]", said(settled(menu)));
        field.setText("model-49");
        assertEquals("the head is gone while one looks", 11, settled(menu).getAdapter().getItemCount());
        field.setText("nothing like it");
        assertEquals("[No models]", said(settled(menu)));
        field.setText("");
        assertEquals("Model 60", name(row(settled(menu), 1)));
    }

    @Test
    public void thePhonesTwoAloneNeedNoSearch() {
        AssistantModelMenu menu = menu();
        open(menu, activity, page, new AssistantModelMenu.Online(false, "", Collections.emptyList(), null));
        assertEquals("[Gemma, Set up an online model]", said(settled(menu)));
        assertEquals(null, find(menu.listForTest().getRootView(), android.widget.EditText.class));
        assertEquals("nor is there anything to tell how hard to think", "[]", levels(settled(menu)));
    }

    private static <V extends View> V find(View in, Class<V> what) {
        if (what.isInstance(in)) return what.cast(in);
        if (in instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) in).getChildCount(); i++) {
            V found = find(((android.view.ViewGroup) in).getChildAt(i), what);
            if (found != null) return found;
        }
        return null;
    }

    /** The slider's steps, a star at the one it stands on; none while it is not there. */
    private static String levels(RecyclerView list) {
        AssistantStepSlider slider = find(row(list, 0), AssistantStepSlider.class);
        List<String> out = new ArrayList<>();
        if (slider == null || ((View) slider.getParent()).getVisibility() != View.VISIBLE) return out.toString();
        for (int i = 0; i <= slider.getMax(); i++) out.add(slider.stepForTest(i) + (i == slider.getProgress() ? "*" : ""));
        return out.toString();
    }

    /** As a finger sets it: what is kept is where that let go. */
    private void think(RecyclerView list, int step) {
        AssistantStepSlider slider = find(row(list, 0), AssistantStepSlider.class);
        host.thinks = "untold";
        int side = slider.getPaddingLeft(), way = slider.getWidth() - 2 * side, y = slider.getHeight() / 2;
        float to = side + way * (float) step / slider.getMax();
        long now = android.os.SystemClock.uptimeMillis();
        slider.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, side + way, y, 0));
        for (int i = 1; i <= 10; i++) {
            slider.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now + 10 * i, android.view.MotionEvent.ACTION_MOVE,
                side + way + (to - side - way) * i / 10f, y, 0));
        }
        assertEquals("nothing is told on the way", "untold", host.thinks);
        slider.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now + 110, android.view.MotionEvent.ACTION_UP, to, y, 0));
    }

    /** What TalkBack hears of where each row's model comes from; the phone's own as one. */
    private static String from(RecyclerView list) {
        List<String> out = new ArrayList<>();
        for (int i = 1; i < list.getAdapter().getItemCount(); i++) {
            CharSequence says = null;
            android.view.ViewGroup row = (android.view.ViewGroup) row(list, i);
            for (android.view.ViewGroup at = row; at != null; ) {
                View last = at.getChildAt(at.getChildCount() - 1);
                if (last instanceof android.widget.ImageView) says = last.getContentDescription();
                at = last instanceof android.view.ViewGroup ? (android.view.ViewGroup) last : null;
            }
            String is = says == null ? name(row) : says.toString();
            if (!is.equals("Local") || !out.contains(is)) out.add(is);
        }
        return out.toString();
    }

    /** The rows' names, the chosen one with a star, and the phone's own as one. */
    private static String said(RecyclerView list) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < list.getAdapter().getItemCount(); i++) {
            View row = row(list, i);
            if (find(row, android.widget.ImageButton.class) != null) continue;
            String name = name(row).toLowerCase(java.util.Locale.ROOT);
            if (name.contains("gemma")) {
                if (!out.contains("Gemma")) out.add("Gemma");
            } else {
                out.add(name(row).replace("Model 60", "model-60") + (row.isSelected() ? "*" : ""));
            }
        }
        return out.toString();
    }

    /** The row at {@code at}, once the list was taken there. */
    private static View row(RecyclerView list, int at) {
        list.scrollToPosition(at);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50));
        return list.findViewHolderForAdapterPosition(at).itemView;
    }

    private static String second(RecyclerView list, int row) {
        return words(list, row).contains("Not signed in") ? "Not signed in" : "";
    }

    private static String words(RecyclerView list, int row) {
        StringBuilder out = new StringBuilder();
        collect(row(list, row), out);
        return out.toString();
    }

    private static void collect(View view, StringBuilder out) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof android.widget.TextView) out.append(((android.widget.TextView) view).getText()).append('\n');
        if (view instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) view).getChildCount(); i++) collect(((android.view.ViewGroup) view).getChildAt(i), out);
    }

    private static String name(View row) {
        while (!(row instanceof android.widget.TextView)) {
            android.view.ViewGroup in = (android.view.ViewGroup) row;
            // A heading's line stands before its name.
            row = in.getChildAt(in.getChildAt(0) instanceof android.view.ViewGroup || in.getChildAt(0) instanceof android.widget.TextView ? 0 : 1);
        }
        return ((android.widget.TextView) row).getText().toString();
    }

    private static boolean shows(RecyclerView list, int row) {
        LinearLayoutManager lines = (LinearLayoutManager) list.getLayoutManager();
        return lines.findFirstVisibleItemPosition() <= row && row <= lines.findLastVisibleItemPosition();
    }

    /** After the window's own layout passes. */
    private static RecyclerView settled(AssistantModelMenu menu) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200));
        RecyclerView list = menu.listForTest();
        assertTrue(list.getHeight() > 0);
        return list;
    }

    private static final class Host implements AssistantModelMenu.Host, AssistantModelMenu.Installs {
        @NonNull @Override public Map<String, AssistantModelPresenter.Failure> failures() { return new HashMap<>(); }
        @Override public void choose(@NonNull String modelId) { }
        @Override public void chooseOnline(@NonNull String id) { }
        AgentPick agent;
        final List<String> used = new ArrayList<>();
        String thinks;
        @Override public void chooseAgent(@NonNull AgentPick pick) { agent = pick; }
        @NonNull @Override public List<String> used() { return used; }
        @Override public String thinking() { return thinks; }
        @Override public void setThinking(String level) { thinks = level; }
        @Override public void searches(boolean focused) { }
        @Override public boolean onKeyboard(float rawX, float rawY) { return false; }
        @Override public void download(@NonNull String modelId) { }
        @Override public void cancelDownload(@NonNull String modelId) { }
        @Override public void loadAgain(@NonNull String modelId) { }
        @Override public void freeUpSpace() { }
        @Override public void openService() { }
        @Override public void openAiSettings() { }
        CodingAgent installs;
        @Override public void install(@NonNull CodingAgent agent) { installs = agent; }
        @Override public void stopInstall(@NonNull CodingAgent agent) { installs = null; }
    }
}
