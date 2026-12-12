package net.sourceforge.kolmafia.textui.command;

import net.sourceforge.kolmafia.KoLmafia;
import net.sourceforge.kolmafia.StaticEntity;
import net.sourceforge.kolmafia.utilities.PauseObject;
import net.sourceforge.kolmafia.utilities.StringUtilities;

public class WaitCommand extends AbstractCommand {
  private static final long WAIT_STEP_MS = 20;
  private static final double MAX_SECONDS = Integer.MAX_VALUE;

  public WaitCommand() {
    this.usage = " [<seconds>] - pause script execution (default 1.00 seconds).";
  }

  static long secondsToMilliseconds(final String parameters) {
    if (parameters == null || parameters.isBlank()) {
      return 1000;
    }

    double seconds = StringUtilities.parseDouble(parameters);
    if (seconds > MAX_SECONDS) {
      return 1000;
    }

    long steps = (long) Math.ceil(seconds * 1000 / WAIT_STEP_MS);
    return Math.max(1, steps) * WAIT_STEP_MS;
  }

  @Override
  public void run(final String cmd, final String parameters) {
    long millis = secondsToMilliseconds(parameters);

    if (cmd.equals("waitq")) {
      PauseObject pauser = new PauseObject();
      for (long left = millis; left > 0 && KoLmafia.permitsContinue(); left -= 1000) {
        pauser.pause(Math.min(1000, left));
      }
    } else {
      StaticEntity.executeCountdown("Countdown: ", millis);
      KoLmafia.updateDisplay("Waiting completed.");
    }
  }
}
