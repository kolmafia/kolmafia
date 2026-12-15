package net.sourceforge.kolmafia.session;

import static internal.helpers.Networking.assertPostRequest;
import static internal.helpers.Networking.getPostRequestBody;
import static internal.helpers.Networking.html;
import static internal.helpers.Player.withDay;
import static internal.helpers.Player.withHttpClientBuilder;
import static internal.helpers.Player.withMeat;
import static internal.helpers.Player.withNextResponse;
import static internal.helpers.Player.withProperty;
import static internal.helpers.Player.withSign;
import static internal.helpers.Player.withoutItem;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;

import internal.helpers.Cleanups;
import internal.network.FakeHttpClientBuilder;
import internal.network.FakeHttpResponse;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.sourceforge.kolmafia.AdventureResult;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.ZodiacSign;
import net.sourceforge.kolmafia.objectpool.ItemPool;
import net.sourceforge.kolmafia.persistence.CoinmastersDatabase;
import net.sourceforge.kolmafia.persistence.DateTimeManager;
import net.sourceforge.kolmafia.persistence.MallPriceDatabase;
import net.sourceforge.kolmafia.persistence.NPCStoreDatabase;
import net.sourceforge.kolmafia.preferences.Preferences;
import net.sourceforge.kolmafia.request.ApiRequest;
import net.sourceforge.kolmafia.request.CharPaneRequest;
import net.sourceforge.kolmafia.request.GenericRequest;
import net.sourceforge.kolmafia.request.MallPurchaseRequest;
import net.sourceforge.kolmafia.request.MallSearchRequest;
import net.sourceforge.kolmafia.request.PurchaseRequest;
import net.sourceforge.kolmafia.request.TransferItemRequest;
import net.sourceforge.kolmafia.textui.command.BuyCommand;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

public class MallPriceManagerTest {

  private static int nextShopId = 1;

  // MallPriceManager, MallPriceDatabase, and MallPurchaseRequest timestamp the
  // result of mall searches. They used to use System.currentTimeMillis() to
  // generate that, but, to enable testing, they now use a Clock object in
  // MallPriceManager to simulate that.
  //
  // We will mock a Clock object and direct MallPriceManager to use our
  // clock, over which we have complete control.

  private static final Clock clock = Mockito.mock(Clock.class);

  private static Cleanups mockClock() {
    var mocked = mockStatic(MallPriceManager.class, Mockito.CALLS_REAL_METHODS);
    mocked.when(MallPriceManager::getSystemClock).thenReturn(clock);
    return new Cleanups(mocked::close);
  }

  // MallPriceManager wants to use MallSearchRequest. We need a mock
  // version of that class which will not actually do network I/O.
  //
  // We need to be able to set its responseText and call processResults()
  // on it to convert the search results into a list of PurchaseRequests

  private static class MockMallSearchRequest extends MallSearchRequest {

    private String[] responseTexts = null;

    public MockMallSearchRequest(final int storeId) {
      super(storeId);
    }

    public MockMallSearchRequest(final String searchString, final int cheapestCount) {
      super(searchString, cheapestCount);
    }

    public MockMallSearchRequest(
        final String searchString, final int cheapestCount, final List<PurchaseRequest> results) {
      super(searchString, cheapestCount, results);
    }

    @Override
    public void setResponseTexts(String... responseTexts) {
      this.responseTexts = responseTexts;
    }

    @Override
    public void run() {
      // If the mall search response has multiple pages, KoLmafia will fetch
      // and parse them all
      if (this.responseTexts != null) {
        for (String responseText : this.responseTexts) {
          this.responseText = responseText;
          this.processResults();
        }
        return;
      }

      // Perhaps there is only a single page response
      if (this.responseText != null) {
        this.processResults();
      }
    }
  }

  private static Cleanups mockMallSearchRequest(MallSearchRequest request) {
    var mocked = mockStatic(MallPriceManager.class, Mockito.CALLS_REAL_METHODS);
    mocked.when(MallPriceManager::getSystemClock).thenReturn(clock);
    mocked
        .when(() -> MallPriceManager.newMallSearchRequest(anyString(), anyInt(), anyList()))
        .thenAnswer(
            invocation -> {
              Object[] arguments = invocation.getArguments();
              String searchString = (String) arguments[0];
              int cheapestCount = (int) arguments[1];
              @SuppressWarnings("unchecked")
              List<PurchaseRequest> results = (List<PurchaseRequest>) arguments[2];
              // Caller will supply empty results. If mocked request has
              // preloaded results, hand them over.
              results.addAll(request.getResults());
              request.setSearchString(searchString);
              request.setCheapestCount(cheapestCount);
              request.setResults(results);
              request.maybeUpdateMallPrice();
              return request;
            });
    return new Cleanups(mocked::close);
  }

  @BeforeAll
  public static void beforeAll() {
    KoLCharacter.reset("MallPriceManager");
    MallPriceManager.reset();
    MallPriceDatabase.reset();
    GenericRequest.sessionId = null;
    MallPriceDatabase.savePricesToFile = false;
  }

  @BeforeEach
  public void beforeEach() {
    Preferences.reset("MallPriceManager");
    CharPaneRequest.setCanInteract(true);
    KoLCharacter.setAvailableMeat(1_000_000);
    nextShopId = 1;
  }

  @AfterEach
  public void AfterEach() {
    MallPriceManager.reset();
    MallPriceDatabase.reset();
    MallPurchaseRequest.reset();
    MallPurchaseRequest.disabledStores.clear();
  }

  @AfterAll
  public static void afterAll() {
    MallPriceDatabase.savePricesToFile = true;
  }

  private void addNPCStoreItem(int itemId, List<PurchaseRequest> list) {
    if (NPCStoreDatabase.contains(itemId, false)) {
      PurchaseRequest item = NPCStoreDatabase.getPurchaseRequest(itemId);
      list.add(item);
    }
  }

  private void addCoinMasterItem(int itemId, List<PurchaseRequest> list) {
    PurchaseRequest item = CoinmastersDatabase.getAccessiblePurchaseRequest(itemId);
    if (item != null) {
      list.add(item);
    }
  }

  private PurchaseRequest makeMallItem(int itemId, int quantity, long price) {
    return makeMallItem(itemId, quantity, price, quantity);
  }

