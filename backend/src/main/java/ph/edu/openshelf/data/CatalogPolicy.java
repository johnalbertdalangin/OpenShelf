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
            case "biology-2e": file="Biology2e-WEB_ICOFkGu.pdf"; break;
            case "chemistry-2e": file="Chemistry2e-WEB.pdf"; break;
            case "college-physics-2e": file="College_Physics_2e-WEB_7Zesafu.pdf"; break;
            case "introduction-sociology-3e": file="introduction-sociology-3e_-_WEB.pdf"; break;
            default: return "";
        }
        return ("https://assets.openstax.org/oscms-prodcms/media/documents/" + file).equals(url)
            ? "https://creativecommons.org/licenses/by-nc-sa/4.0/" : "";
    }

    // Reviewed original-language editions of older works; not a general US-PD approval.
    // Ordinary downloads only. No redistribution approval is inferred.
    public static final String CLASSIC_RIGHTS = "Reviewed classic edition · check local copyright law";
    public static String reviewedGutenbergUrl(String id) {
        if (id == null) return "";
        switch (id) {
            case "1342": case "345": case "84": case "1661": case "98": case "2701":
                return "https://www.gutenberg.org/cache/epub/" + id + "/pg" + id + "-images-3.epub";
            default: return "";
        }
    }
    public static String standardEbookUrl(String id) {
        if (id == null) return "";
        switch (id) {
            case "jane-austen/pride-and-prejudice":
            case "jane-austen/emma":
                return "https://standardebooks.org/ebooks/" + id + "/downloads/" + id.replace('/', '_') + ".epub?source=download";
            default: return "";
        }
    }
    public static final String OPENSTAX_PERSONAL = "Publisher-provided free PDF · redistribution not verified";
    public static boolean openStaxPublicPdf(String id, String url) {
        if (id == null || !id.matches("[a-z0-9-]{1,80}") ||
            !trustedUrl(url, java.util.Collections.singleton("assets.openstax.org"))) return false;
        URI u = URI.create(url);
        String path = u.getPath();
        return u.getRawQuery() == null && u.getRawFragment() == null && path != null &&
            path.matches("/oscms-prodcms/media/documents/[A-Za-z0-9_. -]+[.]pdf") && !path.contains("..");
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
            return ("openstax-reviewed-v1".equals(evidence) && !license.isEmpty() && license.equals(rights)) ||
                ("openstax-publisher-pdf-v1".equals(evidence) && "pdf".equals(format) && OPENSTAX_PERSONAL.equals(rights) && openStaxPublicPdf(id,url));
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
        if ("gutendex".equals(source)) {
            return "epub".equals(format) && "gutenberg-reviewed-classic-v1".equals(evidence) &&
                CLASSIC_RIGHTS.equals(rights) && !reviewedGutenbergUrl(id).isEmpty() && reviewedGutenbergUrl(id).equals(url);
        }
        if ("standardebooks".equals(source)) {
            return "epub".equals(format) && "standardebooks-reviewed-classic-v1".equals(evidence) &&
                CLASSIC_RIGHTS.equals(rights) && !standardEbookUrl(id).isEmpty() && standardEbookUrl(id).equals(url);
        }
        // Other Gutenberg metadata only establishes US copyright status.
        return false;
    }

    public static boolean canShare(String source, String id, String format, String url, String rights, String evidence, String sha1) {
        if (!canDownload(source,id,format,url,rights,evidence,sha1)) return false;
        // Publisher files are compared independently against the official PDF on both devices.
        if ("greenteapress".equals(source)) return true;
        if ("openstax".equals(source)) return "openstax-reviewed-v1".equals(evidence) && !openStaxLicense(id,format,url).isEmpty();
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
