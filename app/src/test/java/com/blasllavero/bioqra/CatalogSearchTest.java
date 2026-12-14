package com.blasllavero.bioqra;

import org.junit.Test;
import static org.junit.Assert.*;

public class CatalogSearchTest {
    @Test public void copiedPhraseMatchesAcrossLineBreaksAndNonbreakingSpaces() {
        String title = CatalogSearch.key("Mapa\u00a0del\n port de Paper");
        assertTrue(title.contains(CatalogSearch.key("  DEL\t  PORT\u202f")));
    }

    @Test public void combiningAccentMatchesPrecomposedText() {
        assertEquals(CatalogSearch.key("CAFÉ Blau"), CatalogSearch.key("Cafe\u0301 blau"));
    }

    @Test public void punctuationAndWordOrderRemainLiteral() {
        String title = CatalogSearch.key("Map [A] + Ink");
        assertTrue(title.contains(CatalogSearch.key("[a] +")));
        assertFalse(title.contains(CatalogSearch.key("Ink Map")));
        assertFalse(title.contains(CatalogSearch.key(".*")));
    }

    @Test public void blankQueryMatchesAnyTitle() {
        assertEquals("", CatalogSearch.key("\t \u00a0\n"));
    }
}