  private PurchaseRequest makeMallItem(int itemId, int quantity, long price, int limit) {
    return makeMallItem(itemId, quantity, price, limit, nextShopId++);
  }

  private PurchaseRequest makeMallItem(
      int itemId, int quantity, long price, int limit, int shopId) {
    String shopName = "shop " + shopId;

    return makeMallItem(itemId, quantity, price, limit, shopId, shopName);
  }

  private PurchaseRequest makeMallItem(
      int itemId, int quantity, long price, int limit, int shopId, String shopName) {
    PurchaseRequest item =
        new MallPurchaseRequest(itemId, quantity, shopId, shopName, price, limit, true);
    return item;
  }

  private void addSearchResults(AdventureResult item, List<PurchaseRequest> results) {
    Collections.sort(results);
    MallPriceManager.saveMallSearch(item.getItemId(), results);
    MallPriceManager.updateMallPrice(item, results);
  }

  private List<PurchaseRequest> generateSearchResults(AdventureResult item, int[] prices) {
    int itemId = item.getItemId();
    List<PurchaseRequest> retval =
        Arrays.stream(prices)
            .mapToObj(price -> makeMallItem(itemId, 1, price))
            .collect(Collectors.toList());
    return retval;
  }

  private int[] getTestPrices() {
    // count  mall price    actual   current   better
    // -----  ----------  ---------   ------   ------
    //   1        100         100       500      500
    //   2        200         300      1000     1000
    //   3        300         600      1500     1500
    //   4        400        1000      2000     2000
    //   5        500        1500      2500     2500
    //   6       1000        2500      3000     3500
    //   7       1000        3500      3500     4500
    //   8       1000        4500      4000     5500
    //   9       1000        5500      4500     6500
    //  10       1000        6500      5000     7500
    //  11       5000       11500      5500    12500
    //  12       5000       16500      6000    17500
    //  13       5000       21500      6500    22500
    //  14       5000       26500      7000    27500
    //  15       5000       31500      7500    32500

    return new int[] {
      100, 200, 300, 400, 500, 1000, 1000, 1000, 1000, 1000, 5000, 5000, 5000, 5000, 5000
    };
  }

  @Test
  public void canFindPriceForMultipleItems() {
    AdventureResult item = ItemPool.get(ItemPool.REAGENT);
    int[] prices = getTestPrices();
    try (var _ = new Cleanups(withMeat(0), mockClock())) {
      long timestamp = 1_000_000;
      Mockito.when(clock.millis()).thenReturn(timestamp);

      List<PurchaseRequest> results = generateSearchResults(item, prices);
      assertEquals(15, results.size());
      addSearchResults(item, results);

      // Get mall price for buying from 1 to 15 of the item.
      assertEquals(500, MallPriceManager.getMallPrice(item.getInstance(1)));
      assertEquals(1000, MallPriceManager.getMallPrice(item.getInstance(2)));
      assertEquals(1500, MallPriceManager.getMallPrice(item.getInstance(3)));
      assertEquals(2000, MallPriceManager.getMallPrice(item.getInstance(4)));
      assertEquals(2500, MallPriceManager.getMallPrice(item.getInstance(5)));
      assertEquals(3500, MallPriceManager.getMallPrice(item.getInstance(6)));
      assertEquals(4500, MallPriceManager.getMallPrice(item.getInstance(7)));
      assertEquals(5500, MallPriceManager.getMallPrice(item.getInstance(8)));
      assertEquals(6500, MallPriceManager.getMallPrice(item.getInstance(9)));
      assertEquals(7500, MallPriceManager.getMallPrice(item.getInstance(10)));
      assertEquals(12500, MallPriceManager.getMallPrice(item.getInstance(11)));
      assertEquals(17500, MallPriceManager.getMallPrice(item.getInstance(12)));
      assertEquals(22500, MallPriceManager.getMallPrice(item.getInstance(13)));
      assertEquals(27500, MallPriceManager.getMallPrice(item.getInstance(14)));
      assertEquals(32500, MallPriceManager.getMallPrice(item.getInstance(15)));

      // Counts greater than available extrapolate using highest price
      assertEquals(37500, MallPriceManager.getMallPrice(item.getInstance(16)));
    }
  }

  @Nested
  class OmittedStores {
    @Test
    public void canExcludeDisabledIgnoringAndForbiddenStores() {
      AdventureResult item = ItemPool.get(ItemPool.REAGENT);
      int[] prices = getTestPrices();

      // count  mall price    actual   current    skip
      // -----  ----------  ---------   ------    ----
      //   1        100         100      1000       no
      //            200       -----     -----      yes
      //   2        300         400      2000       no
      //            400       -----     -----      yes
      //   3        500         900      3000       no
      //           1000       -----     -----      yes
      //   4       1000        1900      4000       no
      //           1000       -----     -----      yes
      //   5       1000        2900      5000       no
      //           1000       -----     -----      yes
      //   6       5000        7900     10000       no
      //           5000       -----     -----      yes
      //   7       5000       12900     15000       no
      //           5000       -----     -----      yes
      //   8       5000       17900     20000       no

      var cleanups = new Cleanups(withMeat(0), withProperty("forbiddenStores", ""), mockClock());
      try (cleanups) {
        long timestamp = 1_000_000;
        Mockito.when(clock.millis()).thenReturn(timestamp);

        List<PurchaseRequest> results = generateSearchResults(item, prices);
        assertEquals(15, results.size());
        addSearchResults(item, results);

        // Eliminate every other store from consideration
        MallPurchaseRequest.addDisabledStore(2);
        MallPurchaseRequest.addIgnoringStore(4);
        MallPurchaseRequest.addForbiddenStore(6);
        MallPurchaseRequest.addDisabledStore(8);
        MallPurchaseRequest.addIgnoringStore(10);
        MallPurchaseRequest.addForbiddenStore(12);
        MallPurchaseRequest.addDisabledStore(14);

        assertEquals(1000, MallPriceManager.getMallPrice(item.getInstance(1)));
        assertEquals(2000, MallPriceManager.getMallPrice(item.getInstance(2)));
        assertEquals(3000, MallPriceManager.getMallPrice(item.getInstance(3)));
        assertEquals(4000, MallPriceManager.getMallPrice(item.getInstance(4)));
        assertEquals(5000, MallPriceManager.getMallPrice(item.getInstance(5)));
        assertEquals(10000, MallPriceManager.getMallPrice(item.getInstance(6)));
        assertEquals(15000, MallPriceManager.getMallPrice(item.getInstance(7)));
        assertEquals(20000, MallPriceManager.getMallPrice(item.getInstance(8)));

        // Counts greater than available extrapolate using highest price
        assertEquals(25000, MallPriceManager.getMallPrice(item.getInstance(9)));
      }
    }
  }

