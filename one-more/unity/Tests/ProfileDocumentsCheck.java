package game.onemore.unity;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

public final class ProfileDocumentsCheck {
    public static void main(String[] args) throws IOException {
        byte[] full = new byte[64 * 1024];
        full[0] = 12;
        full[full.length - 1] = 91;
        if (!Arrays.equals(ProfileDocuments.readProfile(new ByteArrayInputStream(full)), full))
            throw new AssertionError("A document at the exact limit must survive without truncation");
        if (ProfileDocuments.readProfile(new ByteArrayInputStream(new byte[full.length + 1])) != null)
            throw new AssertionError("A document above the limit must be rejected");
        if (ProfileDocuments.readProfile(new ByteArrayInputStream(new byte[0])).length != 0)
            throw new AssertionError("The parser must receive an empty document intact");
        try {
            ProfileDocuments.readProfile(new InputStream() {
                @Override public int read() throws IOException {
                    throw new IOException("Provider stream was interrupted");
                }
            });
            throw new AssertionError("Provider errors must reach the operation handler");
        } catch (IOException expected) {
            System.out.println("PASS: SAF document bytes, size limits and provider read errors");
        }
    }
}
