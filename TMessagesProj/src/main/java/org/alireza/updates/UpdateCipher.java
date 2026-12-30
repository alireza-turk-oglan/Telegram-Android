package org.alireza.updates;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Decrypts an update (AES-256-CTR, as written by "openssl enc" in the build workflow) and checks its SHA-256.
 * Plain Java. The checksum only finds broken downloads; Android itself refuses an APK with another signature.
 */
public final class UpdateCipher {

    public interface Progress {
        /** Called with the bytes done so far; returns false to stop. */
        boolean onProgress(long bytes);
    }

    private UpdateCipher() {}

    /** True when everything was written and the checksum matches; false when stopped or broken. */
    public static boolean decrypt(InputStream in, OutputStream out, String key, String iv, String sha256, Progress progress)
            throws IOException, GeneralSecurityException {
        final Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(bytes(key), "AES"), new IvParameterSpec(bytes(iv)));
        final MessageDigest digest = MessageDigest.getInstance("SHA-256");
        final byte[] buffer = new byte[64 * 1024];
        long done = 0;
        int count;
        while ((count = in.read(buffer)) != -1) {
            write(cipher.update(buffer, 0, count), digest, out);
            done += count;
            if (!progress.onProgress(done)) {
                return false;
            }
        }
        write(cipher.doFinal(), digest, out);
        return MessageDigest.isEqual(digest.digest(), bytes(sha256));
    }

    private static void write(byte[] plain, MessageDigest digest, OutputStream out) throws IOException {
        if (plain != null) {
            digest.update(plain);
            out.write(plain);
        }
    }

    static byte[] bytes(String hex) {
        final byte[] result = new byte[hex.length() / 2];
        for (int i = 0; i < result.length; i++) {
            result[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return result;
    }
}
