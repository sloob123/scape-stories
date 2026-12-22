package com.scapestories;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.nio.file.*;
import static org.junit.Assert.*;

public class PairCredentialTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void pluginHasStableCredentialDirectory() {
        assertEquals("scape-stories", ScapeStoriesPlugin.class
            .getAnnotation(net.runelite.client.plugins.PluginDescriptor.class).internalName());
    }

    @Test public void fingerprintMatchesBackend() throws Exception {
        assertEquals("10f5f164bf77b4620f9019f6bf6374689806410f04b5019e64969ea938bfe85c",
                     PairCredential.fingerprint(42));
        assertThrows(java.io.IOException.class, () -> PairCredential.fingerprint(-1));
    }

    @Test public void perCharacterCredentialIsRestored() throws Exception {
        Path base = temporary.newFolder().toPath();
        net.runelite.client.util.Filepath dir = net.runelite.client.util.Filepath.Unchecked.getRooted(base);
        String fp = PairCredential.fingerprint(42);
        String original = PairCredential.load(dir,fp);
        assertTrue(original.matches("[a-f0-9]{64}"));
        assertEquals(original,PairCredential.load(dir,fp));
        assertNotEquals(original,PairCredential.load(dir,PairCredential.fingerprint(43)));
        Path file=base.resolve(fp+".key");
        assertEquals(32, Files.size(file));
        Files.write(file,new byte[]{1,2,3});
        assertThrows(java.io.IOException.class, () -> PairCredential.load(dir,fp));
        assertEquals(3,Files.size(file));
    }
}