  @Test
  public void canFindNPCPurchaseRequest() {
    try (var _ = mockClock()) {
      List<PurchaseRequest> results = new ArrayList<>();

      // This is available from an NPC store
      int itemId = ItemPool.DINGY_PLANKS;
      AdventureResult item = ItemPool.get(itemId, 1);

      // Add 5 Mall stores and an NPC store that carry the item
      long timestamp = 1_000_000;

      Mockito.when(clock.millis()).thenReturn(timestamp);
      results.add(makeMallItem(itemId, 3, 250, 1));
      results.add(makeMallItem(itemId, 1, 300));
      results.add(makeMallItem(itemId, 1, 350));
      results.add(makeMallItem(itemId, 1, 375));
      results.add(makeMallItem(itemId, 10, 500));
      addNPCStoreItem(itemId, results);

      // Sort the results and update the mall prices
      addSearchResults(item, results);

      // This item is a NPC item available for the 5th cheapest price
      long mallPrice = MallPriceManager.getMallPrice(item);
      assertEquals(400, mallPrice);
    }
  }

  @Test
  public void canFlushSpecificShopPurchaseRequests() {
    try (var _ = mockClock()) {
      // Stock multiple stores with a single item

      List<PurchaseRequest> results = new ArrayList<>();

      // This is not available from an NPC store
      int itemId = ItemPool.REAGENT;
      AdventureResult item = ItemPool.get(itemId, 1);

      // Add 6 Mall stores that carry the item
      long timestamp = 1_000_000;

      // One of them is special
      int shopId = 100;

      Mockito.when(clock.millis()).thenReturn(timestamp);
      results.add(makeMallItem(itemId, 3, 250, 1, shopId));
      results.add(makeMallItem(itemId, 1, 300));
      results.add(makeMallItem(itemId, 1, 350));
      results.add(makeMallItem(itemId, 1, 375));
      results.add(makeMallItem(itemId, 1, 400));
      results.add(makeMallItem(itemId, 10, 500));

      // Sort the results and update the mall prices
      addSearchResults(item, results);

      // Find the fifth cheapest price
      long mallPrice = MallPriceManager.getMallPrice(item);
      assertEquals(400, mallPrice);

      // Flush the first shop's PurchaseRequest
      MallPriceManager.flushCache(itemId, shopId);

      // Find the fifth cheapest price
      mallPrice = MallPriceManager.getMallPrice(item);
      assertEquals(500, mallPrice);
    }
  }

  @Test
  public void canFlushMultipleItemShopPurchaseRequests() {
    // Stock multiple stores with multiple items

    int itemId1 = ItemPool.REAGENT;
    AdventureResult item1 = ItemPool.get(itemId1, 1);
    int itemId2 = ItemPool.DRY_NOODLES;
    AdventureResult item2 = ItemPool.get(itemId2, 1);
    int itemId3 = ItemPool.MUSHROOM_PIZZA;
    AdventureResult item3 = ItemPool.get(itemId3, 1);

    // A shop with no inventory
    int shopId0 = 1000;
    int shopId1 = 100;
    int shopId2 = 200;
    int shopId3 = 300;
    int shopId4 = 400;

    // Add Mall stores that carry the 3 items
    MallSearchRequest request = new MockMallSearchRequest("", 0);
    try (var _ = mockMallSearchRequest(request)) {
      long timestamp = 1_000_000;
      Mockito.when(clock.millis()).thenReturn(timestamp);

      List<PurchaseRequest> results1 = new ArrayList<>();
      results1.add(makeMallItem(itemId1, 10, 250, 10, shopId1));
      results1.add(makeMallItem(itemId1, 10, 300, 10, shopId2));
      addSearchResults(item1, results1);
      assertNotNull(MallPriceManager.getSavedSearch(itemId1, 1));

      List<PurchaseRequest> results2 = new ArrayList<>();
      results2.add(makeMallItem(itemId2, 10, 350, 10, shopId1));
      results2.add(makeMallItem(itemId2, 10, 400, 10, shopId3));
      addSearchResults(item2, results2);
      assertNotNull(MallPriceManager.getSavedSearch(itemId2, 1));

      List<PurchaseRequest> results3 = new ArrayList<>();
      results3.add(makeMallItem(itemId3, 10, 450, 10, shopId1));
      results3.add(makeMallItem(itemId3, 10, 500, 10, shopId4));
      addSearchResults(item3, results3);
      assertNotNull(MallPriceManager.getSavedSearch(itemId3, 1));

      // Verify that all items have a price
      assertEquals(250, MallPriceManager.getMallPrice(item1));
      assertEquals(350, MallPriceManager.getMallPrice(item2));
      assertEquals(450, MallPriceManager.getMallPrice(item3));

      // Flush non-stocked shop from a single item
      MallPriceManager.flushCache(itemId1, shopId0);

      // Verify that that item's price is unchanged
      assertNotNull(MallPriceManager.getSavedSearch(itemId1, 1));
      assertEquals(250, MallPriceManager.getMallPrice(item1));

      // Flush non-stocked shop from all items
      MallPriceManager.flushCache(-1, shopId0);

      // Verify that all items have a price
      assertEquals(250, MallPriceManager.getMallPrice(item1));
      assertEquals(350, MallPriceManager.getMallPrice(item2));
      assertEquals(450, MallPriceManager.getMallPrice(item3));

      // Test flushing last shop with a purchase request

      // Verify that item1 has a saved search
      assertNotNull(MallPriceManager.getSavedSearch(itemId1, 1));

      // Flush PurchaseRequests from both shops for item1
      MallPriceManager.flushCache(itemId1, shopId1);
      assertNotNull(MallPriceManager.getSavedSearch(itemId1, 1));
      assertEquals(300, MallPriceManager.getMallPrice(item1));

      MallPriceManager.flushCache(itemId1, shopId2);
      assertNull(MallPriceManager.getSavedSearch(itemId1, 1));

      // Test flushing all mall prices for a shop
      MallPriceManager.flushCache(-1, shopId1);

      // Verify that item2 and item3 have saved mall searches without shop1
      assertNotNull(MallPriceManager.getSavedSearch(itemId2, 1));
      assertEquals(400, MallPriceManager.getMallPrice(item2));

      assertNotNull(MallPriceManager.getSavedSearch(itemId3, 1));
      assertEquals(500, MallPriceManager.getMallPrice(item3));
    }
  }

