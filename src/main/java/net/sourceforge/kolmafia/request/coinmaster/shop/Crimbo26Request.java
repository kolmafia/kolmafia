package net.sourceforge.kolmafia.request.coinmaster.shop;

import net.sourceforge.kolmafia.CoinmasterData;

public abstract class Crimbo26Request extends CoinMasterShopRequest {
  public static final String master = "A Demonic Store";
  public static final String SHOPID = "crimbo26";

  public static final CoinmasterData DATA =
      new CoinmasterData(master, "crimbo26", Crimbo26Request.class)
          .inZone("Crimbo26")
          .withNewShopRowFields(master, SHOPID);
}
