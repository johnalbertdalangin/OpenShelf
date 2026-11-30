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

    /** A Public Domain Mark alone is not a worldwide grant of rights. */
    public static boolean grantsCopy(String license) {
        return license != null && recognizedLicense(license) && !license.contains("/publicdomain/mark/");
    }

    private static final String PUBLISHER = "https://greenteapress.com/";
    public static String publisherLicense(String id, String format, String url) {
        if (!"pdf".equals(format) || id == null) return "";
        String path, license;
        switch (id) {
            case "thinkpython2": path="thinkpython2/thinkpython2.pdf"; license="by-nc/3.0"; break;
            case "thinkstats2": path="thinkstats2/thinkstats2.pdf"; license="by-nc-sa/4.0"; break;
            case "thinkbayes": path="thinkbayes/thinkbayes.pdf"; license="by-nc-sa/4.0"; break;
            case "thinkdsp": path="thinkdsp/thinkdsp.pdf"; license="by-nc-sa/4.0"; break;
            case "thinkos": path="thinkos/thinkos.pdf"; license="by-nc-sa/4.0"; break;
            case "thinkcomplexity2": path="complexity2/thinkcomplexity2.pdf"; license="by-nc-sa/4.0"; break;
            case "thinkjava6": path="thinkjava6/thinkjava.pdf"; license="by-nc-sa/3.0"; break;
            default: return "";
        }
        return (PUBLISHER + path).equals(url) ? "https://creativecommons.org/licenses/" + license + "/" : "";
    }

    // Conservative current publisher terms; only exact reviewed PDF URLs are approved.
    public static String openStaxLicense(String id, String format, String url) {
        if (!"pdf".equals(format) || id == null) return "";
        String file;
        switch (id) {
            case "college-algebra-2e": file="College-Algebra-2e-WEB.pdf"; break;
            case "introductory-statistics-2e": file="Introductory_Statistics_2e_-_WEB.pdf"; break;
            case "university-physics-volume-1": file="UniversityPhysicsVol1-WEB.pdf"; break;
            case "principles-economics-3e": file="principles-economics-3e_-_WEB.pdf"; break;
            case "psychology-2e": file="Psychology2e_WEB.pdf"; break;
            case "calculus-volume-1": file="calculus-volume-1_-_WEB.pdf"; break;
            default: return "";
        }
        return ("https://assets.openstax.org/oscms-prodcms/media/documents/" + file).equals(url)
            ? "https://creativecommons.org/licenses/by-nc-sa/4.0/" : "";
    }

    public static boolean activeSource(String source) {
        return "archive".equals(source) || "gutendex".equals(source) || "openstax".equals(source) || "standardebooks".equals(source);
    }

    public static boolean canDownload(String source, String id, String format, String url, String rights, String evidence, String sha1) {
        if (source == null || id == null || url == null || rights == null || evidence == null ||
            !("pdf".equals(format) || "epub".equals(format))) return false;
        if ("greenteapress".equals(source)) {
            String license = publisherLicense(id, format, url);
            return !license.isEmpty() && license.equals(rights);
        }
        if ("openstax".equals(source)) {
            String license = openStaxLicense(id, format, url);
            return "openstax-reviewed-v1".equals(evidence) && !license.isEmpty() && license.equals(rights);
        }
        if ("archive".equals(source)) {
            if (!("archive-public-file-v1".equals(evidence) || "archive-license-v1".equals(evidence)) ||
                !id.matches("[A-Za-z0-9_.-]{1,80}") || id.equals(".") || id.equals("..") ||
                !trustedUrl(url, java.util.Collections.singleton("archive.org"))) return false;
            URI u = URI.create(url);
            String p = u.getPath();
            String prefix = "/download/" + id + "/";
            if (p == null || !p.startsWith(prefix) || u.getRawQuery() != null || u.getRawFragment() != null) return false;
            String file = p.substring(prefix.length());
            return !file.contains("/") && !file.contains("\\") && file.toLowerCase(Locale.ROOT).endsWith("." + format);
        }
        if ("googlebooks".equals(source)) {
            return "google-public-domain-PH-v1".equals(evidence) && "Public domain in PH · Google Books".equals(rights) &&
                id.matches("[A-Za-z0-9_-]{1,100}") && trustedUrl(url, new java.util.HashSet<>(java.util.Arrays.asList("books.google.com", "books.googleusercontent.com")));
        }
        // The bundled and Gutendex metadata only establish US copyright status.
        return false;
    }

    public static boolean canShare(String source, String id, String format, String url, String rights, String evidence, String sha1) {
        if (!canDownload(source,id,format,url,rights,evidence,sha1)) return false;
        // Publisher files are compared independently against the official PDF on both devices.
        if ("greenteapress".equals(source) || "openstax".equals(source)) return true;
        // Archive copies need an independent source digest, not a sender-supplied digest.
        return "archive".equals(source) && "archive-license-v1".equals(evidence) && grantsCopy(rights) && sha1 != null && sha1.matches("[0-9a-fA-F]{40}");
    }


    public static boolean trustedUrl(String value, Set<String> hosts) {
        try {
            if (value == null) return false;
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
        return license != null && LICENSE.matcher(license).matches();
    }
}
