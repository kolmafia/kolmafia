package net.sourceforge.kolmafia.textui.javascript;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import java.io.IOException;
import java.nio.file.Files;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.KoLConstants;
import net.sourceforge.kolmafia.KoLmafia;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AshModuleTest {
  @BeforeAll
  static void initialize() {
    KoLCharacter.reset("AshModuleTest");
  }

  @AfterEach
  void cleanUp() {
    KoLmafia.forceContinue();
  }

  @Test
  void requiringAnAshLibraryTwiceKeepsItsStateUntilTheNextScript() throws IOException {
    var library = Files.createTempFile(KoLConstants.SCRIPT_LOCATION.toPath(), "js-ash-", ".ash");
    try {
      Files.writeString(
          library,
          """
            int calls = 0;
            int next_value() {
              calls += 1;
              return calls;
            }
            """);
      var runtime =
          new JavascriptRuntime(
              """
                const a = require("%1$s");
                const first = a.nextValue();
                const b = require("%1$s");
                [a === b, first, b.nextValue()].join(":");
                """
                  .formatted(library.getFileName()));
      assertThat(runtime.execute(null, null).toString(), is("true:1:2"));
      assertThat(runtime.execute(null, null).toString(), is("true:1:2"));
    } finally {
      Files.deleteIfExists(library);
    }
  }

  @Test
  void anAshLibraryThatAbortsIsNotCached() throws IOException {
    var library = Files.createTempFile(KoLConstants.SCRIPT_LOCATION.toPath(), "js-ash-", ".ash");
    try {
      Files.writeString(library, "abort(\"Stopped in library\");");
      var runtime =
          new JavascriptRuntime(
              """
              const lib = "%s";
              require(lib) === require(lib);
              """
                  .formatted(library.getFileName()));
      assertThat(runtime.execute(null, null).toString(), is("false"));
      assertThat(KoLmafia.getLastMessage(), is("Stopped in library"));
    } finally {
      Files.deleteIfExists(library);
    }
  }
}
