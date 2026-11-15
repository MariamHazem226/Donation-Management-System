package com.givinghands.givinghands.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Focused tests for DR-04 / C-07 (MR-05): cleanText keeps legitimate characters. */
class ValidationUtilTest {

    // F-15
    @Test
    void keepsParenthesesAmpersandPercentAndPlus() {
        String title = "Plant 10,000 Trees (Phase 2) & Beyond: 50% + more";
        assertEquals(title, ValidationUtil.cleanText(title));
    }

    // F-16
    @Test
    void keepsApostropheInNames() {
        assertEquals("Sara O'Connor", ValidationUtil.cleanText("Sara O'Connor"));
    }

    // F-17
    @Test
    void trimsAndBlankStaysBlank() {
        assertEquals("Hello", ValidationUtil.cleanText("  Hello  "));
        assertEquals("", ValidationUtil.cleanText("   "));
        assertNull(ValidationUtil.cleanText(null));
    }

    @Test
    void removesHtmlTagsButNotComparisons() {
        assertEquals("Hello alert(1)", ValidationUtil.cleanText("Hello <script>alert(1)</script>"));
        assertEquals("5 < 6 and 7 > 3", ValidationUtil.cleanText("5 < 6 and 7 > 3"));
    }
}
