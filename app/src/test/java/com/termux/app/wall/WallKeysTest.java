package com.termux.app.wall;

import static org.junit.Assert.assertEquals;

import com.termux.app.page.PageKind;
import com.termux.app.page.UseAs;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The wall keys follow the arranged page list: a kind's key is there iff the list has its page. */
public class WallKeysTest {

    private static final PageKind H = PageKind.HOME;
    private static final PageKind T = PageKind.TERMINAL;
    private static final PageKind D = PageKind.DISPLAY;
    private static final String SHIPPED = TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS;

    private static WallPages of(PageKind... kinds) {
        List<WallPages.Page> all = new ArrayList<>();
        for (int i = 0; i < kinds.length; i++) all.add(new WallPages.Page(i + 1, kinds[i], null, null));
        return new WallPages(all, Collections.<Integer>emptyList(),
            Collections.<WallPages.Page>emptyList(), 1, kinds.length + 1, false);
    }

    @Test
    public void kindsFollowTheListInOrderOfFirstPage() {
        assertEquals(Arrays.asList(PageKind.HOME, PageKind.TERMINAL, PageKind.DISPLAY),
            WallKeys.kinds(of(H, T, D, H, T), UseAs.HOME));
        assertEquals(Arrays.asList(PageKind.DISPLAY, PageKind.TERMINAL),
            WallKeys.kinds(of(D, T), UseAs.HOME));
    }

    @Test
    public void underTerminalOnlyThereIsNoHomeKind() {
        assertEquals(Arrays.asList(PageKind.TERMINAL, PageKind.DISPLAY),
            WallKeys.kinds(of(H, T, D), UseAs.TERMINAL));
    }

}
