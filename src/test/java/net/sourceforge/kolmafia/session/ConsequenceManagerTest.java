package net.sourceforge.kolmafia.session;

import static internal.helpers.Networking.html;
import static internal.helpers.Player.withProperty;
import static internal.matchers.Preference.isSetTo;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;

import internal.helpers.Cleanups;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.ModifierType;
import net.sourceforge.kolmafia.modifiers.DoubleModifier;
import net.sourceforge.kolmafia.modifiers.StringModifier;
import net.sourceforge.kolmafia.objectpool.EffectPool;
import net.sourceforge.kolmafia.objectpool.ItemPool;
import net.sourceforge.kolmafia.persistence.EffectDatabase;
import net.sourceforge.kolmafia.persistence.ItemDatabase;
import net.sourceforge.kolmafia.persistence.ModifierDatabase;
import net.sourceforge.kolmafia.preferences.Preferences;
import net.sourceforge.kolmafia.request.GenericRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

public class ConsequenceManagerTest {
  @BeforeEach
  public void beforeEach() {
    KoLCharacter.reset("ConsequenceManager");
    Preferences.reset("ConsequenceManager");
  }

  @Nested
  class IntegerPreferences {
    @Test
    void canParseDescItemIntegerPreference() {
      var cleanups = new Cleanups(withProperty("boneAbacusVictories", "0"));

      try (cleanups) {
        var descid = ItemDatabase.getDescriptionId(ItemPool.BONE_ABACUS);
        var responseText = html("request/test_consequences_bone_abacus.html");

        // You have defeated 1,000 opponents while holding this abacus.
        var has = ConsequenceManager.parseItemDesc(descid, responseText);
        assertThat(has, is(true));
        assertThat("boneAbacusVictories", isSetTo("1000"));
      }
    }

    @Test
    void canParseDescItemNoConsequence() {
      var descid = ItemDatabase.getDescriptionId(ItemPool.SEAL_CLUB);
      var has = ConsequenceManager.parseItemDesc(descid, "");
      assertThat(has, is(false));
    }

    @Test
    public void canParseQuestLogIntegerPreference() {
      var cleanups = new Cleanups(withProperty("elfGratitude", "0"));

      try (cleanups) {
        var request = new GenericRequest("questlog.php?which=3");
        request.responseText = html("request/test_consequences_elf_gratitude.html");

        // You earned 10,000 Elf Gratitude during Crimbo 2022.
        QuestManager.handleQuestChange(request);
        assertThat("elfGratitude", isSetTo("10000"));
      }
    }
  }

  @Nested
  class MonkeyPaw {
    @Test
    public void canParsePoint() {
      var cleanups = new Cleanups(withProperty("monkeyPointMonster", ""));

      try (cleanups) {
        var descid = ItemDatabase.getDescriptionId(ItemPool.CURSED_MONKEY_PAW);
        var responseText = html("request/test_consequences_cursed_monkey_point.html");

        ConsequenceManager.parseItemDesc(descid, responseText);
        assertThat("monkeyPointMonster", isSetTo("BRICKO ooze"));
      }
    }

    @Test
    public void canParsePointWithBanish() {
      var cleanups = new Cleanups(withProperty("monkeyPointMonster", ""));

      try (cleanups) {
        var descid = ItemDatabase.getDescriptionId(ItemPool.CURSED_MONKEY_PAW);
        var responseText = html("request/test_consequences_cursed_monkey_point_banish.html");

        ConsequenceManager.parseItemDesc(descid, responseText);
        assertThat("monkeyPointMonster", isSetTo("BRICKO ooze"));
      }
    }
  }

  @Test
  public void canParseCitizenOfAZone() {
    var cleanups = new Cleanups(withProperty("_citizenZone"), withProperty("_citizenZoneMods"));

    try (cleanups) {
      var descid = EffectDatabase.getDescriptionId(EffectPool.CITIZEN_OF_A_ZONE);
      var responseText = html("request/test_desc_effect_citizen_of_a_zone.html");

      ConsequenceManager.parseEffectDesc(descid, responseText);
      assertThat(Preferences.getString("_citizenZone"), equalTo("A Mob of Zeppelin Protesters"));
      assertThat(
          Preferences.getString("_citizenZoneMods"),
          equalTo(
              "Hot Resistance: +4, Cold Resistance: +4, Sleaze Resistance: +4, Stench Resistance: +4, Spooky Resistance: +4, Sleaze Damage: +10, Sleaze Spell Damage: +10, Muscle: +10"));
    }
  }

