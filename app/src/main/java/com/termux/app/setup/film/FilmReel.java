package com.termux.app.setup.film;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.MarginPageTransformer;
import androidx.viewpager2.widget.ViewPager2;

import java.util.List;

/**
 * The films side by side, one in view and playing. Each runs once and the next one comes, until a
 * finger takes over; from then on the one in view stays and starts again.
 */
@SuppressLint("ViewConstructor")
public final class FilmReel extends FrameLayout {

    /** The least height a film is worth looking at in. */
    private static final int LEAST_DP = 220;
    private static final int APART_DP = 24;

    /** Hears which film is in view, and which of its sentences belongs to what it shows. */
    public interface Listener {
        void onFilm(int at, int line);
    }

    @NonNull private final List<Film> mFilms;
    @NonNull private final ViewPager2 mPager;
    @NonNull private final Listener mListener;
    private final boolean mUp;
    private boolean mPlaying;
    /** Someone turned the page by hand, or a screen reader reads it: nothing turns by itself. */
    private boolean mByHand;

    public FilmReel(@NonNull Context context, @NonNull List<Film> films, boolean up, @NonNull Listener listener) {
        super(context);
        mFilms = films;
        mUp = up;
        mListener = listener;
        AccessibilityManager reader = context.getSystemService(AccessibilityManager.class);
        mByHand = reader != null && reader.isTouchExplorationEnabled();
        mPager = new ViewPager2(context);
        float density = getResources().getDisplayMetrics().density;
        mPager.setPageTransformer(new MarginPageTransformer(Math.round(APART_DP * density)));
        mPager.setAdapter(new Films());
        mPager.getChildAt(0).setOverScrollMode(OVER_SCROLL_NEVER);
        mPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override public void onPageSelected(int at) {
                playOnly(at);
                mListener.onFilm(at, 0);
            }
            @Override public void onPageScrollStateChanged(int state) {
                if (state == ViewPager2.SCROLL_STATE_DRAGGING) mByHand = true;
            }
        });
        addView(mPager, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    public int current() {
        return mPager.getCurrentItem();
    }

    /** Goes to film {@code at}, as someone asked. */
    public void show(int at, boolean slide) {
        mByHand |= slide;
        if (at >= 0 && at < mFilms.size()) mPager.setCurrentItem(at, slide && !FilmView.isStill(getContext()));
    }

    public void play() {
        mPlaying = true;
        playOnly(current());
    }

    public void stop() {
        mPlaying = false;
        playOnly(current());
    }

    private void playOnly(int at) {
        RecyclerView pages = (RecyclerView) mPager.getChildAt(0);
        for (int i = 0; i < pages.getChildCount(); i++) {
            View page = pages.getChildAt(i);
            if (page instanceof FilmView) play((FilmView) page, pages.getChildAdapterPosition(page) == at);
        }
    }

    private void play(@NonNull FilmView film, boolean on) {
        if (on && mPlaying) film.play();
        else film.stop();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) {
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        // A pager has no height of its own to give.
        setMeasuredDimension(MeasureSpec.getSize(widthSpec),
            Math.round(LEAST_DP * getResources().getDisplayMetrics().density));
    }

    private final class Films extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            FilmView view = new FilmView(parent.getContext(), Film.OPENING, mUp);
            view.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
            return new RecyclerView.ViewHolder(view) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int at) {
            FilmView view = (FilmView) holder.itemView;
            view.show(mFilms.get(at));
            view.setWatcher(new FilmView.Watcher() {
                @Override public void onLine(int line) {
                    if (current() == holder.getBindingAdapterPosition()) mListener.onFilm(current(), line);
                }
                @Override public void onEnd() {
                    int here = holder.getBindingAdapterPosition();
                    if (mPlaying && !mByHand && current() == here && here < mFilms.size() - 1)
                        mPager.setCurrentItem(here + 1, true);
                }
            });
        }

        /** A page can be made ready long before it is in view, and come into view without another bind. */
        @Override
        public void onViewAttachedToWindow(@NonNull RecyclerView.ViewHolder holder) {
            play((FilmView) holder.itemView, holder.getBindingAdapterPosition() == current());
        }

        @Override
        public void onViewDetachedFromWindow(@NonNull RecyclerView.ViewHolder holder) {
            ((FilmView) holder.itemView).stop();
        }

        @Override
        public int getItemCount() {
            return mFilms.size();
        }
    }
}