  @Test
  public void canFlushPurchaseRequestsByItem() {
    List<PurchaseRequest> results = new ArrayList<>();
    MallSearchRequest request = new MockMallSearchRequest("", 0, results);

    try (var _ = mockMallSearchRequest(request)) {
      // Add 5 Mall stores that carry the item
      long timestamp = 1_000_000;
      Mockito.when(clock.millis()).thenReturn(timestamp);

      // This is not available from an NPC store
      int itemId = ItemPool.REAGENT;
      AdventureResult item = ItemPool.get(itemId, 1);

      results.add(makeMallItem(itemId, 1, 300));
      results.add(makeMallItem(itemId, 1, 350));
      results.add(makeMallItem(itemId, 1, 375));
      results.add(makeMallItem(itemId, 1, 400));
      results.add(makeMallItem(itemId, 10, 500));

      // Sort the results and update the mall prices
      addSearchResults(item, results);

      // Verify that there is a saved mall search
      // (1 means "we have to be able to afford 1 item")
      List<PurchaseRequest> search = MallPriceManager.getSavedSearch(itemId, 1);
      assertNotNull(search);

      // Verify that we have a saved "5th lowest" mall price
      long price = MallPriceManager.getMallPrice(item);
      assertEquals(500, price);

      // Flush the PurchaseRequests for this item
      MallPriceManager.flushCache(itemId);

      // Verify that there is no longer a saved mall search
      search = MallPriceManager.getSavedSearch(itemId, 0);
      assertNull(search);

      // Verify that asking for price will do another mall search
      price = MallPriceManager.getMallPrice(item);
      search = MallPriceManager.getSavedSearch(itemId, 0);
      assertNotNull(search);
      assertEquals(500, price);
    }
  }

  @Test
  public void canFlushStalePurchaseRequests() {
    try (var _ = mockClock()) {
      List<PurchaseRequest> results = new ArrayList<>();

      // This is not available from an NPC store
      int itemId = ItemPool.REAGENT;
      AdventureResult item = ItemPool.get(itemId, 1);

      // Add 5 Mall stores that carry the item
      long timestamp = 1_000_000;

      Mockito.when(clock.millis()).thenReturn(timestamp);
      results.add(makeMallItem(itemId, 1, 300));
      results.add(makeMallItem(itemId, 1, 350));
      results.add(makeMallItem(itemId, 1, 375));
      results.add(makeMallItem(itemId, 1, 400));
      results.add(makeMallItem(itemId, 10, 500));

      // Sort the results and update the mall prices
      addSearchResults(item, results);

      // Verify that there is a saved mall search
      // (1 means "we have to be able to afford 1 item")
      List<PurchaseRequest> search = MallPriceManager.getSavedSearch(itemId, 1);
      assertNotNull(search);

      // Spend all our Meat
      KoLCharacter.setAvailableMeat(0);

      // Verify that there is a saved mall search
      // (0 means "we don't care how many we can buy")
      search = MallPriceManager.getSavedSearch(itemId, 0);
      assertNotNull(search);

      // Advance time such that the timestamp is now 5 seconds stale :)
      long now = timestamp + (MallPriceManager.MALL_SEARCH_FRESHNESS + 5) * 1000L;
      Mockito.when(clock.millis()).thenReturn(now);

      // Verify that there is no longer a saved mall search
      search = MallPriceManager.getSavedSearch(itemId, 0);
      assertNull(search);
    }
  }

  @Test
  public void canHandleMallSearchesWithNoResults() {
    List<PurchaseRequest> results = new ArrayList<>();
    MallSearchRequest request = new MockMallSearchRequest("", 0, results);

    try (var _ = mockMallSearchRequest(request)) {
      long timestamp = 1_000_000;
      Mockito.when(clock.millis()).thenReturn(timestamp);

      // Any old item will do; our mocked MallSearchRequest will not find it.
      int itemId = ItemPool.REAGENT;
      AdventureResult item = ItemPool.get(itemId, 1);

      // Sort the results and update the mall prices
      addSearchResults(item, results);

      // Verify that there is no saved mall search
      // (1 means "we have to be able to afford 1 item")
      List<PurchaseRequest> search = MallPriceManager.getSavedSearch(itemId, 1);
      assertNull(search);

      // Verify that the saved price is -1, which means "not in the mall"
      long price = MallPriceManager.getMallPrice(item);
      assertEquals(-1, price);
    }
  }

  @Test
  public void onlyCountNPCStockWhenBuyingFromNPCStores() {
    var builder = new FakeHttpClientBuilder();
    try (var _ = new Cleanups(withSign(ZodiacSign.MONGOOSE), withHttpClientBuilder(builder))) {
      int id = ItemPool.SPROCKET;
      var mall = makeMallItem(id, 19, 100, 2);
      var npc = NPCStoreDatabase.getPurchaseRequest(id);
      MallPriceManager.saveMallSearch(id, List.of(mall, npc));

      assertThat(MallPriceManager.searchMall(ItemPool.get(id, 100)), equalTo(List.of(mall, npc)));
      assertThat(MallPriceManager.searchOnlyMall(ItemPool.get(id, 2)), equalTo(List.of(mall)));
      assertThat(builder.client.getRequests(), hasSize(0));

      builder.client.addResponse(200, html("request/test_mall_search_sprocket.html"));
      var results = MallPriceManager.searchOnlyMall(ItemPool.get(id, 3));
      assertThat(builder.client.getRequests(), hasSize(1));
      assertThat(results.stream().allMatch(PurchaseRequest::isMallStore), equalTo(true));
      assertThat(results, hasSize(greaterThan(1)));
    }
  }

  @Test
  public void savedSearchCapsTheLimitAtRemainingStock() {
    int itemId = ItemPool.BOTTLE_OF_WINE;
    var store = makeMallItem(itemId, 7, 104);
    MallPriceManager.saveMallSearch(itemId, List.of(store));

    store.setQuantity(1);
    assertThat(MallPriceManager.getSavedSearch(itemId, 2), nullValue());
  }

