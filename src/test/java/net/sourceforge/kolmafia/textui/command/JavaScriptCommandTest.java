package net.sourceforge.kolmafia.textui.command;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;

import net.sourceforge.kolmafia.KoLmafia;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class JavaScriptCommandTest extends AbstractCommandTestBase {
  public JavaScriptCommandTest() {
    this.command = "js";
  }

  @Nested
  class WeirdNullInteractions {
    @Test
    public void printsNull() {
      String output = execute("null");

      assertThat(output, containsString("Returned: null"));
      assertContinueState();
    }

    @Test
    public void printsUndefined() {
      String output = execute("undefined");

      assertThat(output, startsWith("Returned: undefined"));
    }

    @Test
    public void printsFunction() {
      String output = execute("availableAmount");

      assertThat(output.trim(), is("Returned: [function availableAmount]"));
    }

    @Test
    public void emptyArray() {
      String output = execute("[]");

      assertThat(output, startsWith("Returned: aggregate null [0]"));
    }

    @Test
    public void nullContainingArray() {
      String output = execute("[\"hello\", null]");

      assertThat(
          output,
          equalTo(
              """
              JavaScript evaluator exception: Null / undefined values in JS arrays cannot be converted to ASH.
              """));
      assertErrorState();
    }

    @Test
    public void nullStartingArray() {
      String output = execute("[null, \"hello\"]");

      assertThat(
          output,
          equalTo(
              """
              JavaScript evaluator exception: Null / undefined values in JS arrays cannot be converted to ASH.
              """));
      assertErrorState();
    }

    @Test
    public void undefinedContainingArray() {
      String output = execute("[\"hello\", undefined]");

      assertThat(
          output,
          equalTo(
              """
              JavaScript evaluator exception: Null / undefined values in JS arrays cannot be converted to ASH.
              """));
      assertErrorState();
    }

    @Test
    public void undefinedValueInObject() {
      String output = execute("({\"hello\": undefined, \"2\": 1})");

      assertThat(
          output,
          equalTo(
              """
              JavaScript evaluator exception: Null / undefined values in JS objects cannot be converted to ASH.
              """));
      assertErrorState();
    }

    @Test
    public void nullValueInObject() {
      String output = execute("({\"hello\": null})");

      assertThat(
          output,
          equalTo(
              """
              JavaScript evaluator exception: Null / undefined values in JS objects cannot be converted to ASH.
              """));
      assertErrorState();
    }

    @Test
    public void nullValueInStringifiedObject() {
      String output = execute("JSON.stringify({\"hello\": null})");

      assertThat(
          output,
          equalTo(
              """
              Returned: {"hello":null}
              """));
    }

    @Test
    public void nullCoalescing() {
      String output = execute("null ?? true");

      assertThat(
          output,
          equalTo(
              """
              Returned: true
              """));
    }
  }

  @AfterEach
  void reset() {
    KoLmafia.forceContinue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "throw new Error('failed')",
        "Promise.reject('failed')",
        "Promise.reject('failed'); 42"
      })
  void aFailedCommandLeavesItsErrorForTheCaller(String source) {
    var output = execute(source);
    assertErrorState();
    assertThat(KoLmafia.getLastMessage(), containsString("failed"));
    assertThat(output, not(containsString("Returned:")));
  }
}
