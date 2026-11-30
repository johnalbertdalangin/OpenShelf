package ph.edu.openshelf.data;

import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.*;
import org.w3c.dom.*;
import org.xml.sax.SAXException;

/** Reads reflowable XHTML in the EPUB spine order without extracting ZIP members to disk. */
public final class EpubSpine {
    private EpubSpine() {}

    private static byte[] read(ZipFile zip, String path, int limit) throws IOException {
        ZipEntry entry = zip.getEntry(path);
        if (entry == null || entry.isDirectory() || entry.getSize() > limit) throw new IOException("Invalid ebook resource.");
        try (InputStream in = zip.getInputStream(entry)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] block = new byte[8192];
            for (int n; (n = in.read(block)) != -1;) {
                if (out.size() + n > limit) throw new IOException("Book section exceeds the size limit.");
                out.write(block, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static Document xml(ZipFile zip, String path) throws Exception {
        byte[] bytes = read(zip,path,2_000_000);
        String value = new String(bytes,StandardCharsets.UTF_8);
        if (value.indexOf(0) >= 0 || value.toUpperCase(Locale.ROOT).contains("<!DOCTYPE"))
            throw new IOException("Unsupported EPUB metadata encoding or declaration.");
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setExpandEntityReferences(false);
        DocumentBuilder parser = factory.newDocumentBuilder();
        parser.setEntityResolver((pub, system) -> { throw new SAXException("External reference."); });
        return parser.parse(new ByteArrayInputStream(bytes));
    }

    private static String packagePath(ZipFile zip) throws Exception {
        NodeList roots = xml(zip,"META-INF/container.xml").getElementsByTagNameNS("*","rootfile");
        if (roots.getLength() == 0) throw new IOException("EPUB has no package document.");
        return ((Element)roots.item(0)).getAttribute("full-path");
    }

    public static String coverPath(File file) throws Exception {
        try (ZipFile zip = new ZipFile(file)) {
            String opf = packagePath(zip);
            Document pkg = xml(zip, opf);
            String id = null;
            NodeList metadata = pkg.getElementsByTagNameNS("*","meta");
            for (int i = 0; i < metadata.getLength(); i++) {
                Element meta = (Element) metadata.item(i);
                if ("cover".equals(meta.getAttribute("name"))) id = meta.getAttribute("content");
            }
            NodeList items = pkg.getElementsByTagNameNS("*","item");
            for (int i = 0; i < items.getLength(); i++) {
                Element item = (Element) items.item(i);
                if (!item.getAttribute("media-type").startsWith("image/")) continue;
                if (!Arrays.asList(item.getAttribute("properties").split("\\s+")).contains("cover-image")
                    && !item.getAttribute("id").equals(id)) continue;
                URI uri = new URI(null,null,"/"+opf,null).resolve(item.getAttribute("href"));
                if (uri.getScheme() == null && uri.getAuthority() == null && uri.getPath().startsWith("/"))
                    return uri.getPath().substring(1);
            }
            return null;
        }
    }

    public static byte[] cover(File file) throws Exception {
        String path = coverPath(file);
        return path == null ? null : image(file, path);
    }

    /** Stream a bounded image entry; closing the stream also closes the ZIP. */
    public static InputStream openImage(File file, String path) throws IOException {
        final long limit = 12_000_000L;
        ZipFile zip = new ZipFile(file);
        try {
            ZipEntry entry = zip.getEntry(path);
            if (entry == null || entry.isDirectory() || entry.getSize() < 0 || entry.getSize() > limit)
                throw new IOException("Invalid or oversized image resource.");
            InputStream source = zip.getInputStream(entry);
            return new FilterInputStream(source) {
                private long remaining = entry.getSize();
                private boolean closed;
                @Override public int read() throws IOException {
                    if (remaining == 0) return -1;
                    int n = super.read(); if (n >= 0) remaining--; return n;
                }
                @Override public int read(byte[] b, int off, int len) throws IOException {
                    if (len == 0) return 0;
                    if (remaining == 0) return -1;
                    int n = super.read(b, off, (int)Math.min(len, remaining));
                    if (n > 0) remaining -= n; return n;
                }
                @Override public long skip(long n) throws IOException {
                    long skipped = super.skip(Math.min(n, remaining)); remaining -= skipped; return skipped;
                }
                @Override public int available() throws IOException { return (int)Math.min(super.available(), remaining); }
                @Override public boolean markSupported() { return false; }
                @Override public void close() throws IOException {
                    if (!closed) { closed = true; try { super.close(); } finally { zip.close(); } }
                }
            };
        } catch (IOException | RuntimeException e) { zip.close(); throw e; }
    }

    public static List<String> paths(File file) throws Exception {
        try (ZipFile zip = new ZipFile(file)) {
            String opf = packagePath(zip);
            Document pkg = xml(zip,opf);
            NodeList items = pkg.getElementsByTagNameNS("*","item");
            Map<String,String> paths = new HashMap<>();
            URI base = new URI(null,null,"/"+opf,null);
            for (int i=0; i<items.getLength(); i++) {
                Element item = (Element)items.item(i);
                if (item.getAttribute("media-type").contains("html")) {
                    URI uri = base.resolve(item.getAttribute("href"));
                    if (uri.getScheme() == null && uri.getAuthority() == null && uri.getPath().startsWith("/"))
                        paths.put(item.getAttribute("id"),uri.getPath().substring(1));
                }
            }
            NodeList spine = pkg.getElementsByTagNameNS("*","itemref");
            List<String> result = new ArrayList<>();
            for (int i = 0; i < spine.getLength(); i++) {
                String path = paths.get(((Element)spine.item(i)).getAttribute("idref"));
                if (path != null) result.add(path);
            }
            if (result.isEmpty()) throw new IOException("This EPUB has no readable chapters.");
            return result;
        }
    }
    public static String chapter(File file, String path) throws IOException {
        try (ZipFile zip = new ZipFile(file)) {
            String html = new String(read(zip, path, 3_000_000), StandardCharsets.UTF_8);
            java.util.regex.Matcher body = java.util.regex.Pattern.compile("(?is)<body(?:\\s[^>]*)?>(.*?)</body\\s*>").matcher(html);
            return body.find() ? body.group(1) : html;
        }
    }

    public static List<String> chapters(File file) throws Exception {
        List<String> result = new ArrayList<>();
        int remaining = 24_000_000;
        for (String path : paths(file)) {
            String text = chapter(file, path);
            remaining -= text.length();
            if (remaining < 0) throw new IOException("Book exceeds the size limit.");
            result.add(text);
        }
        return result;
    }

    public static byte[] image(File file, String path) throws IOException {
        try (ZipFile zip = new ZipFile(file)) {
            return read(zip, path, 12_000_000);
        }
    }
}
