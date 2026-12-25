package com.studyflow.service;

/** Sanitizes user-supplied upload filenames (path traversal / header injection). */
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
}
