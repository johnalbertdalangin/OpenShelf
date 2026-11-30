package ph.edu.openshelf.data;

import java.util.Locale;
import java.util.regex.Pattern;

/** Interpret explicit provider access flags without inferring restrictions from collection or title. */
public final class ArchiveAccess {
    private ArchiveAccess() {}
    public static boolean isRestrictedFlag(Object value) {
        if (value == null) return false;
        if (value instanceof Boolean) return (Boolean) value;
        if (value instanceof Number) return ((Number) value).doubleValue() != 0;
        String s = value.toString().trim().toLowerCase(Locale.ROOT);
        return !(s.isEmpty() || s.equals("false") || s.equals("0") || s.equals("no") || s.equals("null"));
    }
    private static final Pattern PROTECTED_FORMAT = Pattern.compile("encrypted|\\bdrm\\b|\\blcp\\b|\\bborrow(?:ed|ing)?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PROTECTED_SUFFIX = Pattern.compile("(?:^|[_-])(?:encrypted|drm|lcp)\\.(?:pdf|epub)$", Pattern.CASE_INSENSITIVE);
    public static boolean isProtectedFile(String format, String filename) {
        return PROTECTED_FORMAT.matcher(format).find() || PROTECTED_SUFFIX.matcher(filename).find();
    }
}
