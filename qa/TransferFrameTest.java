import ph.edu.openshelf.data.TransferFrame;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class TransferFrameTest {
    static byte[] roundtrip(byte[] stream) throws Exception {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(stream));
        TransferFrame frame = TransferFrame.readHeader(in);
        if (!frame.key.equals("archive:test-id:pdf")) throw new AssertionError("wrong identity");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        frame.receive(in, bytes);
        return bytes.toByteArray();
    }
    interface Case { void run() throws Exception; }
    static void rejected(Case c) throws Exception {
        try { c.run(); } catch (IOException expected) { return; }
        throw new AssertionError("Malformed transfer accepted");
    }
    public static void main(String[] args) throws Exception {
        Path file = Files.createTempFile("openshelf-test", ".bin");
        try {
            byte[] contents = new byte[170123];
            new Random(71).nextBytes(contents);
            Files.write(file, contents);
            byte[] frame;
            try (InputStream in = TransferFrame.open("archive:test-id:pdf", file.toFile())) { frame = in.readAllBytes(); }
            if (!Arrays.equals(contents, roundtrip(frame))) throw new AssertionError("Corrupt roundtrip");
            rejected(() -> roundtrip(Arrays.copyOf(frame,frame.length-1)));
            rejected(() -> roundtrip(Arrays.copyOf(frame,frame.length+1)));
            byte[] damaged = frame.clone(); damaged[damaged.length-9] ^= 1;
            rejected(() -> roundtrip(damaged));
            frame[0] ^= 1; rejected(() -> roundtrip(frame));
            rejected(() -> TransferFrame.open("file:../../private:pdf",file.toFile()));
            Files.write(file,new byte[0]); rejected(() -> TransferFrame.open("archive:test-id:pdf",file.toFile()));
            try (RandomAccessFile sparse = new RandomAccessFile(file.toFile(),"rw")) {
                sparse.setLength(TransferFrame.MAX_BYTES+1);
            }
            rejected(() -> TransferFrame.open("archive:test-id:pdf",file.toFile()));
            System.out.println("8 transfer framing tests passed.");
        } finally { Files.deleteIfExists(file); }
    }
}
