package com.studyflow.service;

/**
 * Sanitizes user-supplied upload filenames (path traversal / header injection)
 * and validates that the file extension matches the declared content type, so
 * a spoofed upload like "paper.pdf.exe" (declared application/pdf) or
 * "x.svg" (declared image/png) is rejected.
 */
public final class FileNames {
    private FileNames() {}
    public static String sanitize(String name, String fallback) {
        if (name == null || name.isBlank()) return fallback;
        String base = name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        base = base.replaceAll("[\"\\r\\n]", "").trim();
        if (base.isBlank() || base.equals(".") || base.equals("..")) return fallback;
        return base.length() > 150 ? base.substring(base.length() - 150) : base;
    }

    private static final java.util.Map<String, java.util.Set<String>> EXTENSIONS_BY_TYPE = java.util.Map.of(
            "application/pdf", java.util.Set.of(".pdf"),
            "image/png", java.util.Set.of(".png"),
            "image/jpeg", java.util.Set.of(".jpg", ".jpeg"),
            "image/webp", java.util.Set.of(".webp"));

    /** Throws BadRequest if the filename extension does not match the content type. */
    public static void requireExtensionMatchesType(String filename, String contentType) {
        java.util.Set<String> allowed = EXTENSIONS_BY_TYPE.get(
                contentType == null ? "" : contentType.toLowerCase());
        String base = sanitize(filename, "");
        int dot = base.lastIndexOf('.');
        String ext = dot < 0 ? "" : base.substring(dot).toLowerCase();
        if (allowed == null || !allowed.contains(ext)) {
            throw new com.studyflow.exception.ApiExceptions.BadRequest(
                    "Only PDF, PNG, JPG or WebP files are allowed, and the file name must match the file type.");
        }
    }
}
