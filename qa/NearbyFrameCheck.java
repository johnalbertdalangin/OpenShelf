import ph.edu.openshelf.data.TransferFrame;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.Arrays;

/** Host regression: real stream larger than old 64 MiB cap; no Android required. */
public final class NearbyFrameCheck {
    private static int checks;
    private static void check(boolean ok, String name) { if (!ok) throw new AssertionError(name); checks++; }
    private interface Action { void run() throws Exception; }
    private static void rejects(Action action, String name) throws Exception {
        try { action.run(); throw new AssertionError(name); } catch (IOException expected) { checks++; }
    }
    private static byte[] digest(File file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) { byte[] b = new byte[65536]; for (int n; (n = in.read(b)) >= 0;) md.update(b,0,n); }
        return md.digest();
    }
    public static void main(String[] args) throws Exception {
        long reserve = TransferFrame.STORAGE_RESERVE;
        check(!TransferFrame.fits(0, reserve+1), "zero length");
        check(!TransferFrame.fits(1, reserve), "reserve must remain");
        check(TransferFrame.fits(1, reserve+1), "exact boundary");
        check(!TransferFrame.fits(2, reserve+1), "one byte over");
        check(TransferFrame.fits(128L<<20, (128L<<20)+reserve), "large book fits");
        check(!TransferFrame.fits(Long.MAX_VALUE, Long.MAX_VALUE), "overflow guard");
        Path dir = Files.createTempDirectory("openshelf-frame");
        File src = dir.resolve("source.pdf").toFile(), dst = dir.resolve("received.pdf").toFile();
        try {
            byte[] block = new byte[65536]; for(int i=0;i<block.length;i++) block[i]=(byte)(i*37);
            try(OutputStream out=new FileOutputStream(src)) { for(int i=0;i<1280;i++) out.write(block); }
            try(DataInputStream in=new DataInputStream(TransferFrame.open("archive:large_book:pdf",src)); OutputStream out=new FileOutputStream(dst)) {
                TransferFrame frame=TransferFrame.readHeader(in);
                check(frame.length == (80L<<20), "80 MiB header");
                check(frame.key.equals("archive:large_book:pdf"), "identity");
                frame.receive(in,out);
            }
            check(Arrays.equals(digest(src),digest(dst)), "80 MiB byte integrity");
            try (OutputStream out=new FileOutputStream(src)) {out.write(new byte[]{1,2,3,4,5});}
            byte[] packed;
            try (InputStream in=TransferFrame.open("standardebooks:jane-austen/emma:epub",src)) { packed=in.readAllBytes(); }
            try (DataInputStream in=new DataInputStream(new ByteArrayInputStream(packed))) {
                TransferFrame frame=TransferFrame.readHeader(in);
                check(frame.key.contains("jane-austen/emma"),"slash edition ID"); frame.receive(in,OutputStream.nullOutputStream());
            }
            byte[] corrupt=packed.clone(); corrupt[corrupt.length-1]^=1;
            rejects(()->{try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(corrupt))){TransferFrame.readHeader(in).receive(in,OutputStream.nullOutputStream());}},"corrupt digest");
            rejects(()->{try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(Arrays.copyOf(packed,packed.length-1)))){TransferFrame.readHeader(in).receive(in,OutputStream.nullOutputStream());}},"truncated");
            rejects(()->{try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(Arrays.copyOf(packed,packed.length+1)))){TransferFrame.readHeader(in).receive(in,OutputStream.nullOutputStream());}},"trailing data");
            rejects(()->TransferFrame.open("archive:book:exe",src),"unsupported format");
            rejects(()->TransferFrame.open("archive:bad:id:pdf",src),"invalid key");
        } finally { Files.deleteIfExists(src.toPath()); Files.deleteIfExists(dst.toPath()); Files.deleteIfExists(dir); }
        System.out.println("Nearby frame checks: " + checks + " passed (80 MiB, 24 MiB heap)");
    }
}