  @Test
  public void canParseCircadianRhythms() {
    var cleanups = new Cleanups(withProperty("_circadianRhythmsPhylum"));

    try (cleanups) {
      var descid = EffectDatabase.getDescriptionId(EffectPool.RECALLING_CIRCADIAN_RHYTHMS);
      var responseText = html("request/test_desc_effect_circadian.html");

      ConsequenceManager.parseEffectDesc(descid, responseText);
      assertThat(Preferences.getString("_circadianRhythmsPhylum"), equalTo("elemental"));
    }
  }

  @Nested
  public class LedCandleMode {
    @ParameterizedTest
    @ValueSource(strings = {"disco", "ultraviolet", "reading"})
    public void canParseNormal(String type) {
      var cleanups = new Cleanups(withProperty("ledCandleMode"));

      try (cleanups) {
        var descid = ItemDatabase.getDescriptionId(ItemPool.LED_CANDLE);
        var responseText = html("request/test_desc_item_led_candle_" + type + ".html");

        ConsequenceManager.parseItemDesc(descid, responseText);
        assertThat(Preferences.getString("ledCandleMode"), equalTo(type));
      }
    }

    @Test
    public void trimsExtraSpacesForRedLight() {
      var cleanups = new Cleanups(withProperty("ledCandleMode"));

      try (cleanups) {
        var descid = ItemDatabase.getDescriptionId(ItemPool.LED_CANDLE);
        var responseText = html("request/test_desc_item_led_candle_red_light.html");

        ConsequenceManager.parseItemDesc(descid, responseText);
        assertThat(Preferences.getString("ledCandleMode"), equalTo("red light"));
      }
    }
  }

  @Test
  public void canParseSavageBeast() {
    var cleanups = new Cleanups(withProperty("_savageBeastMods"));

    try (cleanups) {
      var descId = EffectDatabase.getDescriptionId(EffectPool.SAVAGE_BEAST);
      var responseText = html("request/test_desc_effect_savage_beast.html");

      ConsequenceManager.parseEffectDesc(descId, responseText);
      assertThat(
          Preferences.getString("_savageBeastMods"),
          equalTo(
              "Combat Rate: +25, Muscle Percent: 100, Maximum HP Percent: 100, Mysticality Percent: 100, Hot Resistance: 6, Cold Resistance: 6, Stench Resistance: 6, Sleaze Resistance: 6, Spooky Resistance: 6, Item Drop: 75, Monster Level: 50, Moxie Percent: 100, Initiative: 200, Meat Drop: 150, HP Regen Min: 1, HP Regen Max: 1"));
    }
  }

  @Test
  void canParseCrudeSculpture() {
    var cleanups = new Cleanups(withProperty("crudeMonster", ""));

    try (cleanups) {
      var descid = ItemDatabase.getDescriptionId(ItemPool.CRUDE_SCULPTURE);
      var responseText = html("request/test_desc_item_crude_sculpture.html");

      ConsequenceManager.parseItemDesc(descid, responseText);
      assertThat("crudeMonster", isSetTo("factory worker (male)"));
    }
  }

  @Nested
  class RomanCandelabra {
    @Test
    void unused() {
      var cleanups =
          new Cleanups(
              withProperty("romanCandelabraRedCasts", 1),
              withProperty("romanCandelabraBlueCasts", 1),
              withProperty("romanCandelabraYellowCasts", 1),
              withProperty("romanCandelabraGreenCasts", 1),
              withProperty("romanCandelabraPurpleCasts", 1));

      try (cleanups) {
        var descid = ItemDatabase.getDescriptionId(ItemPool.ROMAN_CANDELABRA);
        var responseText = html("request/test_desc_item_roman_candelabra.html");

        ConsequenceManager.parseItemDesc(descid, responseText);
        assertThat("romanCandelabraRedCasts", isSetTo(0));
        assertThat("romanCandelabraBlueCasts", isSetTo(0));
        assertThat("romanCandelabraYellowCasts", isSetTo(0));
        assertThat("romanCandelabraGreenCasts", isSetTo(0));
        assertThat("romanCandelabraPurpleCasts", isSetTo(0));
      }
    }

