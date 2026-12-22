package com.scapestories;

import net.runelite.client.util.Filepath;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;

/** A fingerprint identifies a record, never authenticates it. */
final class PairCredential {
    private PairCredential() {}

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(2*bytes.length);
        for (byte value : bytes) {
            out.append(Character.forDigit((value & 255) >>> 4,16));
            out.append(Character.forDigit(value & 15,16));
        }
        return out.toString();
    }

    static String fingerprint(long profile) throws IOException {
        if (profile == StoryState.NO_PROFILE) throw new IOException("Missing character");
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(
                ("scape-stories/account/v1:"+profile).getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException ex) { throw new IOException(ex); }
    }

    static String load(Filepath folder, String fingerprint) throws IOException {
        if (!fingerprint.matches("[0-9a-f]{64}")) throw new IOException("Invalid fingerprint");
        Filepath file = folder.joinSegment(fingerprint + ".key");
        byte[] clear = new byte[32];
        try {
            if (!file.exists()) {
                new SecureRandom().nextBytes(clear);
                try {
                    folder.createDirectories();
                    file.write(clear, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                } catch (IOException ex) {
                    // Another client may have created this character's key first.
                    if (!file.exists()) throw new IOException("Cannot save key", ex);
                }
            }
            try (java.io.InputStream input = file.openInputStream()) {
                if (input.readNBytes(clear, 0, 32) != 32 || input.read() != -1)
                    throw new IOException("Invalid credential");
            }
            return hex(clear);
        } finally { Arrays.fill(clear,(byte)0); }
    }
}
