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

    /** A drag that moves many gaps at once was planned from too few places: a pane stood 3.7 px off. */
    @Test
    public void aDragThatMovesManyGapsShowsEveryPaneWhereTheLayoutWould() {
        for (float height : new float[] {1718f, 1742f}) {
            Windows.Metrics room = new Windows.Metrics(height, height, 21f, 1f, 0f, 0f);
            Windows.State state = Windows.sync(WindowsTest.tiles(1), null, 1, room);
            for (int id = 2; id <= 6; id++) state = Windows.split(state, id / 2, id, false, room);
            for (Windows.Edge edge : Windows.arrange(state, room).edges) {
                Windows.Drag drag = Windows.beginDrag(state, edge, -1, room);
                PushPreview plan = PushPreview.of(drag, state, room);
                for (int i = 0; i <= 200; i++) {
                    float d = drag.minTravel() + (drag.maxTravel() - drag.minTravel()) * i / 200f;
                    assertShowsPanes(height + " at " + d, plan, Windows.arrange(drag.to(d), room), d);
                }
            }
        }
    }

    private static void assertShowsPanes(String what, PushPreview plan, Windows.Arranged laid, float d) {
        for (int i = 0; i < plan.count(); i++) {
            Windows.Placed p = WindowsTest.at(laid, plan.ids[i]);
            String pane = what + ", pane " + p.id;
            assertEquals(pane + " left", p.left, plan.leftAt(i, d), 1f);
            assertEquals(pane + " top", p.top, plan.topAt(i, d), 1f);
            assertEquals(pane + " height", p.bottom - p.top, plan.heightAt(i, d), 1f);
            assertEquals(pane + " cut at the top", p.clip.top, plan.clipTopAt(i, d), 1f);
            assertEquals(pane + " cut at the bottom", p.clip.bottom, plan.clipBottomAt(i, d), 1f);
        }
    }

    private static void assertShows(String what, PushPreview plan, Windows.Arranged laid, float d) {
        assertShowsPanes(what, plan, laid, d);
        List<Windows.Edge> edges = laid.edges;
        for (int i = 0; i < edges.size(); i++) {
            int gap = plan.gapOf(i);
            assertTrue(gap >= 0);
            Windows.Edge e = edges.get(i);
            assertEquals(what + ", gap " + i, e.middleX(), plan.middleXAt(gap, d), 1f);
            assertEquals(what + ", gap " + i, e.middleY(), plan.middleYAt(gap, d), 1f);
            float[] faces = plan.facesAt(gap, d);
            assertEquals(e.handles() * 2, faces.length);
            for (int h = 0; h < e.handles(); h++) {
                String handle = what + ", gap " + i + " handle " + h;
                float room = faces[h * 2 + 1] - faces[h * 2];
                // One of no length shows nothing, wherever it is.
                if (Math.max(room, e.handleRoom(h)) < 8f) continue;
                assertEquals(handle, e.handleRoom(h), room, 2f);
                assertEquals(handle, e.horizontal ? e.handleX(h) : e.handleY(h), (faces[h * 2] + faces[h * 2 + 1]) / 2f, 1f);
            }
        }
    }
}
