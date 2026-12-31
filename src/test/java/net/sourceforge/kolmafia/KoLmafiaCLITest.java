package net.sourceforge.kolmafia;

import static internal.helpers.Player.withFile;
import static internal.helpers.Player.withProperty;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

import internal.helpers.Cleanups;
import internal.helpers.RequestLoggerOutput;
import java.io.File;
import net.sourceforge.kolmafia.KoLConstants.MafiaState;
import net.sourceforge.kolmafia.preferences.Preferences;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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

  private static String executeLine(String line) {
    String output;
    RequestLoggerOutput.startStream();
    try {
      new KoLmafiaCLI(System.in).executeLine(line);
    } finally {
      output = RequestLoggerOutput.stopStream();
    }
    return output;
  }

  @Nested
  class InlineFailures {
    @AfterEach
    void reset() {
      KoLmafia.forceContinue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ash", "ashq"})
    void validationFailureDoesNotProduceAResult(String command) {
      var output = executeLine(command + " missing_function_for_cli_test();");
      assertThat(output, containsString("undefined"));
      assertThat(output, not(containsString("Returned:")));
      assertThat(StaticEntity.getContinuationState(), is(MafiaState.ERROR));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ash", "ashq"})
    void runtimeFailureDoesNotProduceAResult(String command) {
      var output = executeLine(command + " int z = 0; int y = 1 / z; y;");
      assertThat(output, containsString("Division by zero"));
      assertThat(output, not(containsString("Returned:")));
      assertThat(StaticEntity.getContinuationState(), is(MafiaState.ERROR));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ash", "ashq"})
    void javascriptSeesTheCapturedFailure(String command) {
      var output = executeLine("js cliExecute('" + command + " int z = 0; int y = 1 / z; y;')");
      assertThat(output, containsString("Division by zero"));
      assertThat(output, containsString("Returned: false"));
      assertThat(output, not(containsString("Returned: void")));
      assertThat(KoLmafia.permitsContinue(), is(true));
    }

    @Test
    void printingAFallbackPreservesTheOriginalError() {
      var output = executeLine("ash get_items_hash(\"xxxxxx\")");
      assertThat(output, containsString("Returned: -3750763034362895579"));
      assertThat(KoLmafia.getLastMessage(), containsString("Invalid items source"));
      assertThat(StaticEntity.getContinuationState(), is(MafiaState.ERROR));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ash", "ashq"})
    void printingAFallbackDoesNotMakeTheNestedCommandSucceed(String command) {
      var output = executeLine("js cliExecute('" + command + " get_items_hash(\"xxxxxx\")')");
      assertThat(output, containsString("Invalid items source"));
      assertThat(output.contains("Returned: -3750763034362895579"), is(command.equals("ash")));
      assertThat(output.trim(), endsWith("Returned: false"));
      assertThat(KoLmafia.permitsContinue(), is(true));
    }

    @Test
    void anExplicitAshAssignmentCanStillRecoverFromAnError() {
      var output = executeLine("ash int n = get_items_hash(\"xxxxxx\"); n;");
      assertThat(output, containsString("Returned: -3750763034362895579"));
      assertThat(StaticEntity.getContinuationState(), is(MafiaState.CONTINUE));
    }

    @Test
    void successfulAshRetainsItsResult() {
      assertThat(executeLine("ash int n = 42; n;").trim(), is("Returned: 42"));
      assertThat(executeLine("ashq int n = 42; n;"), is(""));
    }
  }

  @Nested
  class InlineSource {
    @BeforeAll
    static void initialize() {
      KoLCharacter.reset("InlineSource");
    }

    @AfterEach
    void reset() {
      KoLmafia.forceContinue();
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
          "js 'a  b'.length === 4",
          "js 'a\tb'.charCodeAt(1) === 9",
          "js !/a  b/.test('a b')",
          "js  `a   b`.length === 5",
          "js '&amp;'.length === 5",
          "javascript '&amp;'.length === 5",
          "JS '&amp;'.length === 5",
          "Js? 'a  b'.length === 4",
          "  js\t'a   b'.length === 5",
          "js let value = 'a  b'; value.length === 4;",
          "js ; 1 + 3 === 4;",
          "if 1 == 1; js '&amp;  x'.length === 8"
        })
    void javascriptReceivesItsSource(String line) {
      assertThat(executeLine(line).trim(), is("Returned: true"));
    }

    @Test
    void onlyTheScriptKeepsLiteralWhitespaceAndEntities() {
      var output = executeLine("echo   a&amp;b    c; js 'a&amp;b  c'.length");
      assertThat(output.trim(), is("a&b c\nReturned: 10"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"jsq", "JavaScriptQ", "ashq"})
    void quietCommandsPreserveLiteralCharacters(String command) {
      try (var _ = withProperty("cliSourceProbe", "")) {
        String setter = command.equals("ashq") ? "set_property" : "setProperty";
        String text = "a  b;\t&amp;";
        var line = command + "\t" + setter + "(\"cliSourceProbe\", \"" + text + "\");";
        assertThat(executeLine(line), is(""));
        assertThat(Preferences.getString("cliSourceProbe"), is(text));
      }
    }

    @Test
    void inlineAshKeepsLiteralWhitespaceAndEntities() {
      assertThat(executeLine("ASH length(\"&amp;  x\")").trim(), is("Returned: 8"));
    }

    @Test
    void anEntityDoesNotStartAnotherCommand() {
      assertThat(executeLine("echo a&amp; js x    y").trim(), is("a& js x y"));
      assertThat(
          executeLine("echo a&amp; set x; js 'a  b'.length").trim(), is("a& set x\nReturned: 4"));
    }

    @Test
    void aFullLinePreferenceValueIsStillCommandText() {
      try (var _ = withProperty("cliSourceProbe", "")) {
        executeLine("set cliSourceProbe = a   b; js x    y");
        assertThat(Preferences.getString("cliSourceProbe"), is("a b; js x y"));
      }
    }

    @Test
    void aBareAmpersandDoesNotSwallowTheSeparator() {
      assertThat(executeLine("echo a &; js 'a  b'.length").trim(), is("a &\nReturned: 4"));
    }

    @Test
    void aSeparatorCanFollowAnEntity() {
      assertThat(executeLine("echo a&amp;; js 'a;b'.length;;").trim(), is("a&\nReturned: 3"));
    }

    @Test
    void anUnterminatedEntityIsLeftAlone() {
      assertThat(executeLine("echo a&amp   b").trim(), is("a&amp b"));
    }

    @Test
    void aScriptWithNoSourceReturnsUndefined() {
      assertThat(executeLine("echo a  b; js").trim(), is("a b\nReturned: undefined"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", ";", " ; ;\t;"})
    void aLineWithNoCommandsDoesNothing(String line) {
      assertThat(executeLine(line), is(""));
    }
  }
}
