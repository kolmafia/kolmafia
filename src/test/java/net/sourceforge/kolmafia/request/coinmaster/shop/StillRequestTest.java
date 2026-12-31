package net.sourceforge.kolmafia.request.coinmaster.shop;

import static internal.helpers.Networking.html;
import static internal.helpers.Player.withAscensions;
import static internal.helpers.Player.withClass;
import static internal.helpers.Player.withItem;
import static internal.helpers.Player.withPath;
import static internal.helpers.Player.withProperty;
import static internal.helpers.Player.withSkill;
import static internal.helpers.Player.withStillsAvailable;
import static internal.matchers.Item.isInInventory;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import internal.helpers.Cleanups;
import net.sourceforge.kolmafia.AscensionClass;
import net.sourceforge.kolmafia.AscensionPath.Path;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.persistence.ItemDatabase;
import net.sourceforge.kolmafia.shop.ShopRequest;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class StillRequestTest {
  @BeforeAll
  public static void beforeAll() {
    KoLCharacter.reset("StillRequestTest");
  }

  @Test
  void accessibleRequiresMoxieSkillAndGuild() {
    var cleanups =
        new Cleanups(
            withClass(AscensionClass.DISCO_BANDIT),
            withSkill("Superhuman Cocktailcrafting"),
            withAscensions(10),
            withProperty("lastGuildStoreOpen", 10));

    try (cleanups) {
      assertThat(StillRequest.DATA.accessible(), is(nullValue()));
    }
  }

  @Test
  void accessibleRejectsNonMoxieClasses() {
    var cleanups =
        new Cleanups(
            withClass(AscensionClass.SEAL_CLUBBER),
            withSkill("Superhuman Cocktailcrafting"),
            withAscensions(10),
            withProperty("lastGuildStoreOpen", 10));

    try (cleanups) {
      assertThat(StillRequest.DATA.accessible(), is(notNullValue()));
    }
  }

  @Test
  void accessibleAllowsSneakyPeteWithMixologist() {
    var cleanups =
        new Cleanups(
            withClass(AscensionClass.AVATAR_OF_SNEAKY_PETE),
            withPath(Path.AVATAR_OF_SNEAKY_PETE),
            withSkill("Mixologist"));

    try (cleanups) {
      assertThat(StillRequest.DATA.accessible(), is(nullValue()));
    }
  }

  @Test
  void cannotBuyWithoutStillsRemaining() {
    var cleanups =
        new Cleanups(
            withClass(AscensionClass.DISCO_BANDIT),
            withSkill("Superhuman Cocktailcrafting"),
            withAscensions(10),
            withProperty("lastGuildStoreOpen", 10),
            withStillsAvailable(0));
    int itemId = ItemDatabase.getItemId("bottle of Definit");

    try (cleanups) {
      KoLCharacter.setStillsAvailable(0);
      assertThat(StillRequest.DATA.canBuy(), is("You have no Still uses remaining."));
      assertThat(StillRequest.DATA.canBuyItem(itemId), is(false));
    }
  }

  @Test
  void canBuyWithStillsRemaining() {
    var cleanups =
        new Cleanups(
            withClass(AscensionClass.DISCO_BANDIT),
            withSkill("Superhuman Cocktailcrafting"),
            withAscensions(10),
            withProperty("lastGuildStoreOpen", 10),
            withStillsAvailable(1));
    int itemId = ItemDatabase.getItemId("bottle of Definit");

    try (cleanups) {
      KoLCharacter.setStillsAvailable(1);
      assertThat(StillRequest.DATA.canBuy(), is(nullValue()));
      assertThat(StillRequest.DATA.canBuyItem(itemId), is(true));
    }
  }

  @Test
  void purchaseConsumesIngredientsAndDetectsLights() {
    var cleanups =
        new Cleanups(
            withItem("bottle of vodka", 2),
            withClass(AscensionClass.DISCO_BANDIT),
            withSkill("Superhuman Cocktailcrafting"),
            withAscensions(10),
            withProperty("lastGuildStoreOpen", 10));

    try (cleanups) {
      KoLCharacter.setStillsAvailable(10);
      String responseText = html("request/test_shop_still_8.html");
      String url = "shop.php?whichshop=still&action=buyitem&whichrow=270&quantity=1";

      ShopRequest.parseResponse(url, responseText);

      assertThat("bottle of vodka", isInInventory(1));
      assertThat(KoLCharacter.getStillsAvailable(), is(8));
    }
  }

  @Test
  void visitingTappedOutStillSetsStillsToZero() {
    var cleanups =
        new Cleanups(
            withClass(AscensionClass.DISCO_BANDIT),
            withSkill("Superhuman Cocktailcrafting"),
            withAscensions(10),
            withProperty("lastGuildStoreOpen", 10),
            withStillsAvailable(10));

    try (cleanups) {
      ShopRequest.parseResponse("shop.php?whichshop=still", html("request/test_shop_still_0.html"));

      assertThat(KoLCharacter.getStillsAvailable(), is(0));
    }
  }
}
