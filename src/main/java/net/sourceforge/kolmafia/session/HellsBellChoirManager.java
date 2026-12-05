package net.sourceforge.kolmafia.session;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.sourceforge.kolmafia.preferences.Preferences;

public class HellsBellChoirManager {
  private static final int BELL_COUNT = 7;

  private static final Pattern CHOIR_PATTERN =
      Pattern.compile("<div id=\"hb\" data-value=\"(\\d+)\"");

  private static final Pattern CHAT_COMMAND_PATTERN =
      Pattern.compile("^/hellsbells(?:\\s+(\\S+))?\\s*$", Pattern.CASE_INSENSITIVE);

  private static final Pattern BINARY_BELLS_PATTERN = Pattern.compile("[01]{" + BELL_COUNT + "}");

  private static final Pattern DECIMAL_BELLS_PATTERN = Pattern.compile("\\d{1,3}");

  private HellsBellChoirManager() {}

  public static void parseChoice(final String text) {
    Matcher matcher = CHOIR_PATTERN.matcher(text);
    if (matcher.find()) {
      setBells(Integer.parseInt(matcher.group(1)));
    }
  }

  public static void parseChatCommand(final String graf, final String responseText) {
    if (graf == null || responseText == null) {
      return;
    }

    if (!responseText.contains("Hell's Bells:")) {
      return;
    }

    Matcher matcher = CHAT_COMMAND_PATTERN.matcher(graf.trim());
    if (!matcher.matches()) {
      return;
    }

    String argument = matcher.group(1);
    if (argument != null) {
      parseCommandArgument(argument);
    }
  }

  private static void parseCommandArgument(final String argument) {
    int bells;

    if (BINARY_BELLS_PATTERN.matcher(argument).matches()) {
      bells = Integer.parseInt(argument, 2);
    } else if (DECIMAL_BELLS_PATTERN.matcher(argument).matches()) {
      bells = Integer.parseInt(argument);
    } else {
      return;
    }

    if (bells >= 0 && bells < (1 << BELL_COUNT)) {
      setBells(bells);
    }
  }

  public static void setBells(final int bells) {
    Preferences.setString(
        "hellsBellChoirBells",
        String.format("%" + BELL_COUNT + "s", Integer.toBinaryString(bells)).replace(' ', '0'));
  }
}
