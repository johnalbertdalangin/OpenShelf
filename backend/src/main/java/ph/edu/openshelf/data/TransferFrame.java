package ph.edu.openshelf.data;

import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Framing for a single Nearby stream. The length and digest apply to the file bytes only. */
public final class TransferFrame {
    public static final long STORAGE_RESERVE = 16L * 1024 * 1024;

    /** Use the actual destination capacity, not an arbitrary book size limit. */
    public static boolean fits(long length, long available) {
        return length > 0 && available > STORAGE_RESERVE && length <= available - STORAGE_RESERVE;
    }
    private static final int MAGIC = 0x4f534631;
    public final String key;
    public final long length;
    private final byte[] digest;

    private TransferFrame(String key, long length, byte[] digest) throws IOException {
        if (!key.matches("[a-z0-9_-]{1,30}:[A-Za-z0-9_./-]{1,80}:(pdf|epub)") ||
                length < 1) throw new IOException("Unsupported book or size.");
        this.key = key;
        this.length = length;
        this.digest = digest.clone();
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    public static InputStream open(String key, File file) throws IOException {
        MessageDigest hash = sha256();
        long length = file.length();
        TransferFrame frame = new TransferFrame(key, length, new byte[32]);
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) != -1;) hash.update(buffer, 0, n);
        }
        ByteArrayOutputStream header = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(header)) {
            out.writeInt(MAGIC);
            out.writeUTF(frame.key);
            out.writeLong(frame.length);
            out.write(hash.digest());
        }
        return new SequenceInputStream(new ByteArrayInputStream(header.toByteArray()), new FileInputStream(file));
    }

    public static TransferFrame readHeader(DataInputStream input) throws IOException {
        if (input.readInt() != MAGIC) throw new IOException("Unsupported transfer version.");
        String key = input.readUTF();
        long length = input.readLong();
        byte[] digest = new byte[32];
        input.readFully(digest);
        return new TransferFrame(key, length, digest);
    }

    public void receive(InputStream input, OutputStream output) throws IOException {
        MessageDigest hash = sha256();
        byte[] buffer = new byte[65536];
        long remaining = length;
        while (remaining > 0) {
            int n = input.read(buffer, 0, (int)Math.min(remaining, buffer.length));
            if (n <= 0) throw new EOFException("Incomplete transfer.");
            hash.update(buffer, 0, n);
            output.write(buffer, 0, n);
            remaining -= n;
        }
        if (input.read() != -1 || !MessageDigest.isEqual(digest, hash.digest()))
            throw new IOException("File failed integrity verification.");
    }
}
