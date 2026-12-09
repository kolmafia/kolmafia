package net.sourceforge.kolmafia.textui.command;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.not;

import internal.helpers.CliCaller;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

public class WaitCommandTest extends AbstractCommandTestBase {

  public WaitCommandTest() {
    this.command = "wait";
  }

  @Nested
  class ParseMillis {
    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = {
          "''|1000",
          "3|3000",
          "0.5|500",
          ".5|500",
          "1.5|1500",
          "2.75|2760",
          "0.01|20",
          "0|20",
          "-5|20",
          "abc|20",
        })
    void roundsUpToTwentyMilliseconds(final String input, final long expected) {
      assertThat(WaitCommand.parseMillis(input), equalTo(expected));
    }

    @Test
    void noArgumentWaitsOneSecond() {
      assertThat(WaitCommand.parseMillis(null), equalTo(1000L));
    }
  }

  @Nested
  class Waiting {
    @Test
    void waitsAtLeastTheTimeAsked() {
      long start = System.nanoTime();
      String output = execute("1.5");
      long elapsed = (System.nanoTime() - start) / 1_000_000L;

      assertThat(elapsed, greaterThanOrEqualTo(1500L));
      assertThat(output, containsString("Countdown: 1.5 seconds..."));
      assertContinueState();
    }

    @Test
    void quietWaitPrintsNoCountdown() {
      String output = CliCaller.callCli("waitq", "0.1");

      assertThat(output, not(containsString("Countdown")));
      assertContinueState();
    }

    @Test
    void ashWaitAcceptsADecimal() {
      String output = CliCaller.callCli("ash", "waitq(0.1);");

      assertThat(output, not(containsString("undefined")));
      assertContinueState();
    }

    @Test
    void ashWaitAcceptsAnInteger() {
      String output = CliCaller.callCli("ash", "waitq(1);");

      assertThat(output, not(containsString("undefined")));
      assertContinueState();
    }
  }
}
