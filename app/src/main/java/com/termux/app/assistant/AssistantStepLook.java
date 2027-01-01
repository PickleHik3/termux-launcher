package com.termux.app.assistant;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.assistant.agent.Risk;

/**
 * How a step stands in the chat: its colour says what it does to what the user has, and its icon says the
 * same without the colour. No words do; {@link #says} is for who hears the page.
 */
final class AssistantStepLook {
    @ColorInt final int fill, ink;
    @DrawableRes final int icon;
    /** 0 for a step nobody needs to be told about. */
    @StringRes final int says;

    private AssistantStepLook(int fill, int ink, int icon, int says) {
        this.fill = fill;
        this.ink = ink;
        this.icon = icon;
        this.says = says;
    }

    @NonNull
    static AssistantStepLook of(@NonNull AssistantJob.Step step, @NonNull AssistantUi.Palette p) {
        Risk risk = step.risk != null ? step.risk : step.kind == AssistantJob.Kind.LOOK ? Risk.READ : null;
        // These say by their own icon what kind of thing was touched.
        boolean own = step.kind == AssistantJob.Kind.SETTING || step.isAbroad() || step.kind == AssistantJob.Kind.AGENT;
        if (risk == null) return new AssistantStepLook(p.stepLook, p.onSurfaceVariant, icon(step.kind), 0);
        switch (risk) {
            case READ:
                return new AssistantStepLook(p.stepLook, p.onSurfaceVariant, own ? icon(step.kind) : R.drawable.ic_ms_visibility, 0);
            case CHANGE:
                return new AssistantStepLook(p.stepLook, p.onSurfaceVariant, own ? icon(step.kind)
                    : step.file() != null && step.edits() ? R.drawable.ic_ms_edit : R.drawable.ic_assistant_add, 0);
            case OVERWRITE:
                return new AssistantStepLook(p.stepOwn, p.stepOwnInk, own ? icon(step.kind) : R.drawable.ic_ms_edit, R.string.assistant_step_own);
            case ALWAYS:
                return new AssistantStepLook(p.stepOwn, p.stepOwnInk, icon(step.kind), R.string.assistant_step_own);
            default:
                return new AssistantStepLook(p.stepLose, p.stepLoseInk, R.drawable.ic_assistant_error, R.string.assistant_step_lose);
        }
    }

    /** What kind of step it is, where nobody said what it does. */
    @DrawableRes
    private static int icon(@NonNull AssistantJob.Kind kind) {
        switch (kind) {
            case PLAN: return R.drawable.ic_ms_checklist;
            case CHOICE: return R.drawable.ic_ms_help;
            case FILE: return R.drawable.ic_ms_description;
            case SETTING: return R.drawable.ic_ms_tune;
            case LOOK: return R.drawable.ic_ms_search;
            case SIGHT: return R.drawable.ic_ms_visibility;
            case PHONE: return R.drawable.ic_ms_touch_app;
            case WEB: return R.drawable.ic_ms_public;
            case AGENT: return R.drawable.ic_ms_smart_toy;
            default: return R.drawable.ic_ms_terminal;
        }
    }
}
