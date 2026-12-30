package net.sourceforge.kolmafia.request.coinmaster.shop;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.sourceforge.kolmafia.CoinmasterData;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.objectpool.SkillPool;
import net.sourceforge.kolmafia.utilities.StringUtilities;

public abstract class StillRequest extends CoinMasterShopRequest {
  public static final String master = "Nash Crosby's Still";
  public static final String SHOPID = "still";

  public static final CoinmasterData DATA =
      new CoinmasterData(master, SHOPID, StillRequest.class)
          .withNewShopRowFields(master, SHOPID)
          .withAccessible(StillRequest::accessible)
          .withCanBuy(StillRequest::canBuy)
          .withCanBuyItem(StillRequest::canBuyItem)
          .withVisitShop(StillRequest::visitShop);

  private static final Pattern STILLS_PATTERN = Pattern.compile("with (\\d+) bright");

  public static String accessible() {
    if (!KoLCharacter.isMoxieClass()) {
      return "Only moxie classes can use the Still.";
    }
    // Pete's still is in his campsite
    if (KoLCharacter.isSneakyPete() && KoLCharacter.hasSkill(SkillPool.MIXOLOGIST)) {
      return null;
    }
    // otherwise, moxie classes may use the still in their guild
    if (KoLCharacter.hasSkill(SkillPool.SUPER_COCKTAIL) && KoLCharacter.getGuildStoreOpen()) {
      return null;
    }
    return "You do not have access to Nash Crosby's Still.";
  }

  private static String canBuy() {
    if (KoLCharacter.stillsAvailable == 0) {
      return "You have no Still uses remaining.";
    }
    return null;
  }

  private static Boolean canBuyItem(final Integer itemId) {
    return KoLCharacter.stillsAvailable != 0 && DATA.availableItem(itemId);
  }

  public static void visitShop(final String responseText) {
    Matcher matcher = STILLS_PATTERN.matcher(responseText);
    int count = matcher.find() ? StringUtilities.parseInt(matcher.group(1)) : 0;
    KoLCharacter.setStillsAvailable(count);
  }
}
