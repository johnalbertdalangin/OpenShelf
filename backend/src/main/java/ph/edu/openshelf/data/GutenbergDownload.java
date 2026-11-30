package ph.edu.openshelf.data;

import java.net.URI;
import java.util.Set;
import java.util.ArrayList;
import java.util.List;

/** Only known EPUB aliases for the same public-domain Gutenberg edition. */
public final class GutenbergDownload {
    private GutenbergDownload() {}
    private static final String BASE = "https://www.gutenberg.org";
    public static boolean valid(String id, String url) {
        if (!id.matches("[1-9][0-9]{0,8}") || !CatalogPolicy.trustedUrl(url, new java.util.HashSet<>(java.util.Arrays.asList("www.gutenberg.org", "gutenberg.org")))) return false;
        URI u = URI.create(url);
        if (u.getRawQuery() != null || u.getRawFragment() != null) return false;
        String p = u.getRawPath();
        return p.equals("/ebooks/" + id + ".epub.images") || p.equals("/ebooks/" + id + ".epub.noimages") ||
            p.equals("/cache/epub/" + id + "/pg" + id + "-images-3.epub") ||
            p.equals("/cache/epub/" + id + "/pg" + id + "-images.epub") ||
            p.equals("/cache/epub/" + id + "/pg" + id + "-noimages.epub");
    }
    public static String choose(String id, String original, String previous) {
        if (!valid(id, original)) return original;
        List<String> urls = new ArrayList<>();
        if (original.contains("noimages")) urls.add(original);
        urls.add(BASE + "/cache/epub/" + id + "/pg" + id + "-images-3.epub");
        if (!urls.contains(original)) urls.add(original);
        String legacy = BASE + "/ebooks/" + id + ".epub.images";
        if (!urls.contains(legacy)) urls.add(legacy);
        String plain = BASE + "/ebooks/" + id + ".epub.noimages";
        if (!urls.contains(plain)) urls.add(plain);
        int i = urls.indexOf(previous);
        return urls.get((i + 1) % urls.size());
    }
}