  @Test
  public void pricesIgnoreStockAlreadyPurchased() {
    int itemId = ItemPool.BOTTLE_OF_WINE;
    var cheap = makeMallItem(itemId, 7, 100);
    var results = List.of(cheap, makeMallItem(itemId, 6, 104));
    MallPriceManager.saveMallSearch(itemId, results);

    // Buying six leaves one at 100, even though the original limit was seven.
    cheap.setQuantity(1);
    assertThat(MallPriceManager.nthCheapestPrice(5, results), equalTo(104L));
    assertThat(MallPriceManager.getMallPrice(ItemPool.get(itemId, 6)), equalTo(624L));
  }

  // *** Need tests for getMallPrice(AdventureResult item, float maxAge)

  @Test
  public void canGetMallPricesViaMallSearch() {

    // Test with Hell ramen.
    AdventureResult item = ItemPool.get(ItemPool.HELL_RAMEN);

    try (var _ =
        new Cleanups(
            mockClock(), withNextResponse(200, html("request/test_mall_search_hell_ramen.html")))) {
      long timestamp = 1_000_000;
      Mockito.when(clock.millis()).thenReturn(timestamp);

      List<PurchaseRequest> results = MallPriceManager.searchMall(item);

      // The MallSearchRequest found a bunch of PurchaseRequests from the responseText
      assertEquals(60, results.size());
    }
  }

  @Nested
  class ForbiddenStores {
    private static List<Integer> extractShopIds(AdventureResult item, String responseText) {
      MallSearchRequest request = new MallSearchRequest(item.getName(), 0);
      request.responseText = responseText;

      // Get all the shops with Hell Ramen in our saved search
      return request.extractShopIds(item.getItemId());
    }

    private static String getForbiddenStores(List<Integer> shopIds) {
      // Forbid every other store
      StringBuilder buf = new StringBuilder();
      boolean forbid = true;
      for (var shopId : shopIds) {
        if (forbid) {
          if (!buf.isEmpty()) {
            buf.append(",");
          }
          buf.append(shopId);
        }
        forbid = !forbid;
      }

      return buf.toString();
    }

    @Test
    public void canSkipForbiddenStoresWithSearchMall() {
      // Test with Hell ramen.
      AdventureResult item = ItemPool.get(ItemPool.HELL_RAMEN);
      String responseText = html("request/test_mall_search_hell_ramen.html");

      // Get the shopIds from the responseText
      List<Integer> shopIds = extractShopIds(item, responseText);
      int count = shopIds.size();
      assertEquals(60, count);

      // Forbid half the stores
      String setting = getForbiddenStores(shopIds);

      var cleanups =
          new Cleanups(
              mockClock(),
              withNextResponse(200, html("request/test_mall_search_hell_ramen.html")),
              withProperty("forbiddenStores", setting));
      try (cleanups) {
        long timestamp = 1_000_000;
        Mockito.when(clock.millis()).thenReturn(timestamp);

        // MallPriceManager can search the mall and return a filtered list of results
        List<PurchaseRequest> results = MallPriceManager.searchMall(item);
        assertEquals(30, results.size());

        // Verify that none of the forbidden stores are in the resulta
        Set<Integer> forbidden = MallPurchaseRequest.getForbiddenStores();
        for (var req : results) {
          if (req instanceof MallPurchaseRequest mpr) {
            assertFalse(forbidden.contains(mpr.getShopId()));
          }
        }
      }
    }

    @Test
    public void canSkipForbiddenStoresWithActualRequest() {
      var builder = new FakeHttpClientBuilder();
      var client = builder.client;

      // Test with Hell ramen.
      AdventureResult item = ItemPool.get(ItemPool.HELL_RAMEN);
      String responseText = html("request/test_mall_search_hell_ramen.html");

      // Get the shopIds from the responseText
      List<Integer> shopIds = extractShopIds(item, responseText);
      int count = shopIds.size();
      assertEquals(60, count);

      // Forbid half the stores
      String setting = getForbiddenStores(shopIds);

      var cleanups =
          new Cleanups(withHttpClientBuilder(builder), withProperty("forbiddenStores", setting));
      try (cleanups) {
        long timestamp = 1_000_000;
        Mockito.when(clock.millis()).thenReturn(timestamp);
        var request = new MallSearchRequest("Hell ramen", 0);
        client.addResponse(200, responseText);
        request.run();

        // MallSearchRequest will give MallPriceManager a full set of results.
        // MallPriceManager will filter them.
        List<PurchaseRequest> results = MallPriceManager.getSavedSearch(item.getItemId(), 5);
        assertNotNull(results);
        assertEquals(30, results.size());

        // Verify that none of the forbidden stores are in the resulta
        Set<Integer> forbidden = MallPurchaseRequest.getForbiddenStores();
        for (var req : results) {
          if (req instanceof MallPurchaseRequest mpr) {
            assertFalse(forbidden.contains(mpr.getShopId()));
          }
        }
      }
    }
  }

  @Nested
  class MallPricesApi {
    private static final String MALL_PRICE_FIELDS =
        "fields=id,store.id,store.price,store.quantity,store.limit,store.bought";

    private static String listing(final int itemId, final long price) {
      return listing("\"id\":" + itemId, price);
    }

    private static String listing(final String identifier, final long price) {
      return "{"
          + identifier
          + ",\"stores\":[{\"id\":1234,\"price\":"
          + price
          + ",\"quantity\":10,\"limit\":0,\"bought\":0}]}";
    }

    private static void parseMallPrices(final int count, final String items) {
      ApiRequest.parseResponse(
          "api.php?what=mallprices&category=allitems",
          "{\"count\":" + count + ",\"items\":[" + items + "]}");
    }

    @Test
    public void canGetMallPricesByCategory() {
      var builder = new FakeHttpClientBuilder();

      try (var _ = new Cleanups(mockClock(), withHttpClientBuilder(builder))) {
        Mockito.when(clock.millis()).thenReturn(1_000_000L);
        builder.client.addResponse(200, html("request/test_mallprices_allitems.json"));

        int count = MallPriceManager.getMallPrices("allitems", "");

        assertPostRequest(
            builder.client.getRequests().getFirst(),
            "/api.php",
            "what=mallprices&for=KoLmafia&category=allitems&" + MALL_PRICE_FIELDS + "&count=5");
        assertEquals(1, builder.client.getRequests().size());
        assertEquals(8484, count);
        assertEquals(678, MallPriceManager.getMallPrice(ItemPool.HELL_RAMEN));
        assertEquals(7790, MallPriceManager.getMallPrice(ItemPool.TRANSPORTER_TRANSPONDER));
      }
    }

