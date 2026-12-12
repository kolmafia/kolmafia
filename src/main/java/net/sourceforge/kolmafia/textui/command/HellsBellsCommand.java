package net.sourceforge.kolmafia.textui.command;

import java.util.List;
import net.sourceforge.kolmafia.KoLConstants.MafiaState;
import net.sourceforge.kolmafia.KoLmafia;
import net.sourceforge.kolmafia.RequestLogger;
import net.sourceforge.kolmafia.RequestThread;
import net.sourceforge.kolmafia.objectpool.ItemPool;
import net.sourceforge.kolmafia.preferences.Preferences;
import net.sourceforge.kolmafia.request.CampgroundRequest;
import net.sourceforge.kolmafia.session.ChoiceManager;

public class HellsBellsCommand extends AbstractCommand {
  private enum Passive {
    NONE("0000", "No effect"),
    MUSCLE("0001", "Muscle substats", "muscle", "mus", "veiny"),
    MYSTICALITY("0010", "Mysticality substats", "mysticality", "mys", "myst", "progressive"),
    MOXIE("0011", "Moxie substats", "moxie", "mox", "graceful"),
    STATS("0100", "All substats", "stats", "substats", "allstats", "undiminished"),
    HP("0101", "Restore 10 HP", "hp", "health", "blooded"),
    MP("0110", "Restore 10 MP", "mp", "mana", "unnatural"),
    HPMP("0111", "Restore 5 HP/MP", "hpmp", "hp/mp", "both", "polychromatic"),
    MEAT("1000", "10 Meat", "meat", "miser"),
    FAMILIAR("1001", "Familiar experience", "familiar", "fam", "familiarxp", "sympathetic"),
    PHYSICAL("1010", "Passive physical damage", "physical", "phys", "funereal"),
    HOT("1011", "Passive hot damage", "hot", "roasted"),
    COLD("1100", "Passive cold damage", "cold", "chilling"),
    SPOOKY("1101", "Passive spooky damage", "spooky", "haunting"),
    STENCH("1110", "Passive stench damage", "stench", "revolting"),
    SLEAZE("1111", "Passive sleaze damage", "sleaze", "irredeemable");

    private final String bits;
    private final String description;
    private final List<String> names;

    Passive(final String bits, final String description, final String... names) {
      this.bits = bits;
      this.description = description;
      this.names = List.of(names);
    }

    static Passive find(final String name) {
      for (var passive : values()) {
        if (passive.names.contains(name.toLowerCase())) {
          return passive;
        }
      }
      return null;
    }

    static Passive fromBits(final String bits) {
      for (var passive : values()) {
        if (passive.bits.equals(bits)) {
          return passive;
        }
      }
      return NONE;
    }
  }

  private enum Demon {
    NONE("000", "No demon"),
    KNIFE_FACED(
        "001", "knife-faced demon", "knife", "knifefaced", "knife-faced", "scaler", "sharp"),
    VIBRATING("010", "vibrating demon", "vibrating", "free", "tremolo"),
    COLLECTOR("011", "collector demon", "collector", "refract", "gaudy"),
    BOOZEHOUND("100", "boozehound demon", "boozehound", "booze", "unsteady"),
    ABDOMINOUS("101", "abdominous demon", "abdominous", "food", "bloated"),
    OVERDRESSED("110", "overdressed demon", "overdressed", "outfit", "muffled"),
    ATTENTIVE("111", "attentive demon", "attentive", "sunglasses", "anticipatory");

    private final String bits;
    private final String description;
    private final List<String> names;

    Demon(final String bits, final String description, final String... names) {
      this.bits = bits;
      this.description = description;
      this.names = List.of(names);
    }

    static Demon find(final String name) {
      for (var demon : values()) {
        if (demon.names.contains(name.toLowerCase())) {
          return demon;
        }
      }
      return null;
    }

    static Demon fromBits(final String bits) {
      for (var demon : values()) {
        if (demon.bits.equals(bits)) {
          return demon;
        }
      }
      return NONE;
    }
  }

  public HellsBellsCommand() {
    this.usage =
        " [<passive>] [<demon>] - configure your Hell's Bell Choir\n"
            + "Passives: none, muscle, mysticality, moxie, stats, hp, mp, hpmp, meat, familiar, physical, hot, cold, spooky, stench, sleaze\n"
            + "Demons: none, knife, vibrating, collector, boozehound, abdominous, overdressed, attentive\n"
            + "Use \"none none\" to clear both";
  }

  @Override
  public void run(final String cmd, final String parameters) {
    var workshedItem = CampgroundRequest.getCurrentWorkshedItem();
    if (workshedItem == null || workshedItem.getItemId() != ItemPool.HELLS_BELL_CHOIR) {
      KoLmafia.updateDisplay(MafiaState.ERROR, "You do not have a Hell's Bell Choir installed.");
      return;
    }

    String trimmed = parameters.trim();
    String[] args = trimmed.isEmpty() ? new String[0] : trimmed.split("\\s+");

    if (args.length > 2) {
      KoLmafia.updateDisplay(MafiaState.ERROR, "Too many Hell's Bell Choir options.");
      printUsage();
      return;
    }

    Passive passive = null;
    Demon demon = null;
    int noneCount = 0;

    for (var arg : args) {
      if (arg.equalsIgnoreCase("none")) {
        noneCount++;
        continue;
      }

      Passive newPassive = Passive.find(arg);
      Demon newDemon = Demon.find(arg);

      if (newPassive == null && newDemon == null) {
        KoLmafia.updateDisplay(MafiaState.ERROR, "Unknown Hell's Bell Choir option: " + arg);
        printUsage();
        return;
      }

      if (newPassive != null) {
        if (passive != null) {
          KoLmafia.updateDisplay(MafiaState.ERROR, "You can only specify one passive.");
          printUsage();
          return;
        }
        passive = newPassive;
      }

      if (newDemon != null) {
        if (demon != null) {
          KoLmafia.updateDisplay(MafiaState.ERROR, "You can only specify one demon.");
          printUsage();
          return;
        }
        demon = newDemon;
      }
    }

    for (int i = 0; i < noneCount; i++) {
      if (passive == null) {
        passive = Passive.NONE;
      } else if (demon == null) {
        demon = Demon.NONE;
      } else {
        KoLmafia.updateDisplay(MafiaState.ERROR, "Too many Hell's Bell Choir options.");
        printUsage();
        return;
      }
    }

    String current = getCurrentBells();
    String newBells =
        (passive != null ? passive.bits : current.substring(0, 4))
            + (demon != null ? demon.bits : current.substring(4));

    if (!newBells.equals(current)) {
      RequestThread.postRequest(new CampgroundRequest("workshed"));
      ChoiceManager.processChoiceAdventure(1, "bells=" + Integer.parseInt(newBells, 2), true);

      current = getCurrentBells();
      if (!current.equals(newBells)) {
        KoLmafia.updateDisplay(
            MafiaState.ERROR, "Could not set Hell's Bell Choir to " + newBells + ".");
      }
    }

    printCurrentBells(current);
  }

  private void printUsage() {
    RequestLogger.printLine("Usage: hellsbells" + this.usage);
  }

  private static String getCurrentBells() {
    String bells = Preferences.getString("hellsBellChoirBells");
    return bells.matches("[01]{7}") ? bells : "0000000";
  }

  private static void printCurrentBells(final String bells) {
    Passive passive = Passive.fromBits(bells.substring(0, 4));
    Demon demon = Demon.fromBits(bells.substring(4));

    RequestLogger.printLine(
        "Hell's Bells: " + bells + " (" + passive.description + " / " + demon.description + ")");
  }
}
