package org.alireza.updates;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public class UpdateCipherTest {

    private static final String KEY = "0000000000000000000000000000000000000000000000000000000000000007";
    /** All ones, so that the counter overflows after the first block. */
    private static final String IV = "ffffffffffffffffffffffffffffffff";
    private static final String PLAIN_SHA256 = "e24bc62381f1224fbbb74688663f8f9743b9680b193edd666835e97b06e730eb";
    /** Of the same bytes after: openssl enc -aes-256-ctr -K KEY -iv IV */
    private static final String OPENSSL_SHA256 = "72de9c13b2e01afc0af5f2da8f450bf83b06b696edf76c8b0990d2658047feea";

    private static byte[] plain() {
        final byte[] data = new byte[200000];
        for (int i = 0; i < data.length; i++) data[i] = (byte) (i % 251);
        return data;
    }

    private static byte[] encrypted() throws Exception {
        final Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(UpdateCipher.bytes(KEY), "AES"), new IvParameterSpec(UpdateCipher.bytes(IV)));
        return cipher.doFinal(plain());
    }

    @Test
    public void decryptsWhatOpensslWrites() throws Exception {
        assertArrayEquals(UpdateCipher.bytes(OPENSSL_SHA256), MessageDigest.getInstance("SHA-256").digest(encrypted()));
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(UpdateCipher.decrypt(new ByteArrayInputStream(encrypted()), out, KEY, IV, PLAIN_SHA256, bytes -> true));
        assertArrayEquals(plain(), out.toByteArray());
    }

    @Test
    public void refusesBrokenOrStoppedDownloads() throws Exception {
        final byte[] broken = encrypted();
        broken[1000] ^= 1;
        assertFalse(UpdateCipher.decrypt(new ByteArrayInputStream(broken), new ByteArrayOutputStream(), KEY, IV, PLAIN_SHA256, bytes -> true));
        assertFalse(UpdateCipher.decrypt(new ByteArrayInputStream(encrypted()), new ByteArrayOutputStream(), KEY, IV, PLAIN_SHA256, bytes -> false));
    }
}