    @Test
    public void mallSearchResultsAreFlushable() {
      var builder = new FakeHttpClientBuilder();

      try (var _ = new Cleanups(mockClock(), withHttpClientBuilder(builder))) {
        Mockito.when(clock.millis()).thenReturn(1_000_000L);
        builder.client.addResponse(200, html("request/test_mallprices_allitems.json"));

        int count = MallPriceManager.getMallPrices("allitems", "");

        assertPostRequest(
            builder.client.getRequests().getFirst(),
            "/api.php",
            "what=mallprices&for=KoLmafia&category=allitems&" + MALL_PRICE_FIELDS + "&count=5");
        assertEquals(1, builder.client.getRequests().size());
        assertEquals(8484, count);

        List<PurchaseRequest> prs =
            MallPriceManager.getSavedSearch(ItemPool.ONE_HUNDRED_WATT_BULB, 1);
        assertEquals(7227, MallPriceManager.getMallPrice(ItemPool.ONE_HUNDRED_WATT_BULB));
        MallPurchaseRequest toFlush = (MallPurchaseRequest) prs.getFirst();
        MallPriceManager.flushCache(ItemPool.ONE_HUNDRED_WATT_BULB, toFlush.getShopId());
        assertEquals(7777, MallPriceManager.getMallPrice(ItemPool.ONE_HUNDRED_WATT_BULB));
      }
    }

    @Test
    public void canResolveItemByDescid() {
      try (var _ = new Cleanups(mockClock())) {
        Mockito.when(clock.millis()).thenReturn(1_000_000L);

        parseMallPrices(5, listing("\"descid\":\"388744461\"", 642));

        assertEquals(642, MallPriceManager.getMallPrice(ItemPool.HELL_RAMEN));
      }
    }

    @Test
    public void skipsUnknownItemsWithoutDiscardingOthers() {
      try (var _ = new Cleanups(mockClock())) {
        Mockito.when(clock.millis()).thenReturn(1_000_000L);

        parseMallPrices(
            5,
            listing("\"id\":999999,\"descid\":\"999999999\"", 100)
                + ","
                + listing(ItemPool.HELL_RAMEN, 642));

        assertEquals(642, MallPriceManager.getMallPrice(ItemPool.HELL_RAMEN));
      }
    }

    @Test
    public void ignoresResponsesMissingAStoreField() {
      try (var _ = new Cleanups(mockClock())) {
        Mockito.when(clock.millis()).thenReturn(1_000_000L);

        parseMallPrices(5, listing(ItemPool.HELL_RAMEN, 700));
        parseMallPrices(
            5, "{\"id\":" + ItemPool.HELL_RAMEN + ",\"stores\":[{\"id\":1,\"price\":100}]}");

        assertEquals(700, MallPriceManager.getMallPrice(ItemPool.HELL_RAMEN));
      }
    }

    @Test
    public void ignoresResponsesWithTooFewListingsPerItem() {
      try (var _ = new Cleanups(mockClock())) {
        Mockito.when(clock.millis()).thenReturn(1_000_000L);

        // First prove that the price being loaded correctly
        parseMallPrices(5, listing(ItemPool.HELL_RAMEN, 1000));
        assertEquals(1000, MallPriceManager.getMallPrice(ItemPool.HELL_RAMEN));
        parseMallPrices(5, listing(ItemPool.HELL_RAMEN, 500));
        assertEquals(500, MallPriceManager.getMallPrice(ItemPool.HELL_RAMEN));

        // Call the api where we do not request enough stores for mafia to use
        parseMallPrices(1, listing(ItemPool.HELL_RAMEN, 100));

        assertEquals(500, MallPriceManager.getMallPrice(ItemPool.HELL_RAMEN));
      }
    }

    @Test
    public void sendsTiersWhenSearchingConsumables() {
      var builder = new FakeHttpClientBuilder();

      try (var _ = new Cleanups(mockClock(), withHttpClientBuilder(builder))) {
        Mockito.when(clock.millis()).thenReturn(1_000_000L);
        builder.client.addResponse(200, "{\"category\":\"booze\",\"count\":5,\"items\":[]}");

        assertEquals(0, MallPriceManager.getMallPrices("booze", "awesome,EPIC"));
        assertPostRequest(
            builder.client.getRequests().getFirst(),
            "/api.php",
            "what=mallprices&for=KoLmafia&category=booze&tiers=awesome,EPIC&"
                + MALL_PRICE_FIELDS
                + "&count=5");
      }
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
          "awesome,EPIC",
          "EPICNESS awesome bamboo crapp",
          "awesomeEPIC",
          "EPIC,awesome,awesome"
        })
    public void acceptsLooselySpecifiedTiers(final String tiers) {
      var builder = new FakeHttpClientBuilder();

      try (var _ = new Cleanups(mockClock(), withHttpClientBuilder(builder))) {
        Mockito.when(clock.millis()).thenReturn(1_000_000L);
        builder.client.addResponse(200, "{\"category\":\"booze\",\"count\":5,\"items\":[]}");

        MallPriceManager.getMallPrices("booze", tiers);

        assertPostRequest(
            builder.client.getRequests().getFirst(),
            "/api.php",
            "what=mallprices&for=KoLmafia&category=booze&tiers=awesome,EPIC&"
                + MALL_PRICE_FIELDS
                + "&count=5");
      }
    }

    @Test
    public void honoursPerStoreLimits() {
      var builder = new FakeHttpClientBuilder();

      try (var _ = new Cleanups(mockClock(), withHttpClientBuilder(builder))) {
        Mockito.when(clock.millis()).thenReturn(1_000_000L);
        builder.client.addResponse(200, html("request/test_mallprices_allitems.json"));

        MallPriceManager.getMallPrices("allitems", "");

        // We have already bought our one disintegrating spiky collar from a store today
        var collars = MallPriceManager.getSavedSearch(2275, 0);
        assertTrue(
            collars.stream().noneMatch(r -> ((MallPurchaseRequest) r).getShopId() == 1333319));

        // Another store has no limit, so all honey sticks are available
        var sticks = MallPriceManager.getSavedSearch(5188, 0);
        var clerks =
            sticks.stream()
                .filter(r -> ((MallPurchaseRequest) r).getShopId() == 1053259)
                .findFirst()
                .orElseThrow();
        assertEquals(7597, clerks.getLimit());
      }
    }

