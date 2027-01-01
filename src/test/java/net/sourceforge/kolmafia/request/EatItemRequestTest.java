package net.sourceforge.kolmafia.request;

import static internal.helpers.Networking.getPostRequestBody;
import static internal.helpers.Networking.html;
import static internal.helpers.Player.*;
import static internal.matchers.Preference.isSetTo;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.core.StringContains.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import internal.helpers.Cleanups;
import internal.helpers.RequestLoggerOutput;
import internal.network.FakeHttpResponse;
import net.sourceforge.kolmafia.AdventureResult;
import net.sourceforge.kolmafia.AscensionClass;
import net.sourceforge.kolmafia.AscensionPath;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.KoLConstants;
import net.sourceforge.kolmafia.RequestThread;
import net.sourceforge.kolmafia.objectpool.ItemPool;
import net.sourceforge.kolmafia.objectpool.SkillPool;
import net.sourceforge.kolmafia.persistence.ItemDatabase;
import net.sourceforge.kolmafia.preferences.Preferences;
import net.sourceforge.kolmafia.session.InventoryManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class EatItemRequestTest {
  @BeforeEach
  public void beforeEach() {
    // Simulate logging out and back in again.
    KoLCharacter.reset("EatItemRequest");
    Preferences.reset("EatItemRequest");
  }

  @Nested
  class MilkOfMagnesium {
    private Cleanups cleanups = new Cleanups();

    @BeforeEach
    public void beforeEach() {
      cleanups.add(withItem(ItemPool.MILK_OF_MAGNESIUM));
      cleanups.add(withItem(ItemPool.TOMATO));
    }

    @AfterEach
    public void afterEach() {
      cleanups.close();
    }

    @Test
    void skipMilkNagIfAlreadyUsedToday() {
      assertFalse(Preferences.getBoolean("_milkOfMagnesiumUsed"));
      assertTrue(EatItemRequest.askAboutMilk("tomato", 1));
    }

    @Test
    void skipMilkNagIfAlreadyActive() {
      Preferences.setBoolean("milkOfMagnesiumActive", true);
      assertTrue(EatItemRequest.askAboutMilk("tomato", 1));
    }

    @Test
    void milkResponseSetsPreference() {
      assertFalse(Preferences.getBoolean("_milkOfMagnesiumUsed"));
      Preferences.setBoolean("milkOfMagnesiumActive", true);

      var req = new EatItemRequest(ItemPool.get(ItemPool.TOMATO));
      req.responseText = "Satisfied, you let loose a nasty magnesium-flavored belch.";
      req.processResults();

      assertFalse(Preferences.getBoolean("_milkOfMagnesiumUsed"));
      assertFalse(Preferences.getBoolean("milkOfMagnesiumActive"));
    }
  }

  @Nested
  class MiniKiwiAioli {
    @Test
    void aioliResponseSetsPreference() {
      RequestLoggerOutput.startStream();
      var cleanups = withProperty("miniKiwiAiolisUsed", 1);

      try (cleanups) {
        var req = new EatItemRequest(ItemPool.get(ItemPool.LEMON));
        req.responseText = html("request/test_eat_kiwi_aioli.html");
        req.processResults();

        assertEquals(0, Preferences.getInteger("miniKiwiAiolisUsed"));
        var text = RequestLoggerOutput.stopStream();
        assertThat(text, containsString("You used a mini kiwi aioli charge with your food"));
      }
    }
  }

  @Nested
  class Cookbookbat {
    @ParameterizedTest
    @CsvSource({
      "10991, pizzaOfLegendEaten",
      "10992, calzoneOfLegendEaten",
      "11000, deepDishOfLegendEaten"
    })
    public void canTrackCookbookbatFoodsSuccess(Integer itemId, String prefname) {
      var cleanups = withProperty(prefname, false);
      try (cleanups) {
        assertFalse(Preferences.getBoolean(prefname));
        var req = new EatItemRequest(ItemPool.get(itemId));
        req.responseText = "";
        req.processResults();
        assertTrue(Preferences.getBoolean(prefname));
      }
    }

    @ParameterizedTest
    @CsvSource({
      "10991, pizzaOfLegendEaten",
      "10992, calzoneOfLegendEaten",
      "11000, deepDishOfLegendEaten"
    })
    public void canTrackCookbookbatFoodsFailure(Integer itemId, String prefname) {
      var cleanups = withProperty(prefname, false);
      try (cleanups) {
        assertFalse(Preferences.getBoolean(prefname));
        var req = new EatItemRequest(ItemPool.get(itemId));
        req.responseText = "You may only eat one of those per lifetime";
        req.processResults();
        assertTrue(Preferences.getBoolean(prefname));
      }
    }

    @ParameterizedTest
    @CsvSource({
      "10991, pizzaOfLegendEaten",
      "10992, calzoneOfLegendEaten",
      "11000, deepDishOfLegendEaten"
    })
    public void canPredictCookbookbatFoodsLimit(Integer itemId, String prefname) {
      var cleanups = withProperty(prefname, false);
      try (cleanups) {
        assertEquals(1, EatItemRequest.maximumUses(itemId));
        Preferences.setBoolean(prefname, true);
        assertEquals(0, EatItemRequest.maximumUses(itemId));
      }
    }
  }

  @Nested
  class GhostPepper {
    @Test
    public void tracksSuccessfulConsumption() {
      var cleanups =
          new Cleanups(withProperty("ghostPepperTurnsLeft"), withItem(ItemPool.GHOST_PEPPER));
      try (cleanups) {
        var req = new EatItemRequest(ItemPool.get(ItemPool.GHOST_PEPPER));
        req.responseText = html("request/test_eat_ghost_pepper_success.html");
        req.processResults();
        assertThat("ghostPepperTurnsLeft", isSetTo(4));
        assertThat(InventoryManager.getCount(ItemPool.GHOST_PEPPER), is(0));
      }
    }

    @Test
    public void tracksUnsuccessfulConsumption() {
      var cleanups =
          new Cleanups(withProperty("ghostPepperTurnsLeft", 3), withItem(ItemPool.GHOST_PEPPER));
      try (cleanups) {
        var req = new EatItemRequest(ItemPool.get(ItemPool.GHOST_PEPPER));
        req.responseText = html("request/test_eat_ghost_pepper_failure.html");
        req.processResults();
        assertThat("ghostPepperTurnsLeft", isSetTo(3));
        assertThat(InventoryManager.getCount(ItemPool.GHOST_PEPPER), is(1));
      }
    }

    @Test
    public void guessesOldTimer() {
      var cleanups = withProperty("ghostPepperTurnsLeft", 0);
      try (cleanups) {
        var req = new EatItemRequest(ItemPool.get(ItemPool.GHOST_PEPPER));
        req.responseText = html("request/test_eat_ghost_pepper_failure.html");
        req.processResults();
        assertThat("ghostPepperTurnsLeft", isSetTo(4));
      }
    }

    @Test
    public void maximumUsesOneNormally() {
      var cleanups = withProperty("ghostPepperTurnsLeft", 0);
      try (cleanups) {
        var uses = EatItemRequest.maximumUses(ItemPool.GHOST_PEPPER);
        assertThat(uses, is(1));
      }
    }

    @Test
    public void maximumUsesZeroWhenTimerGoing() {
      var cleanups = withProperty("ghostPepperTurnsLeft", 1);
      try (cleanups) {
        var uses = EatItemRequest.maximumUses(ItemPool.GHOST_PEPPER);
        assertThat(uses, is(0));
      }
    }
  }

  @ParameterizedTest
  @CsvSource({
    "You're too full to eat that., false",
    "You slather the jelly all over your skin. You feel all stinky and bothered and you're sure nobody is coming near you. , true"
  })
  public void stenchJellySetsNCForcerFlag(String responseText, String result) {
    var cleanups = withProperty("noncombatForcerActive", false);
    try (cleanups) {
      var req = new EatItemRequest(ItemPool.get(ItemPool.STENCH_TOAST));
      req.responseText = responseText;
      req.processResults();
      assertThat("noncombatForcerActive", isSetTo(Boolean.parseBoolean(result)));
    }
  }

  @Nested
  class MaximumUses {
    @ParameterizedTest
    @CsvSource({
      ItemPool.CONSUMMATE_BAGEL + ", true",
      ItemPool.TOAST + ", false",
    })
    void jarlsbergOnlyAllowsCertainFood(final int itemId, final boolean allowed) {
      try (var _ =
          new Cleanups(
              withPath(AscensionPath.Path.AVATAR_OF_JARLSBERG),
              withClass(AscensionClass.AVATAR_OF_JARLSBERG),
              withFullness(0))) {
        assertThat(EatItemRequest.maximumUses(itemId), allowed ? greaterThan(0) : is(0));
        if (!allowed) {
          assertThat(EatItemRequest.limiter, is("its non-Jarlsbergian nature"));
        }
      }
    }

    @ParameterizedTest
    @CsvSource({
      ItemPool.STEEL_STOMACH + ", true",
      ItemPool.BOSS_BRAIN + ", true",
      ItemPool.TOAST + ", false",
    })
    void zombieOnlyAllowsCertainFood(final int itemId, final boolean allowed) {
      try (var _ =
          new Cleanups(
              withPath(AscensionPath.Path.ZOMBIE_SLAYER),
              withClass(AscensionClass.ZOMBIE_MASTER),
              withFullness(0))) {
        assertThat(EatItemRequest.maximumUses(itemId), allowed ? greaterThan(0) : is(0));
        if (!allowed) {
          assertThat(EatItemRequest.limiter, is("it not being a brain"));
        }
      }
    }

    @Test
    void vampyresCanOnlyEatBloodFood() {
      try (var _ =
          new Cleanups(
              withPath(AscensionPath.Path.DARK_GYFFTE),
              withClass(AscensionClass.VAMPYRE),
              withFullness(0))) {
        assertThat(DrinkItemRequest.maximumUses(ItemPool.BLOOD_SNOWCONE), is(5));
        assertThat(DrinkItemRequest.maximumUses(ItemPool.MAGICAL_SAUSAGE), is(23));
        assertThat(DrinkItemRequest.maximumUses(ItemPool.TOAST), is(0));
        assertThat(DrinkItemRequest.limiter, is("your lust for blood"));
      }
    }

    @Test
    void nonVampyresCannotEatBloodFood() {
      try (var _ = new Cleanups(withFullness(0))) {
        assertThat(DrinkItemRequest.maximumUses(ItemPool.BLOOD_SNOWCONE), is(0));
        assertThat(DrinkItemRequest.limiter, is("not being a Vampyre"));
      }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void nuclearAutumnLimitsFoodSizeToOne(final boolean inNA) {
      var cleanups = new Cleanups(withFullness(0));
      if (inNA) cleanups.add(withPath(AscensionPath.Path.NUCLEAR_AUTUMN));
      try (cleanups) {
        assertThat(EatItemRequest.maximumUses(ItemPool.TOAST), is(inNA ? 3 : 15));
        if (inNA) {
          assertThat(EatItemRequest.maximumUses(ItemPool.BROWSER_COOKIE), is(0));
          assertThat(DrinkItemRequest.limiter, is("your narrow, mutated throat"));
        }
      }
    }

    @Test
    void magicalSausagesDayLimited() {
      try (var _ = withProperty("_sausagesEaten", 3)) {
        assertThat(EatItemRequest.maximumUses(ItemPool.MAGICAL_SAUSAGE), is(20));
      }
    }

    @Test
    void cbbFoodsAreAscensionLimited() {
      try (var _ = withProperty("deepDishOfLegendEaten", true)) {
        assertThat(EatItemRequest.maximumUses(ItemPool.DEEP_DISH_OF_LEGEND), is(0));
        assertThat(EatItemRequest.limiter, is("lifetime limit"));
      }
    }
  }

  @Test
  void consumesLegendaryNoodles() {
    try (var _ =
        new Cleanups(
            withItem(ItemPool.TUBETTO_GELATTO),
            withFullness(1),
            withSpleenUse(0),
            withResponses(
                r -> {
                  var path = r.uri().getPath();
                  if (path.startsWith("/inv_eat.php")) {
                    return new FakeHttpResponse<>(
                        "<script type=\"text/javascript\">top.mainpane.document.location = \"choice.php?forceoption=0\";</script>");
                  }
                  if (path.startsWith("/choice.php")) {
                    if ("POST".equals(r.method())) {
                      var body = getPostRequestBody(r);
                      if (body.contains("option=1")) {
                        return new FakeHttpResponse<>(
                            html("request/test_choice_legendary_noodles_spleen.html"));
                      }
                    }
                    return new FakeHttpResponse<>(
                        html("request/test_choice_legendary_noodles.html"));
                  }
                  return null;
                }))) {
      var req = new EatItemRequest(ItemPool.get(ItemPool.TUBETTO_GELATTO));
      req.run();
      assertThat(KoLCharacter.getFullness(), is(2));
      // force refresh the choice.php, to make sure it doesn't double-count the fullness on page
      // refresh
      RequestThread.postRequest(new GenericRequest("choice.php?forcechoice=0"));
      assertThat(KoLCharacter.getFullness(), is(2));
      RequestThread.postRequest(new GenericRequest("choice.php?whichchoice=1599&option=1"));
      assertThat(KoLCharacter.getFullness(), is(1));
      assertThat(KoLCharacter.getSpleenUse(), is(1));
      assertThat("_legendaryNoodlesSpleen", isSetTo(true));
    }
  }

  @Test
  public void setsPreferenceForSpiceGhostConsumption() {
    var cleanups =
        new Cleanups(
            withClass(AscensionClass.PASTAMANCER), withProperty("_legendarySpiceGhostFood"));
    try (cleanups) {
      var req = new EatItemRequest(ItemPool.get(ItemPool.JUMPING_HORSERADISH));
      req.responseText = html("request/test_eat_spice_ghost.html");
      req.processResults();
      assertThat("_legendarySpiceGhostFood", isSetTo(true));
    }
  }

  @ParameterizedTest
  @CsvSource({"1,a dieting pill charge", "2,2 dieting pill charges"})
  void parsesDietingPillUse(int count, String logPhrase) {
    RequestLoggerOutput.startStream();
    var cleanups = withProperty("dietingPillCharges", 3);
    try (cleanups) {
      var req = new EatItemRequest(ItemPool.get(ItemPool.JUMPING_HORSERADISH, count));
      req.responseText = html("request/test_eat_dietingpill_x" + count + ".html");
      req.processResults();
      var text = RequestLoggerOutput.stopStream();
      assertThat("dietingPillCharges", isSetTo(3 - count));
      assertThat(text, containsString("You used " + logPhrase + " with your food"));
    }
  }

  @Nested
  class PartialConsumption {
    private static final int FOOD = ItemPool.get("wet stew").getItemId();
    private static final String EAT_FOOD = "inv_eat.php?whichitem=" + FOOD + "&quantity=";
    private static final String SEPARATOR = "<p><center><b>and then...</b></center></p>";
    private Cleanups cleanups;

    enum Refund {
      GLUTTONY,
      MAYODIOL
    }

    @BeforeEach
    void setUp() {
      cleanups = new Cleanups(withContinuationState(), withFullness(4), withItem(FOOD, 20));
    }

    @AfterEach
    void tearDown() {
      cleanups.close();
    }

    private String response(int food, String first, String second, boolean partial) {
      String image =
          "<center><img src=\"/images/itemimages/"
              + ItemDatabase.getImage(food)
              + "\" width=\"30\" height=\"30\"><br></center>";
      return "<center><table><tr><td>"
          + image
          + "<blockquote>"
          + first
          + "</blockquote>"
          + SEPARATOR
          + image
          + "<blockquote>"
          + second
          + "</blockquote>"
          + (partial
              ? SEPARATOR + image + "<blockquote>You're too full to eat that.</blockquote>"
              : "")
          + "</td></tr></table></center>";
    }

    @ParameterizedTest
    @CsvSource({"GLUTTONY,false", "MAYODIOL,false", "GLUTTONY,true"})
    void tracksPartialConsumptionWithRefund(Refund refund, boolean showFullness) {
      var food = ItemPool.get(FOOD);
      String fullness = showFullness ? "<center>You gain 6 Fullness.</center>" : "";
      String refundMessage =
          refund == Refund.GLUTTONY
              ? "You're so into gluttony that your tummy is adapted to huge meals."
              : "The Mayodiol kicks in and converts some of what you just ate into pure ethanol.";
      String first =
          "You eat the wet stew."
              + fullness
              + "<p>"
              + refundMessage
              + "</p>"
              + (showFullness ? "<center>You lose 1 Fullness.</center>" : "");
      String second = "You eat the wet stew." + fullness;

      cleanups.add(
          new Cleanups(
              withProperty("allowNegativeTally", true),
              withProperty("mayoInMouth", refund == Refund.MAYODIOL ? "Mayodiol" : ""),
              withProperty("_gluttonyEnthusiastUsed", false),
              withProperty("universalSeasoningActive", true),
              withNextResponse(200, response(FOOD, first, second, true))));
      if (refund == Refund.GLUTTONY) {
        cleanups.add(withSkill(SkillPool.GLUTTONY_ENTHUSIAST));
      }
      int initialTally = food.getCount(KoLConstants.tally);
      new GenericRequest(EAT_FOOD + 3).run();

      assertThat(KoLCharacter.getFullness(), is(15));
      assertThat(InventoryManager.getCount(food.getItemId()), is(18));
      assertThat(food.getCount(KoLConstants.tally), is(initialTally - 2));
      assertThat("_gluttonyEnthusiastUsed", isSetTo(refund == Refund.GLUTTONY));
      assertThat("mayoInMouth", isSetTo(""));
      assertThat("universalSeasoningActive", isSetTo(false));
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void tracksMultipleMayodiolRefunds(boolean partial, boolean showFullness) {
      String fullness =
          showFullness
              ? "<center>You gain 6 Fullness.</center><center>You lose 1 Fullness.</center>"
              : "";
      String serving =
          "You eat the wet stew."
              + "Your Mayo Minder beeps, reminding you to squirt some mayonnaise."
              + "The Mayodiol kicks in and converts some of what you just ate into pure ethanol."
              + fullness;
      cleanups.add(
          new Cleanups(
              withItem(ItemPool.MAYODIOL, 2),
              withProperty("mayoLevel", 0),
              withNextResponse(200, response(FOOD, serving, serving, partial))));
      int quantity = partial ? 3 : 2;
      new GenericRequest(EAT_FOOD + quantity).run();
      assertThat(KoLCharacter.getFullness(), is(14));
      assertThat(InventoryManager.getCount(FOOD), is(18));
      assertThat(InventoryManager.getCount(ItemPool.MAYODIOL), is(0));
    }

    @Test
    void doesNotConsumeFoodOrHelpersWhenRejected() {
      cleanups.add(
          new Cleanups(
              withProperty("mayoInMouth", "Mayodiol"),
              withProperty("universalSeasoningActive", true),
              withNextResponse(200, "You're too full to eat that.")));
      new GenericRequest(EAT_FOOD + 3).run();
      assertThat(KoLCharacter.getFullness(), is(10));
      assertThat(InventoryManager.getCount(FOOD), is(20));
      assertThat("mayoInMouth", isSetTo("Mayodiol"));
      assertThat("universalSeasoningActive", isSetTo(true));
      assertThat(UseItemRequest.lastUpdate, is("Consumption limit reached."));
    }

    @Test
    void tracksItemSpecificEffectsAfterPartialConsumption() {
      KoLCharacter.setFullness(11);
      String serving = "You eat some soybean futures.";
      cleanups.add(
          new Cleanups(
              withItem(ItemPool.SOYBEAN_FUTURES, 3),
              withProperty("soybeanFuturesEaten", 0),
              withNextResponse(200, response(ItemPool.SOYBEAN_FUTURES, serving, serving, true))));
      new GenericRequest("inv_eat.php?whichitem=" + ItemPool.SOYBEAN_FUTURES + "&quantity=3").run();
      assertThat(InventoryManager.getCount(ItemPool.SOYBEAN_FUTURES), is(1));
      assertThat("soybeanFuturesEaten", isSetTo(2));
    }
  }

  @Nested
  class GluttonyEnthusiast {
    private static final AdventureResult SIZE_SIX_FOOD = ItemPool.get("wet stew");

    @ParameterizedTest
    @CsvSource({"0,false", "1,false", "0,true", "1,true"})
    void tracksRefundAndFullness(int startingFullness, boolean showFullnessGain) {
      String gain = showFullnessGain ? "<center>You gain 6 Fullness.</center>" : "";
      String response =
          "<html><body>"
              + gain
              + "<p>You're so into gluttony that your tummy is adapted to huge meals.</p>"
              + (showFullnessGain ? "<center>You lose 1 Fullness.</center>" : "")
              + "</body></html>";
      try (var _ =
          new Cleanups(
              withContinuationState(),
              withFullness(startingFullness),
              withItem(SIZE_SIX_FOOD),
              withSkill(SkillPool.GLUTTONY_ENTHUSIAST),
              withProperty("_gluttonyEnthusiastUsed", false),
              withNextResponse(200, response))) {
        new EatItemRequest(SIZE_SIX_FOOD).run();
        assertThat("_gluttonyEnthusiastUsed", isSetTo(true));
        assertThat(KoLCharacter.getFullness(), is(startingFullness + 5));
      }
    }

    @Test
    void stillRequiresRoomForTheWholeFood() {
      try (var _ =
          new Cleanups(
              withFullness(10),
              withItem(SIZE_SIX_FOOD),
              withSkill(SkillPool.GLUTTONY_ENTHUSIAST),
              withProperty("_gluttonyEnthusiastUsed", false))) {
        assertThat(EatItemRequest.maximumUses(SIZE_SIX_FOOD.getItemId()), is(0));
      }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void tracksRestaurantConsumption(boolean showFullnessGain) {
      String gain = showFullnessGain ? "<center>You gain 6 Fullness.</center>" : "";
      String response =
          "<html><body><center>You gain 28 Adventures.</center>"
              + gain
              + "<p>You're so into gluttony that your tummy is adapted to huge meals.</p>"
              + (showFullnessGain ? "<center>You lose 1 Fullness.</center>" : "")
              + "</body></html>";
      try (var _ =
          new Cleanups(
              withFullness(0),
              withProperty("_gluttonyEnthusiastUsed", false),
              withNextResponse(200, response))) {
        new GenericRequest("cafe.php?cafeid=1&action=CONSUME%21&whichitem=3400").run();
        assertThat("_gluttonyEnthusiastUsed", isSetTo(true));
        assertThat(KoLCharacter.getFullness(), is(5));
      }
    }
  }
}
