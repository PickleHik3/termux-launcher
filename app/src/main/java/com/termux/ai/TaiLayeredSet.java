package com.termux.ai;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The models one phone needs for a Layered photo, as a description: its depth model, the subject
 * model it will use and the tap-to-choose pair. Which subject model that is comes from
 * {@link TaiSubjectChoice}: ormbg until the phone is known to need U-2-Net (then ormbg is no longer
 * in the set), none where neither runs (then the set is the depth model alone). Sizes are the
 * catalogue's; nothing here touches a phone.
 *
 * <p>The set, its size and its download include the depth model, since a Layered photo needs it.
 * Deleting does not: the depth model also feeds photo shader wallpapers and has its own row, so a
 * delete removes only {@link #LAYERED_ONLY_IDS}.
 */
final class TaiLayeredSet {
    /** What a member is for. */
    enum Role { DEPTH, SUBJECT, TAP_TO_CHOOSE }

    /** One model of the set. */
    static final class Member {
        @NonNull final String modelId;
        @NonNull final Role role;
        final long sizeBytes;

        Member(@NonNull String modelId, @NonNull Role role, long sizeBytes) {
            this.modelId = modelId;
            this.role = role;
            this.sizeBytes = sizeBytes;
        }
    }

    /** Every model only the Layered photo uses; the depth model is not among them (a photo wallpaper uses it too). */
    static final Set<String> LAYERED_ONLY_IDS = Collections.unmodifiableSet(new LinkedHashSet<>(java.util.Arrays.asList(
        TaiModelCatalog.ORMBG_ID, TaiModelCatalog.U2NET_SUBJECT_ID,
        TaiModelCatalog.SAM2_TINY_ENCODER_ID, TaiModelCatalog.SAM2_TINY_DECODER_ID)));

    @NonNull final List<Member> members;
    /** The size of the whole set, shown before a download starts. */
    final long totalBytes;

    private TaiLayeredSet(@NonNull List<Member> members) {
        this.members = Collections.unmodifiableList(members);
        long total = 0L;
        for (Member member : members) total += member.sizeBytes;
        this.totalBytes = total;
    }

    /** The set of a phone whose depth model is {@code depthModelId} and whose subject outcome is {@code outcome}. */
    @NonNull
    static TaiLayeredSet of(@NonNull String depthModelId, @NonNull TaiSubjectChoice.Outcome outcome) {
        List<Member> members = new ArrayList<>();
        members.add(member(depthModelId, Role.DEPTH));
        switch (outcome) {
            case NONE:
                break;
            case U2NET:
                members.add(member(TaiModelCatalog.U2NET_SUBJECT_ID, Role.SUBJECT));
                addTapToChoose(members);
                break;
            default:
                members.add(member(TaiModelCatalog.ORMBG_ID, Role.SUBJECT));
                addTapToChoose(members);
                break;
        }
        return new TaiLayeredSet(members);
    }

    private static void addTapToChoose(@NonNull List<Member> members) {
        members.add(member(TaiModelCatalog.SAM2_TINY_ENCODER_ID, Role.TAP_TO_CHOOSE));
        members.add(member(TaiModelCatalog.SAM2_TINY_DECODER_ID, Role.TAP_TO_CHOOSE));
    }

    @NonNull
    private static Member member(@NonNull String modelId, @NonNull Role role) {
        TaiModelCatalog.CatalogEntry entry = TaiModelCatalog.get(modelId);
        return new Member(modelId, role, entry == null ? 0L : Math.max(0L, entry.sizeBytes));
    }

    boolean contains(@NonNull String modelId) {
        for (Member member : members) {
            if (member.modelId.equals(modelId)) return true;
        }
        return false;
    }

    /** The members not in {@code installedIds}, in set order. */
    @NonNull
    List<Member> missing(@NonNull Collection<String> installedIds) {
        List<Member> missing = new ArrayList<>();
        for (Member member : members) {
            if (!installedIds.contains(member.modelId)) missing.add(member);
        }
        return missing;
    }

    /** What a download of this set still has to fetch given what is installed. */
    long missingBytes(@NonNull Collection<String> installedIds) {
        long bytes = 0L;
        for (Member member : missing(installedIds)) bytes += member.sizeBytes;
        return bytes;
    }

    /**
     * The installed Layered-only models this set no longer holds (ormbg once U-2-Net is the phone's
     * model, everything but the depth model when no subject model runs): to be removed so the phone
     * keeps only what its set names. The depth model is never listed.
     */
    @NonNull
    List<String> staleIds(@NonNull Collection<String> installedIds) {
        List<String> stale = new ArrayList<>();
        for (String id : LAYERED_ONLY_IDS) {
            if (installedIds.contains(id) && !contains(id)) stale.add(id);
        }
        return stale;
    }
}
