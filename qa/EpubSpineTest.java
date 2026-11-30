import ph.edu.openshelf.data.EpubSpine;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;

public class EpubSpineTest {
    static void write(ZipOutputStream zip,String name,String value) throws IOException {
        zip.putNextEntry(new ZipEntry(name)); zip.write(value.getBytes(StandardCharsets.UTF_8)); zip.closeEntry();
    }
    static Path book(String container,String second) throws Exception {
        Path path = Files.createTempFile("spine", ".epub");
        try(ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(path))) {
            write(zip,"META-INF/container.xml",container);
            write(zip,"OPS/content.opf","<package><manifest><item id='cover' properties='cover-image' href='images/cover.png' media-type='image/png'/><item id='one' href='a.xhtml' media-type='application/xhtml+xml'/><item id='two' href='b%20b.xhtml' media-type='application/xhtml+xml'/></manifest><spine><itemref idref='two'/><itemref idref='one'/></spine></package>");
            write(zip,"OPS/a.xhtml","<html><head><title>Ignore</title></head><body>First</body></html>");
            write(zip,"OPS/b b.xhtml",second);
            write(zip,"OPS/images/cover.png","embedded image bytes");
        }
        return path;
    }
    static void reject(String container,String second) throws Exception {
        Path file = book(container,second);
        try { EpubSpine.chapters(file.toFile()); throw new AssertionError("Expected rejection"); }
        catch(IOException expected) { } finally { Files.delete(file); }
    }
    public static void main(String[] args) throws Exception {
        String root = "<container><rootfile full-path='OPS/content.opf'/></container>";
        Path file = book(root,"<html><BODY class='chapter'>Second</BODY></html>");
        try {
            if (!EpubSpine.chapters(file.toFile()).equals(List.of("Second","First")))
                throw new AssertionError("Expected spine order and body text");
        } finally { Files.delete(file); }
        Path illustrated = book(root, "<body><img src='images/cover.png'/></body>");
        try {
            File f = illustrated.toFile();
            if (!EpubSpine.paths(f).equals(List.of("OPS/b b.xhtml", "OPS/a.xhtml"))) throw new AssertionError("Indexed spine");
            if (!EpubSpine.chapter(f, "OPS/b b.xhtml").contains("images/cover.png")) throw new AssertionError("Image-only chapter");
            byte[] bytes = "embedded image bytes".getBytes(StandardCharsets.UTF_8);
            if (!Arrays.equals(bytes,EpubSpine.image(f,"OPS/images/cover.png"))) throw new AssertionError("Inline resource");
            if (!Arrays.equals(bytes,EpubSpine.cover(f))) throw new AssertionError("Cover lookup");
        } finally { Files.delete(illustrated); }
        reject("<container/>","test");
        reject("<!DOCTYPE container>"+root,"test");
        reject(root,"x".repeat(3_000_001));
        System.out.println("8 EPUB reader tests passed.");
    }
}