    @ParameterizedTest
    @CsvSource({"19,3,1,2", "19,2,2,0", "19,2,3,0", "2,5,2,2", "7,0,3,7"})
    public void countsOnlyRemainingDailyAllowance(int stock, int limit, int bought, int expected) {
      int itemId = ItemPool.BOTTLE_OF_WINE;
      parseMallPrices(
          5,
          """
          {"id":%d,"stores":[
            {"id":1234,"price":100,"quantity":%d,"limit":%d,"bought":%d}
          ]}
          """
              .formatted(itemId, stock, limit, bought));

      var results = MallPriceManager.getSavedSearch(itemId, expected);
      assertThat(results, hasSize(expected == 0 ? 0 : 1));
      if (expected > 0) {
        assertThat(results.getFirst().getLimit(), equalTo(expected));
      }
      assertThat(MallPriceManager.getSavedSearch(itemId, expected + 1), nullValue());
    }

    @Test
    public void fifthCheapestPriceAccountsForEarlierPurchases() {
      int itemId = ItemPool.BOTTLE_OF_WINE;
      parseMallPrices(
          5,
          """
          {"id":%d,"stores":[
            {"id":101,"price":100,"quantity":19,"limit":5,"bought":1},
            {"id":102,"price":104,"quantity":10,"limit":0,"bought":0}
          ]}
          """
              .formatted(itemId));

      assertThat(MallPriceManager.getMallPrice(itemId), equalTo(104L));
    }

    @ParameterizedTest
    @ValueSource(ints = {9, 10})
    public void buySearchesOnlyWhenCachedStoresCannotFillOrder(int wanted) {
      var builder = new FakeHttpClientBuilder();
      int itemId = ItemPool.BOTTLE_OF_WINE;
      try (var _ =
          new Cleanups(withHttpClientBuilder(builder), withoutItem(itemId), withMeat(2000))) {
        // The five cheapest stores have 26 bottles, but can only sell us nine.
        parseMallPrices(
            5,
            """
            {"id":%d,"stores":[
              {"id":101,"price":100,"quantity":19,"limit":2,"bought":0},
              {"id":102,"price":100,"quantity":2,"limit":0,"bought":0},
              {"id":103,"price":104,"quantity":1,"limit":0,"bought":0},
              {"id":104,"price":104,"quantity":2,"limit":0,"bought":0},
              {"id":105,"price":104,"quantity":2,"limit":0,"bought":0}
            ]}
            """
                .formatted(itemId));

        builder.client.setResponseFunc(
            request -> {
              if (request.uri().getPath().equals("/mall.php")) {
                return new FakeHttpResponse<>(html("request/test_mall_search_bottle_of_wine.html"));
              }
              assertThat(request.uri().getPath(), equalTo("/mallstore.php"));
              var body = getPostRequestBody(request);
              int shop = MallPurchaseRequest.getStoreId(body);
              int count =
                  GenericRequest.getNumericField(body, TransferItemRequest.QUANTITY_PATTERN);
              assertThat(count, lessThanOrEqualTo(shop == 103 ? 1 : 2));
              return new FakeHttpResponse<>(
                  """
                  <table><tr><td><table class="item" rel="id=%d&n=%d"><tr><td>
                  <img onclick="descitem(931805669)"></td><td>You acquire %s</td></tr></table>
                  You spent %d Meat.</td></tr></table>
                  """
                      .formatted(
                          itemId,
                          count,
                          count == 1
                              ? "an item: <b>bottle of wine</b>"
                              : "<b>2 bottles of wine</b>",
                          count * (shop <= 102 ? 100 : 104)));
            });

        BuyCommand.buy(wanted + " bottle of wine @ 104");

        assertThat(InventoryManager.getCount(itemId), equalTo(wanted));
        var requests = builder.client.getRequests();
        assertThat(
            requests.stream().filter(r -> r.uri().getPath().equals("/mall.php")).count(),
            equalTo(wanted == 10 ? 1L : 0L));
        assertThat(
            requests.stream()
                .filter(r -> r.uri().getPath().equals("/mallstore.php"))
                .anyMatch(r -> MallPurchaseRequest.getStoreId(getPostRequestBody(r)) == 106),
            equalTo(wanted == 10));
      }
    }

    @Test
    public void includesNPCStores() {
      var builder = new FakeHttpClientBuilder();

      try (var _ = new Cleanups(mockClock(), withHttpClientBuilder(builder))) {
        Mockito.when(clock.millis()).thenReturn(1_000_000L);
        builder.client.addResponse(200, html("request/test_mallprices_allitems.json"));

        MallPriceManager.getMallPrices("allitems", "");

        // The General Store sells glittery mascara for less than any mall store does
        assertEquals(24, MallPriceManager.getMallPrice(3485));
      }
    }

