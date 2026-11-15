package com.givinghands.givinghands.util;

public class ValidationUtil {

    private static final java.util.regex.Pattern HTML_TAG =
            java.util.regex.Pattern.compile("</?[A-Za-z][^>]*>");
    private static final java.util.regex.Pattern CONTROL_CHARS =
            java.util.regex.Pattern.compile("[\\p{Cntrl}&&[^\\r\\n\\t]]");

    // Validate email format
    public static boolean isValidEmail(String email) {
        if (email == null || email.isBlank()) return false;
        return email.matches("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    }

    // Validate password length
    public static boolean isValidPassword(String password) {
        return password != null && password.length() >= 6;
    }

    /**
     * Cleans free text on input without changing legitimate characters:
     * removes HTML tags and control characters, then trims. Safe display is done
     * by encoding at output (escapeHtml in the frontend), not by deleting characters.
     */
    public static String cleanText(String input) {
        if (input == null) return null;
        String text = HTML_TAG.matcher(input).replaceAll("");
        text = CONTROL_CHARS.matcher(text).replaceAll("");
        return text.trim();
    }

    /**
     * @deprecated deletes legitimate characters such as ' & ( ) (finding C-07).
     * Use {@link #cleanText(String)} on input and encode on output.
     */
    @Deprecated
    // Sanitize string - remove dangerous characters
    public static String sanitize(String input) {
        if (input == null) return null;
        return input
            .replaceAll("<[^>]*>", "")        // Remove HTML tags
            .replaceAll("[<>\"'%;()&+]", "")  // Remove special chars
            .trim();
    }

    // Validate that string is not empty
    public static boolean notEmpty(String value) {
        return value != null && !value.isBlank();
    }
}