package com.termux.app.assistant;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;

import com.github.takahirom.roborazzi.RoborazziKt;
import com.github.takahirom.roborazzi.RoborazziOptions;
import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.util.Arrays;

/** Pictures of answers with tables, quotes, headings and code (-Preports.renders). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantAnswerRenderTest {

    private static final String TABLE = "| Aspect | bash | zsh | fish |\n|---|---|---|---|\n"
        + "| POSIX compliance | Yes, the reference shell | Mostly (close to bash) | No, its own syntax |\n"
        + "| Default shell | Termux default, most Linux distros | macOS default | Nowhere by default |\n"
        + "| Config | `.bashrc` | `.zshrc`, oh-my-zsh | `config.fish` |\n\n"
        + "Switching to fish here in Termux:\n\n1. Install it:\n```bash\npkg install fish\n```\n"
        + "2. Make it the login shell:\n```bash\nchsh -s /data/data/com.termux/files/usr/bin/fish\n```\n\n"
        + "| Key | What it does |\n|---|---|\n| Tab | Completes, and shows what there is when it can't tell |\n| Up | The last command |";
    private static final String LONG = "## Where they come from\nTermux has its own prefix, `/data/data/com.termux/files/usr`.\n\n"
        + "> Packages are built for Android itself, so a program from Debian will not run here.\n\n### A quick look inside\n"
        + "```bash\ndpkg-query -W -f '${Installed-Size} ${Package}\\n' | sort -rn | head\n```\n---\n- [x] Read\n- [ ] Try\n"
        + "```python\n# Greets\nimport datetime\n\ndef greet(name=\"you\"):\n    today = datetime.date.today()\n"
        + "    print(f\"Hello, {name}! It is {today}, and this line is longer than the bubble\")\n\nfor i in range(3):\n    greet()\n```\n"
        + "```diff\n- print(\"Hello\")\n+ print(\"Hello, you\")\n```";

    private void shoot(String mode, float fontScale, String answer, String name) {
        com.termux.app.testing.ReportRenders.assumeRequested();
        RuntimeEnvironment.setQualifiers(mode);
        RuntimeEnvironment.setFontScale(fontScale);
        org.robolectric.android.controller.ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        controller.create().start().resume().visible();
        AssistantUi.Palette palette = AssistantUi.Palette.read(new View(activity));
        AssistantChatView chat = new AssistantChatView(activity, palette, new AssistantThreadAdapter.Actions() {
            @Override public void copy(@NonNull String text) { }
            @Override public void share(@NonNull View at, long messageId, @NonNull String text) { }
            @Override public void retry(long messageId) { }
        });
        chat.setBackgroundColor(palette.surface);
        activity.setContentView(chat);
        chat.adapter().submit(AssistantRows.build(Arrays.asList(
            new AssistantMessage(1, 1, AssistantMessage.ROLE_USER, "Tell me", AssistantMessage.STATE_COMPLETE, null, 1),
            new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, answer, AssistantMessage.STATE_COMPLETE, null, 2)),
            -1, new AssistantRows.Context()));
        for (int i = 0; i < 4; i++) ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS);
        RoborazziKt.captureRoboImage(activity.getWindow().getDecorView(), "build/reports/assistant-answer/" + name + ".png",
            new RoborazziOptions());
    }

    @Test public void tables() {
        shoot("w411dp-h891dp-night-xxhdpi", 1f, TABLE, "table-dark");
        shoot("w411dp-h891dp-notnight-xxhdpi", 1f, TABLE, "table-light");
        shoot("w411dp-h891dp-night-xxhdpi", 1.5f, TABLE, "table-font150");
        shoot("ar-ldrtl-w411dp-h891dp-night-xxhdpi", 1f, TABLE, "table-rtl");
    }

    @Test public void quotesHeadingsAndCode() {
        shoot("w411dp-h891dp-night-xxhdpi", 1f, LONG.substring(0, LONG.indexOf("```python")), "quote-dark");
        shoot("w411dp-h891dp-notnight-xxhdpi", 1f, TABLE.substring(0, TABLE.indexOf("\n\n")), "head-light");
        shoot("w411dp-h891dp-night-xxhdpi", 1f, LONG, "long-dark");
        shoot("w411dp-h891dp-notnight-xxhdpi", 1f, LONG, "long-light");
    }
}