    @Test
    public void pricesEmptyStoresAsNotPurchasable() {
      var builder = new FakeHttpClientBuilder();

      var then = LocalDateTime.of(2025, Month.FEBRUARY, 2, 5, 0);
      var zdt = ZonedDateTime.of(then, DateTimeManager.ROLLOVER);

      try (var _ =
          new Cleanups(
              mockClock(),
              withHttpClientBuilder(builder),
              withDay(2025, Month.FEBRUARY, 2, 18, 0))) {
        Mockito.when(clock.millis()).thenReturn(1_000_000L);
        MallPriceManager.cachePriceIfFromCurrentRolloverDay(
            ItemPool.VESPER, 100, zdt.toEpochSecond());
        builder.client.addResponse(200, html("request/test_mallprices_allitems.json"));

        MallPriceManager.getMallPrices("allitems", "");

        // Vesper is in the response with an empty "stores" array
        assertEquals(-1, MallPriceManager.getMallPrice(ItemPool.VESPER));

        // ...and -1 is its price (sentinel)
        assertEquals(-1, MallPriceDatabase.getPrice(ItemPool.VESPER));
      }
    }
  }

  @Test
  public void canSearchMallStore() {
    // Not actually used in MallPriceManager, but may as well test the fourth
    // (last) form of a MallSearchRequest

    try (var _ =
        new Cleanups(
            mockClock(), withNextResponse(200, html("request/test_mall_search_store.html")))) {
      long timestamp = 1_000_000;
      Mockito.when(clock.millis()).thenReturn(timestamp);

      // This is Clerk's - one of the bigger stores. :)
      MallSearchRequest request = new MallSearchRequest(1053259);
      request.run();

      List<PurchaseRequest> results = request.getResults();
      assertEquals(4264, results.size());
      assertThat(results.getFirst().getShopName(), equalTo("Clerk's"));
    }
  }

  @Test
  public void doesNotSortStoresByName() {
    List<PurchaseRequest> results = new ArrayList<>();

    // Any old item will do
    int itemId = ItemPool.REAGENT;
    int shopId = 0;

    // Results are sorted by their price, then limit, then quantity.
    // Their store name should not be factored in.
    results.add(makeMallItem(itemId, 10, 250, 10, ++shopId, "Shop A"));
    results.add(makeMallItem(itemId, 10, 250, 10, ++shopId, "Shop C"));
    results.add(makeMallItem(itemId, 10, 250, 10, ++shopId, "Shop B"));

    results.sort(PurchaseRequest.priceComparator);

    assertEquals("Shop A", results.get(0).getShopName());
    assertEquals("Shop C", results.get(1).getShopName());
    assertEquals("Shop B", results.get(2).getShopName());
  }

  @Test
  public void testStoreSortedByQuantityPurchasable() {
    List<PurchaseRequest> results = new ArrayList<>();

    // Any old item will do
    int itemId = ItemPool.REAGENT;
    int shopId = 0;

    // Results are sorted by their price, then limit, then quantity.
    // We expect the stores in order of how many we can purchase after the prices has been compared
    results.add(makeMallItem(itemId, 1000, 300, 1000, ++shopId, "High Prices"));
    results.add(makeMallItem(itemId, 10, 250, 100, ++shopId, "Badly Stocked"));
    results.add(makeMallItem(itemId, 100, 250, 100, ++shopId, "Well Stocked"));
    results.add(makeMallItem(itemId, 50, 250, 100, ++shopId, "Decent Stock"));
    results.add(makeMallItem(itemId, 100, 250, 25, ++shopId, "Low Limits"));

    results.sort(PurchaseRequest.priceComparator);

    // This store has 100 available for purchase
    assertEquals("Well Stocked", results.get(0).getShopName());
    // This store has 50 available for purchase
    assertEquals("Decent Stock", results.get(1).getShopName());
    // This store has 100 in stock, but only 25 available for purchase
    assertEquals("Low Limits", results.get(2).getShopName());
    // This store has 10 available for purchase
    assertEquals("Badly Stocked", results.get(3).getShopName());
    // This store has the most stock, but is the most expensive
    assertEquals("High Prices", results.get(4).getShopName());
  }

  @Test
  public void canUseHydratedSameDayHistoricalPrice() {
    var builder = new FakeHttpClientBuilder();
    var client = builder.client;

    int itemId = ItemPool.SEAL_CLUB;
    // setup timestamps
    // now is 2025-02-02T18:00:00
    // then is 2025-02-02T05:00:00
    var then = LocalDateTime.of(2025, Month.FEBRUARY, 2, 5, 0);
    var zdt = ZonedDateTime.of(then, DateTimeManager.ROLLOVER);

    try (var _ =
        new Cleanups(
            mockClock(), withHttpClientBuilder(builder), withDay(2025, Month.FEBRUARY, 2, 18, 0))) {
      MallPriceManager.reset();
      MallPriceManager.cachePriceIfFromCurrentRolloverDay(itemId, 1234, zdt.toEpochSecond());

      long price = MallPriceManager.getMallPrice(itemId);
      assertEquals(1234, price);
      assertEquals(0, client.getRequests().size());
    }
  }

  @Nested
  class CachedPriceForMultipleItems {
    @Test
    public void withoutSavedSearch() {
      var builder = new FakeHttpClientBuilder();
      var client = builder.client;

      int itemId = ItemPool.SEAL_CLUB;
      var then = LocalDateTime.of(2025, Month.FEBRUARY, 2, 5, 0);
      var zdt = ZonedDateTime.of(then, DateTimeManager.ROLLOVER);

      try (var _ =
          new Cleanups(
              mockClock(),
              withHttpClientBuilder(builder),
              withDay(2025, Month.FEBRUARY, 2, 18, 0))) {
        MallPriceManager.reset();
        MallPriceManager.cachePriceIfFromCurrentRolloverDay(itemId, 1234, zdt.toEpochSecond());

        long price = MallPriceManager.getMallPrice(ItemPool.get(itemId, 10));
        assertThat(price, equalTo(12340L));
        assertThat(client.getRequests().size(), equalTo(0));
      }
    }

    @Test
    public void withStaleSavedSearch() {
      AdventureResult item = ItemPool.get(ItemPool.REAGENT);
      List<PurchaseRequest> searchResults = new ArrayList<>();
      MallSearchRequest request = new MockMallSearchRequest("", 0, searchResults);

      try (var _ = mockMallSearchRequest(request)) {
        long timestamp = 1_000_000;
        Mockito.when(clock.millis()).thenReturn(timestamp);

        List<PurchaseRequest> results = generateSearchResults(item, getTestPrices());
        addSearchResults(item, results);

        long now = timestamp + (MallPriceManager.MALL_SEARCH_FRESHNESS + 5) * 1000L;
        Mockito.when(clock.millis()).thenReturn(now);

        searchResults.add(makeMallItem(item.getItemId(), 100, 9999));

        assertThat(MallPriceManager.getMallPrice(item.getInstance(10)), equalTo(5000L));
        assertNull(MallPriceManager.getSavedSearch(item.getItemId(), 0));
      }
    }
  }

  @Test
  public void mallSearchSummaryGroupsPurchasableQuantitiesByPrice() {
    try (var _ = withNextResponse(200, html("request/test_mall_search_bottle_of_wine.html"))) {
      var summary = new ArrayList<String>();
      MallPriceManager.searchMall("bottle of wine", 0, summary);

      assertThat(summary, equalTo(List.of("  4 @ 100 meat", "  7 @ 104 meat")));
    }
  }
}
