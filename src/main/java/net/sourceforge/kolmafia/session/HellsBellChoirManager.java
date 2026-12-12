package net.sourceforge.kolmafia.session;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.sourceforge.kolmafia.KoLAdventure;
import net.sourceforge.kolmafia.MonsterData;
import net.sourceforge.kolmafia.persistence.AdventureDatabase;
import net.sourceforge.kolmafia.preferences.Preferences;

public class HellsBellChoirManager {
  private static final Pattern CHOIR_PATTERN =
      Pattern.compile("<div id=\"hb\" data-value=\"(\\d+)\"");

  private static final Pattern CHAT_COMMAND_PATTERN =
      Pattern.compile("^/hellsbells(?:\\s+(\\S+))?\\s*$");

  private static final Pattern BINARY_BELLS_PATTERN = Pattern.compile("[01]{7}");

  private static final Pattern DECIMAL_BELLS_PATTERN = Pattern.compile("\\d{1,3}");

  private HellsBellChoirManager() {}

  public static MonsterData getDemonReplacement(
      final KoLAdventure location, final String binaryString) {
    if (location == null) {
      return MonsterData.NO_MONSTER;
    }

    List<MonsterData> monsters =
        AdventureDatabase.getEncounterableMonsters(location.getAdventureName());
    if (monsters.isEmpty()) {
      return MonsterData.NO_MONSTER;
    }

    int locationId = location.getAdventureNumber();
    List<HashedMonster> sorted = new ArrayList<>();

    for (MonsterData monster : monsters) {
      String input = "hellsbells:" + locationId + ":" + monster.getId();
      sorted.add(new HashedMonster(md5Hex(input), monster));
    }

    sorted.sort(Comparator.comparing(HashedMonster::hash));

    int value = Integer.parseInt(binaryString.substring(0, 4), 2);
    return sorted.get(value % sorted.size()).monster();
  }

  private static String md5Hex(final String input) {
    try {
      MessageDigest digest = MessageDigest.getInstance("MD5");
      byte[] bytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(bytes);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private record HashedMonster(String hash, MonsterData monster) {}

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

    if (bells >= 0 && bells < 128) {
      setBells(bells);
    }
  }

  public static void setBells(final int bells) {
    Preferences.setString(
        "hellsBellChoirBells",
        String.format("%7s", Integer.toBinaryString(bells)).replace(' ', '0'));
  }
}
