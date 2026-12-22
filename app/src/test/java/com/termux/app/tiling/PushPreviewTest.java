package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

/** What a gap drag shows on each move is what the layout would say there, though nothing is laid out. */
public class PushPreviewTest {

    private static final Windows.Metrics PHONE = new Windows.Metrics(400f, 800f, 8f, 1f, 0f, 0f);

    @Test
    public void everyMoveShowsThePanesAndHandlesWhereTheLayoutWouldPutThem() {
        Windows.State state = WindowsTest.gridOverOne();
        for (Windows.Metrics room : new Windows.Metrics[] {PHONE, PHONE.withFits(true)}) {
            for (long[] gap : new long[][] {{2, 4}, {4, 5}, {1, 2}}) {
                for (int way : new int[] {1, -1}) {
                    Windows.Drag drag = Windows.beginDrag(state, Windows.edgeBetween(state, gap[0], gap[1], room), way, room);
                    PushPreview plan = PushPreview.of(drag, state, room);
                    for (int i = 0; i <= 200; i++) {
                        float d = drag.minTravel() + (drag.maxTravel() - drag.minTravel()) * i / 200f;
                        assertShows(gap[0] + "|" + gap[1] + " at " + d, plan, Windows.arrange(drag.to(d), room), d);
                    }
                }
            }
        }
    }

    private static void assertShows(String what, PushPreview plan, Windows.Arranged laid, float d) {
        for (int i = 0; i < plan.count(); i++) {
            Windows.Placed p = WindowsTest.at(laid, plan.ids[i]);
            String pane = what + ", pane " + p.id;
            assertEquals(pane + " left", p.left, plan.leftAt(i, d), 1f);
            assertEquals(pane + " top", p.top, plan.topAt(i, d), 1f);
            assertEquals(pane + " height", p.bottom - p.top, plan.heightAt(i, d), 1f);
            assertEquals(pane + " cut at the top", p.clip.top, plan.clipTopAt(i, d), 1f);
            assertEquals(pane + " cut at the bottom", p.clip.bottom, plan.clipBottomAt(i, d), 1f);
        }
        List<Windows.Edge> edges = laid.edges;
        for (int i = 0; i < edges.size(); i++) {
            int gap = plan.gapOf(i);
            assertTrue(gap >= 0);
            assertEquals(what + ", handle " + i, edges.get(i).handleX(), plan.handleXAt(gap, d), 1f);
            assertEquals(what + ", handle " + i, edges.get(i).handleY(), plan.handleYAt(gap, d), 1f);
        }
    }
}
