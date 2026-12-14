package com.blasllavero.bioqra;

import org.junit.Test;
import static org.junit.Assert.*;

public class PdfNavigationTest {
    private final PdfNavigation nav = new PdfNavigation();

    @Test public void initialFailureDoesNotExposeUnrenderedPages() {
        assertTrue(nav.begin(0));
        nav.finish(0, 3, new Exception());
        assertFalse(nav.previousEnabled());
        assertFalse(nav.nextEnabled());
        assertFalse(nav.begin(1));
    }

    @Test public void failedNextKeepsVisiblePageAndAllowsRetry() {
        assertTrue(nav.begin(0));
        nav.finish(0, 3, null);
        assertFalse(nav.previousEnabled());
        assertTrue(nav.nextEnabled());
        assertTrue(nav.begin(1));
        nav.finish(1, 3, null);
        assertTrue(nav.begin(2));
        assertFalse(nav.previousEnabled());
        assertFalse(nav.nextEnabled());
        assertFalse(nav.begin(0));
        nav.finish(2, 0, new Exception());
        assertEquals(1, nav.current());
        assertTrue(nav.previousEnabled());
        assertTrue(nav.nextEnabled());
        assertTrue(nav.begin(2));
        nav.finish(2, 3, null);
        assertFalse(nav.nextEnabled());
        assertFalse(nav.begin(3));
        assertTrue(nav.begin(1));
        nav.finish(1, 0, new Exception("Unavailable"));
        assertEquals(2, nav.current());
        assertTrue(nav.previousEnabled());
        assertFalse(nav.nextEnabled());
    }

    @Test public void singlePageHasNoNavigation() {
        assertTrue(nav.begin(0));
        nav.finish(0, 1, null);
        assertFalse(nav.previousEnabled());
        assertFalse(nav.nextEnabled());
        assertFalse(nav.begin(-1));
        assertFalse(nav.begin(1));
    }
}