    @Test
    void lightlyUsed() {
      var cleanups =
          new Cleanups(
              withProperty("romanCandelabraRedCasts", 0),
              withProperty("romanCandelabraBlueCasts", 0),
              withProperty("romanCandelabraYellowCasts", 0),
              withProperty("romanCandelabraGreenCasts", 0),
              withProperty("romanCandelabraPurpleCasts", 0));

      try (cleanups) {
        var descid = ItemDatabase.getDescriptionId(ItemPool.ROMAN_CANDELABRA);
        var responseText = html("request/test_desc_item_roman_candelabra_used.html");

        ConsequenceManager.parseItemDesc(descid, responseText);
        assertThat("romanCandelabraRedCasts", isSetTo(1));
        assertThat("romanCandelabraBlueCasts", isSetTo(1));
        assertThat("romanCandelabraYellowCasts", isSetTo(2));
        assertThat("romanCandelabraGreenCasts", isSetTo(1));
        assertThat("romanCandelabraPurpleCasts", isSetTo(2));
      }
    }
  }

  @Test
  void parsesKgb() {
    var descid = ItemDatabase.getDescriptionId(ItemPool.KREMLIN_BRIEFCASE);
    var responseText = html("request/test_consequences_kgb_adv.html");

    assertThat(ConsequenceManager.parseItemDesc(descid, responseText), is(true));
    assertThat(
        ModifierDatabase.getNumericModifier(
            ModifierType.ITEM, ItemPool.KREMLIN_BRIEFCASE, DoubleModifier.ADVENTURES),
        equalTo(5.0));
    assertThat(
        ModifierDatabase.getStringModifier(
            ModifierType.ITEM,
            ItemPool.KREMLIN_BRIEFCASE,
            StringModifier.CONDITIONAL_SKILL_EQUIPPED),
        equalTo("KGB tranquilizer dart"));
  }

  @Test
  void parsesBaseballDiamond() {
    var descid = ItemDatabase.getDescriptionId(ItemPool.BASEBALL_DIAMOND);
    var responseText = html("request/test_desc_item_baseball_diamond_mods.html");

    assertThat(ConsequenceManager.parseItemDesc(descid, responseText), is(true));
    assertThat(
        ModifierDatabase.getNumericModifier(
            ModifierType.ITEM, ItemPool.BASEBALL_DIAMOND, DoubleModifier.WEAPON_DAMAGE),
        equalTo(20.0));
    assertThat(
        ModifierDatabase.getNumericModifier(
            ModifierType.ITEM, ItemPool.BASEBALL_DIAMOND, DoubleModifier.HOT_DAMAGE),
        equalTo(10.0));
  }

  @ParameterizedTest
  @CsvSource({
    "Acheron, SPOOKY_RESISTANCE, 16",
    "Cocytus, STENCH_RESISTANCE, 11",
    "Lethe, SLEAZE_RESISTANCE, 8",
    "Pyriphlegethon, HOT_RESISTANCE, 19",
    "Styx, COLD_RESISTANCE, 7",
  })
  void parsesTubWaters(String river, DoubleModifier modifier, int resistance) {
    var pref = "watersOf" + river;
    var cleanups = new Cleanups(withProperty(pref));

    try (cleanups) {
      int effectId = EffectDatabase.getEffectId("Waters of " + river);
      var descId = EffectDatabase.getDescriptionId(effectId);
      var responseText =
          html("request/test_desc_effect_waters_of_" + river.toLowerCase() + ".html");

      ConsequenceManager.parseEffectDesc(descId, responseText);
      assertThat(pref, isSetTo(resistance));
      assertThat(
          ModifierDatabase.getNumericModifier(ModifierType.EFFECT, effectId, modifier),
          equalTo((double) resistance));
    }
  }
}
