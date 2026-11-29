package net.sourceforge.kolmafia;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.sameInstance;

import internal.helpers.Cleanups;
import internal.helpers.RequestLoggerOutput;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;

class KoLmafiaASHTest {
  private static final File SCRIPT = new File(KoLConstants.SCRIPT_LOCATION, "KoLmafiaASHTest.ash");

  private static Cleanups withScript(final String contents) throws IOException {
    SCRIPT.getParentFile().mkdirs();
    Files.writeString(SCRIPT.toPath(), contents);
    return new Cleanups(SCRIPT::delete);
  }

  @Test
  void reusesTheParsedScript() throws IOException {
    try (var cleanups = withScript("print(1);")) {
      var first = KoLmafiaASH.getInterpreter(SCRIPT);

      assertThat(first, notNullValue());
      assertThat(KoLmafiaASH.getInterpreter(SCRIPT), sameInstance(first));
    }
  }

  @Test
  void parsesTheScriptAgainOnceTheCachedParseIsDropped() throws IOException {
    try (var cleanups = withScript("print(1);")) {
      var first = KoLmafiaASH.getInterpreter(SCRIPT);

      KoLmafiaASH.clearCachedInterpretersForTesting();
      RequestLoggerOutput.startStream();
      var second = KoLmafiaASH.getInterpreter(SCRIPT);
      var output = RequestLoggerOutput.stopStream();

      assertThat(output, containsString("low on memory, so it parses KoLmafiaASHTest.ash again"));
      assertThat(second, notNullValue());
      assertThat(second, not(sameInstance(first)));
      assertThat(KoLmafiaASH.getInterpreter(SCRIPT), sameInstance(second));
    }
  }

  @Test
  void parsesTheScriptAgainWhenItChanges() throws IOException {
    try (var cleanups = withScript("print(1);")) {
      var first = KoLmafiaASH.getInterpreter(SCRIPT);

      Files.writeString(SCRIPT.toPath(), "print(2);");
      SCRIPT.setLastModified(SCRIPT.lastModified() + 1000);

      assertThat(KoLmafiaASH.getInterpreter(SCRIPT), not(sameInstance(first)));
    }
  }
}
