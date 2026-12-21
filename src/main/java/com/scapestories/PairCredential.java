package com.scapestories;

import com.sun.jna.platform.win32.Crypt32Util;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;

/** Windows paired build only. A fingerprint identifies a record, never authenticates it. */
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

    static String load(Path folder, String fingerprint) throws IOException {
        if (!fingerprint.matches("[0-9a-f]{64}")) throw new IOException("Invalid fingerprint");
        Files.createDirectories(folder);
        Path file = folder.resolve(fingerprint+".dpapi");
        byte[] clear = new byte[32];
        try {
            if (!Files.exists(file)) {
                new SecureRandom().nextBytes(clear);
                byte[] encrypted = Crypt32Util.cryptProtectData(clear,1);
                Path temp = Files.createTempFile(folder,"new-",".dpapi");
                try {
                    Files.write(temp,encrypted);
                    try { Files.move(temp,file); }
                    catch (FileAlreadyExistsException concurrent) { /* Use the first writer. */ }
                } finally { Files.deleteIfExists(temp); }
            }
            Arrays.fill(clear,(byte)0);
            clear = Crypt32Util.cryptUnprotectData(Files.readAllBytes(file),1);
            if (clear.length!=32) throw new IOException("Invalid credential");
            return hex(clear);
        } catch (RuntimeException | LinkageError ex) {
            throw new IOException("Windows credential unavailable",ex);
        } finally { Arrays.fill(clear,(byte)0); }
    }
}
