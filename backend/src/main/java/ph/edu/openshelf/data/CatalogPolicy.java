package ph.edu.openshelf.data;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class CatalogPolicy {
    private static final Pattern LICENSE = Pattern.compile(
        "https?://creativecommons\\.org/(licenses/(by|by-sa|by-nc|by-nc-sa|by-nd|by-nc-nd)/[1-4]\\.0|publicdomain/(zero|mark)/1\\.0)/?"
    );
    private CatalogPolicy() {}

    public static boolean trustedUrl(String value, Set<String> hosts) {
        try {
            URI uri = new URI(value);
            return "https".equals(uri.getScheme()) && uri.getHost() != null &&
                hosts.contains(uri.getHost().toLowerCase(Locale.ROOT)) &&
                uri.getRawUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443);
        } catch (URISyntaxException malformed) {
            return false;
        }
    }

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");

    public static boolean searchTermsMatch(String query, String value) {
        java.util.regex.Matcher terms = WORD.matcher(query.toLowerCase(Locale.ROOT));
        String text = value.toLowerCase(Locale.ROOT);
        boolean hasTerm = false;
        while (terms.find()) {
            hasTerm = true;
            java.util.regex.Matcher words = WORD.matcher(text);
            boolean matched = false;
            while (words.find()) {
                if (words.group().startsWith(terms.group())) {
                    matched = true;
                    break;
                }
            }
            if (!matched) return false;
        }
        return hasTerm;
    }

    public static boolean recognizedLicense(String license) {
        return LICENSE.matcher(license).matches();
    }
}
