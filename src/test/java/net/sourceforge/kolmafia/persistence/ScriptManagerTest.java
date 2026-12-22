package net.sourceforge.kolmafia.persistence;

import static internal.helpers.Player.withDataFile;
import static internal.helpers.Player.withProperty;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;

import internal.helpers.Cleanups;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import net.sourceforge.kolmafia.KoLConstants;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class ScriptManagerTest {

  @Test
  void canReadSvnRepoJson() {
    // This should read the existing test/root/data/svnrepo.json, which contains two entries.
    try (var _ =
        new Cleanups(withProperty("_svnRepoFileFetched", "true"), withDataFile("svnrepo.json"))) {
      ScriptManager.updateRepoScripts(false);
    }

    assertThat(ScriptManager.getInstalledScripts(), empty());

    List<Script> repoScripts = ScriptManager.getRepoScripts();
    assertThat(repoScripts, hasSize(2));
    assertEquals("acquireBuff", repoScripts.getFirst().getScriptName());
  }

  @Nested
  class LocalScripts {
    @Test
    void addsPlainFiles(@TempDir Path dir) throws IOException {
      Path script = Files.writeString(dir.resolve("script.ash"), "print(1);");

      assertThat(ScriptManager.shouldAddScript(script.toFile()), is(true));
    }

    @Test
    void skipsEmptyDirectories(@TempDir Path dir) throws IOException {
      Path empty = Files.createDirectories(dir.resolve("empty").resolve("nested"));

      assertThat(ScriptManager.shouldAddScript(empty.toFile()), is(false));
      assertThat(ScriptManager.shouldAddScript(dir.resolve("empty").toFile()), is(false));
    }

    @Test
    void addsDirectoriesThatContainScripts(@TempDir Path dir) throws IOException {
      Path nested = Files.createDirectories(dir.resolve("outer").resolve("inner"));
      Files.writeString(nested.resolve("script.ash"), "print(1);");

      assertThat(ScriptManager.shouldAddScript(dir.resolve("outer").toFile()), is(true));
    }

    @Test
    void listsDirectoriesBeforeFiles() {
      try (var _ = new Cleanups(KoLConstants.scripts::clear)) {
        ScriptManager.compileScripts();

        List<File> scripts = ScriptManager.getScripts();
        assertThat(scripts, not(empty()));

        int firstFile = 0;
        while (firstFile < scripts.size() && scripts.get(firstFile).isDirectory()) {
          firstFile++;
        }
        assertThat(firstFile > 0, is(true));
        for (File script : scripts.subList(firstFile, scripts.size())) {
          assertThat(script.getName(), script.isDirectory(), is(false));
        }
        for (File script : scripts) {
          assertThat(script.getName(), ScriptManager.shouldAddScript(script), is(true));
        }
      }
    }

    @Test
    void publishesTheEntireListWhileRecompiling() throws InterruptedException {
      try (var _ = new Cleanups(KoLConstants.scripts::clear)) {
        ScriptManager.compileScripts();
        List<File> expected = ScriptManager.getScripts();
        assertThat(expected, not(empty()));

        var start = new CountDownLatch(1);
        var finished = new CountDownLatch(1);
        var failure = new AtomicReference<Throwable>();

        var compiler =
            new Thread(
                () -> {
                  try {
                    start.await();
                    for (int i = 0; i < 100; i++) {
                      ScriptManager.compileScripts();
                    }
                  } catch (Throwable t) {
                    failure.set(t);
                  } finally {
                    finished.countDown();
                  }
                });

        compiler.start();
        start.countDown();
        try {
          while (finished.getCount() > 0) {
            assertThat(ScriptManager.getScripts(), is(expected));
            Thread.sleep(1);
          }
        } finally {
          start.countDown();
          compiler.join(10_000);
        }

        assertThat(compiler.isAlive(), is(false));
        assertThat(failure.get(), is(nullValue()));
      }
    }
  }
}
