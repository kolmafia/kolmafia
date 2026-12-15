package net.sourceforge.kolmafia.webui;

import static internal.helpers.Networking.html;
import static internal.helpers.Player.withChoice;
import static internal.helpers.Player.withFight;
import static internal.helpers.Player.withNextMonster;
import static internal.helpers.Player.withProperty;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;

import internal.helpers.Cleanups;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.RequestEditorKit;
import net.sourceforge.kolmafia.objectpool.SkillPool;
import net.sourceforge.kolmafia.persistence.SkillDatabase;
import net.sourceforge.kolmafia.preferences.Preferences;
import net.sourceforge.kolmafia.request.FightRequest;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class StationaryButtonDecoratorTest {
  @BeforeAll
  public static void beforeAll() {
    KoLCharacter.reset("StationaryButtonDecoratorTest");
  }

  @BeforeEach
  public void beforeEach() {
    Preferences.reset("StationaryButtonDecoratorTest");
  }

  @Nested
  class ActionName {
    @Test
    void dartSkillsArePrettified() {
      var cleanups =
          new Cleanups(withProperty("_currentDartboard", ""), withProperty("_dartsLeft", 0));
      try (cleanups) {
        String responseText = html("request/test_fight_dartboard.html");

        FightRequest.parseDartboard(responseText);
        assertEquals(
            "7513:torso,7514:butt,7515:horn,7516:tail,7517:leg,7518:arm",
            Preferences.getString("_currentDartboard"));

        assertEquals("Darts: Throw at %part1", SkillDatabase.getSkillName(SkillPool.DART_PART1));
        assertEquals(
            "Darts: Throw at torso", SkillDatabase.getPrettySkillName(SkillPool.DART_PART1));
        assertEquals("darts: throw at torso", StationaryButtonDecorator.getActionName("7513"));

        assertEquals("Darts: Throw at %part2", SkillDatabase.getSkillName(SkillPool.DART_PART2));
        assertEquals(
            "Darts: Throw at butt", SkillDatabase.getPrettySkillName(SkillPool.DART_PART2));
        assertEquals("darts: throw at butt", StationaryButtonDecorator.getActionName("7514"));

        assertEquals("Darts: Throw at %part3", SkillDatabase.getSkillName(SkillPool.DART_PART3));
        assertEquals(
            "Darts: Throw at horn", SkillDatabase.getPrettySkillName(SkillPool.DART_PART3));
        assertEquals("darts: throw at horn", StationaryButtonDecorator.getActionName("7515"));

        assertEquals("Darts: Throw at %part4", SkillDatabase.getSkillName(SkillPool.DART_PART4));
        assertEquals(
            "Darts: Throw at tail", SkillDatabase.getPrettySkillName(SkillPool.DART_PART4));
        assertEquals("darts: throw at tail", StationaryButtonDecorator.getActionName("7516"));

        assertEquals("Darts: Throw at %part5", SkillDatabase.getSkillName(SkillPool.DART_PART5));
        assertEquals("Darts: Throw at leg", SkillDatabase.getPrettySkillName(SkillPool.DART_PART5));
        assertEquals("darts: throw at leg", StationaryButtonDecorator.getActionName("7517"));

        assertEquals("Darts: Throw at %part6", SkillDatabase.getSkillName(SkillPool.DART_PART6));
        assertEquals("Darts: Throw at arm", SkillDatabase.getPrettySkillName(SkillPool.DART_PART6));
        assertEquals("darts: throw at arm", StationaryButtonDecorator.getActionName("7518"));

        assertEquals("Darts: Throw at %part7", SkillDatabase.getSkillName(SkillPool.DART_PART7));
        assertEquals(
            "Darts: Throw at %part7", SkillDatabase.getPrettySkillName(SkillPool.DART_PART7));

        assertEquals("Darts: Throw at %part8", SkillDatabase.getSkillName(SkillPool.DART_PART8));
        assertEquals(
            "Darts: Throw at %part8", SkillDatabase.getPrettySkillName(SkillPool.DART_PART8));
      }
    }

    @Test
    void zootomistSkillsArePrettified() {
      var cleanups =
          new Cleanups(
              withProperty("zootGraftedHandLeftFamiliar", 171),
              withProperty("zootGraftedHandRightFamiliar", 303),
              withProperty("zootGraftedFootLeftFamiliar", 307),
              withProperty("zootGraftedFootRightFamiliar", 311));
      try (cleanups) {
        assertEquals("Left %n Punch", SkillDatabase.getSkillName(SkillPool.LEFT_PUNCH));
        assertEquals(
            "Left Gelatinous Cubeling Punch",
            SkillDatabase.getPrettySkillName(SkillPool.LEFT_PUNCH));
        assertEquals(
            "left gelatinous cubeling punch", StationaryButtonDecorator.getActionName("7557"));

        assertEquals("Right %n Punch", SkillDatabase.getSkillName(SkillPool.RIGHT_PUNCH));
        assertEquals(
            "Right Burly Bodyguard Punch", SkillDatabase.getPrettySkillName(SkillPool.RIGHT_PUNCH));
        assertEquals(
            "right burly bodyguard punch", StationaryButtonDecorator.getActionName("7558"));

        assertEquals("Left %n Kick", SkillDatabase.getSkillName(SkillPool.LEFT_KICK));
        assertEquals(
            "Left Quantum Entangler Kick", SkillDatabase.getPrettySkillName(SkillPool.LEFT_KICK));
        assertEquals(
            "left quantum entangler kick", StationaryButtonDecorator.getActionName("7559"));

        assertEquals("Right %n Kick", SkillDatabase.getSkillName(SkillPool.RIGHT_KICK));
        assertEquals(
            "Right Significant Bit Kick", SkillDatabase.getPrettySkillName(SkillPool.RIGHT_KICK));
        assertEquals("right significant bit kick", StationaryButtonDecorator.getActionName("7560"));
      }
    }

    @Test
    void stealHeartIncludesCurrentHearts() {
      var cleanups =
          new Cleanups(
              withProperty("heartstoneLetters", "t"), withFight(), withNextMonster("oil cartel"));

      try (cleanups) {
        assertEquals(
            "Steal Monster's Heart: T -> TA",
            SkillDatabase.getPrettySkillName(SkillPool.STEAL_HEART));
        assertEquals(
            "steal monster's heart: t -> ta", StationaryButtonDecorator.getActionName("7585"));
      }
    }

    @Test
    void stealHeartRestartsWordWhenFull() {
      var cleanups =
          new Cleanups(
              withProperty("heartstoneLetters", "GONE"),
              withFight(),
              withNextMonster("oil cartel"));

      try (cleanups) {
        assertEquals(
            "Steal Monster's Heart: GONE -> A",
            SkillDatabase.getPrettySkillName(SkillPool.STEAL_HEART));
        assertEquals(
            "steal monster's heart: gone -> a", StationaryButtonDecorator.getActionName("7585"));
      }
    }
  }

  @Nested
  class ChoiceButtons {
    @Test
    void useTheForceButtonsHaveQuoteMarks() {
      var html = html("request/test_choice_use_the_force.html");
      var cleanups = new Cleanups(withChoice(1387, html));

      try (cleanups) {
        var buffer = new StringBuffer(html);
        RequestEditorKit.getFeatureRichHTML("choice.php?whichchoice=1387", buffer, false);
        var doc = Jsoup.parse(buffer.toString());
        var buttons = doc.select("#mafiabuttons input[type=button]");
        assertThat(buttons.size(), is(4));
        assertThat(buttons.get(0).attr("value"), is("auto"));
        assertThat(
            buttons.get(1).attr("value"), is("\"I am not the adventurer you are looking for.\""));
        assertThat(
            buttons.get(2).attr("value"), is("\"You will go find two friends and meet me here.\""));
        assertThat(
            buttons.get(3).attr("value"), is("\"You will drop your things and walk away.\""));
      }
    }

    @Test
    void optionsDiscriminatedByExtraFieldsEachGetAButton() {
      var html = html("request/test_campground_black_rose_garden.html");
      var cleanups = new Cleanups(withChoice(1637, html));

      try (cleanups) {
        var buffer = new StringBuffer(html);
        RequestEditorKit.getFeatureRichHTML("choice.php?whichchoice=1637", buffer, false);
        var doc = Jsoup.parse(buffer.toString());
        var buttons = doc.select("#mafiabuttons input[type=button]");

        // "auto", the six enabled POI forms and "Leave the garden".
        assertThat(buttons.size(), is(8));
        assertThat(buttons.get(0).attr("value"), is("auto"));
        assertThat(buttons.get(7).attr("value"), is("Leave the garden"));
        assertThat(
            buttons.get(1).attr("value"), is("Fight giant flamingo statue at position 18,10"));
        assertThat(
            buttons.get(1).attr("onClick"),
            containsString("&option=1&pwd=&rgpoi=0&rgx=18&rgy=10&rgf=0"));
      }
    }
  }

  @Nested
  class ServerCombatBar {
    @Test
    void builtCombatBarHidesItselfInsideAnIframe() {
      var html = html("request/test_choice_use_the_force.html");
      var cleanups =
          new Cleanups(withProperty("serverAddsCustomCombat", true), withChoice(1387, html));

      try (cleanups) {
        var buffer = new StringBuffer(html);
        StationaryButtonDecorator.decorate("choice.php?whichchoice=1387", buffer);
        var doc = Jsoup.parse(buffer.toString());

        assertThat(doc.select("#topbar").size(), is(1));
        var script = doc.body().child(0);
        assertThat(script.tagName(), is("script"));
        assertThat(script.data(), containsString("window.frameElement"));
        assertThat(script.data(), containsString("#topbar"));
      }
    }
  }
}
