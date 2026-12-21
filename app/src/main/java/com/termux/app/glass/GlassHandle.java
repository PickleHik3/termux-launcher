package com.termux.app.glass;

import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.window.WindowLayer;

import java.util.Collections;

/**
 * A surface's place in the Glass service, handed out by {@link GlassService#join} (ADR 0063): the
 * surface names its view and its wearer's seat ({@link GlassSeat}), and the service decides its element, its layer, its place
 * in the budget and the kind it is granted. The surface keeps the handle while it is attached and
 * lets it go with {@link #release}.
 *
 * <p>A frame follower is registered as it joins. A glass that asks for a kind as it is dressed
 * (the chrome's) joins with nothing registered and says what it wants with {@link #want}, as often
 * as it is dressed again.</p>
 */
public final class GlassHandle {

    @NonNull private final GlassService mService;
    @NonNull private final String mElement;
    @NonNull private final View mView;
    /** Where it sits; null for a place still named by its caller ({@link GlassService#named}). */
    @Nullable private final GlassSeat mSeat;
    /**
     * A named place's layer and budget place, as its caller last said; a seat's are the service's
     * (its layer the one given at join, if any).
     */
    @NonNull private WindowLayer mLayer;
    /** A seated place joined at a layer of its own stands there, not in its view's host. */
    private final boolean mLayerGiven;
    private int mPriority;
    @Nullable private GlassRegistry.Routing mRouting;
    /** Whether it registers through {@link #want} (declared under its element) or as it joined. */
    private final boolean mDeclares;
    private boolean mReleased;

    GlassHandle(@NonNull GlassService service, @NonNull String element, @NonNull View view,
                @Nullable GlassSeat seat, @NonNull WindowLayer layer, int priority, boolean declares,
                boolean layerGiven) {
        mDeclares = declares;
        mLayerGiven = layerGiven;
        mService = service;
        mElement = element;
        mView = view;
        mSeat = seat;
        mLayer = layer;
        mPriority = priority;
    }

    /** The kind granted now; Wallpaper while nothing is registered, and once released. */
    @NonNull
    public GlassKind kind() {
        GlassKind granted = granted();
        return granted != null ? granted : GlassKind.WALLPAPER;
    }

    /** The kind granted now; null while nothing is registered, and once released. */
    @Nullable
    public GlassKind granted() {
        return mReleased ? null : mService.grantedTo(mElement, mView);
    }

    /**
     * Asks for {@code wants} in the layer it was joined at, else the one its view stands in now,
     * {@code redress} told of each move; null registers nothing, and lets go of what was. Asking again as the glass is dressed again
     * keeps the entry (and the kind it first asked for) and takes the new redress.
     */
    public void want(@Nullable GlassKind wants, @Nullable GlassService.Redress redress) {
        if (mReleased) return;
        if (wants == null) {
            mService.undeclare(mElement);
            return;
        }
        mService.declare(mElement, Collections.singletonList(entry(wants, redress)), false);
    }

    /**
     * Its entry asking for {@code wants}, for an owner that declares a whole set at once (the pages,
     * whose slabs live while their page is registered): the same layer and budget place as
     * {@link #want}.
     */
    @NonNull
    public GlassEntry entry(@NonNull GlassKind wants, @Nullable GlassService.Redress redress) {
        WindowLayer layer = mSeat != null && !mLayerGiven ? GlassService.layerOf(mView, mSeat)
            : mLayer;
        int priority = mSeat != null ? mSeat.priority : mPriority;
        return new GlassEntry(mElement, mView, wants, priority, layer, null, redress);
    }

    /** A named place's layer and budget place, read at the next {@link #want}. */
    public void place(@NonNull WindowLayer layer, int priority) {
        mLayer = layer;
        mPriority = priority;
    }

    /**
     * The Live recorder's picture of what is beneath, at {@code radiusPx}, when granted Live; asked
     * on any other grant it lets go of one kept from a Live grant lost, and answers null.
     */
    @Nullable
    public <P> P livePicture(float radiusPx, @NonNull Class<P> type) {
        return mReleased ? null : mService.livePicture(mElement, radiusPx, type);
    }

    /** The route its grant draws by; null with nothing registered. */
    @Nullable
    public GlassRoute route() {
        return mReleased ? null : mService.route(mElement);
    }

    /** It stands at rest over {@code windowRect} and covers what is wholly beneath ({@link GlassCover}). */
    public void cover(@NonNull Rect windowRect) {
        if (!mReleased) mService.cover(mElement, windowRect);
    }

    /** It no longer covers anything; a cover another place holds stays. */
    public void uncover() {
        if (!mReleased) mService.uncover(mElement);
    }

    /** Its route at rest, null for none; told the service only when it changed. */
    public void routing(@Nullable GlassRegistry.Routing routing) {
        if (mReleased || java.util.Objects.equals(routing, mRouting)) return;
        mRouting = routing;
        mService.setRoutes(routesOwner(), routing == null ? Collections.emptyMap()
            : Collections.singletonMap(mElement, routing));
    }

    /** Its route at rest as last told; null for none. */
    @Nullable
    public GlassRegistry.Routing routing() {
        return mRouting;
    }

    /** Leaves the service: its entry, its picture, its cover and its route. Safe to call twice. */
    public void release() {
        if (mReleased) return;
        routing(null);
        mReleased = true;
        // A declared place lets go of only what it declared: refused as a twin of an entry another
        // view registered, it holds nothing. Two named places on one name share one declaration,
        // so either one's release takes the other's entry (as before handles); only window glass
        // is named, by its pane, and a pane has one glass.
        if (mDeclares) mService.undeclare(mElement);
        else mService.unregister(mElement);
    }

    @NonNull
    private String routesOwner() {
        return "routes:" + mElement;
    }

    /** The registry's key for this surface, for the service's own tests. */
    @NonNull
    String element() {
        return mElement;
    }
}
