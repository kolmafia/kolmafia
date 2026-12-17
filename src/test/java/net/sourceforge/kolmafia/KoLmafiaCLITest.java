package net.sourceforge.kolmafia;

import static internal.helpers.Player.withFile;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;

import internal.helpers.Cleanups;
import java.io.File;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class KoLmafiaCLITest {
  @Nested
  class FindScriptFile {
    @Test
    void findsRelayScriptWhenNoOtherMatch() {
      var cleanups = new Cleanups(withFile(KoLConstants.RELAY_LOCATION, "cliTest.ash", ""));

      try (cleanups) {
        assertThat(
            KoLmafiaCLI.findScriptFile("cliTest"),
            contains(new File(KoLConstants.RELAY_LOCATION, "cliTest.ash")));
      }
    }

    @Test
    void prefersScriptOverRelayScript() {
      var cleanups =
          new Cleanups(
              withFile(KoLConstants.SCRIPT_LOCATION, "cliTest.js", ""),
              withFile(KoLConstants.RELAY_LOCATION, "cliTest.ash", ""));

      try (cleanups) {
        assertThat(
            KoLmafiaCLI.findScriptFile("cliTest"),
            contains(new File(KoLConstants.SCRIPT_LOCATION, "cliTest.js")));
      }
    }

    @Test
    void relayPrefixSelectsRelayScript() {
      var cleanups =
          new Cleanups(
              withFile(KoLConstants.SCRIPT_LOCATION, "cliTest.js", ""),
              withFile(KoLConstants.RELAY_LOCATION, "cliTest.ash", ""));

      try (cleanups) {
        assertThat(
            KoLmafiaCLI.findScriptFile("relay/cliTest"),
            contains(new File(KoLConstants.RELAY_LOCATION, "cliTest.ash")));
      }
    }
  }
}
