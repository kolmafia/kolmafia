package net.sourceforge.kolmafia.session;

import com.alibaba.fastjson2.JSONObject;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.sourceforge.kolmafia.AdventureResult;
import net.sourceforge.kolmafia.KoLConstants;
import net.sourceforge.kolmafia.KoLmafia;
import net.sourceforge.kolmafia.RequestLogger;
import net.sourceforge.kolmafia.RequestThread;
import net.sourceforge.kolmafia.objectpool.ItemPool;
import net.sourceforge.kolmafia.persistence.CoinmastersDatabase;
import net.sourceforge.kolmafia.persistence.DateTimeManager;
import net.sourceforge.kolmafia.persistence.ItemDatabase;
import net.sourceforge.kolmafia.persistence.MallPriceDatabase;
import net.sourceforge.kolmafia.persistence.NPCStoreDatabase;
import net.sourceforge.kolmafia.preferences.Preferences;
import net.sourceforge.kolmafia.request.ApiRequest;
import net.sourceforge.kolmafia.request.CoinMasterPurchaseRequest;
import net.sourceforge.kolmafia.request.GenericRequest;
import net.sourceforge.kolmafia.request.MallPurchaseRequest;
import net.sourceforge.kolmafia.request.MallSearchRequest;
import net.sourceforge.kolmafia.request.PurchaseRequest;
import net.sourceforge.kolmafia.utilities.Statics;

public abstract class MallPriceManager {

  private MallPriceManager() {}

  // Mall prices are timestamped. We use System.currentTimeMillis() to generate them.
  // This makes it difficult to write tests that allow us to inject the
  // timestamp of our choice.
  //
  // Solution: use a Java Clock object (introduced in Java 8) which can be referenced by:
  //
  // MallPriceManager
  // MallPriceDatabase
  // MallPurchaseRequest

  private static Clock clock = Clock.systemUTC();

  public static Clock getSystemClock() {
    return MallPriceManager.clock;
  }

  public static long currentTimeMillis() {
    return MallPriceManager.getSystemClock().millis();
  }

  // KoL allows users to search the mall in several ways.
  //
  // - Single items with exact name in quotes
  // - Multiple items with a substring
  // - All the items in a category

  // Here are the values of "category" that KoL supports

  public static final String[] CATEGORY_VALUES = {
    "allitems", // All Categories
    // Consumables
    "food", // Food and Beverages
    "booze", // Booze
    "othercon", // Other Consumables
    // Equipment
    "weapons", // Weapons
    "hats", // Hats
    "shirts", // Shirts
    "container", // Back Items
    "pants", // Pants
    "acc", // Accessories
    "offhand", // Off-hand Items
    "famequip", // Familiar Equipment
    // Usable
    "combat", // Combat Items
    "potions", // Potions
    "hprestore", // HP Restorers
    "mprestore", // MP Restorers
    "familiars", // Familiars
    // Miscellaneous
    "mrstore", // Mr. Store Items
    "unlockers", // Content Unlockers
    "new", // New Stuff
  };

  public static final Set<String> validCategories = new HashSet<>(Arrays.asList(CATEGORY_VALUES));

  // Consumable quality tiers, as api.php names them
  public static final String[] CONSUMABLE_TIERS = {"crappy", "decent", "good", "awesome", "EPIC"};

  // The store fields we record prices from, as api.php names them
  public static final List<String> STORE_FIELDS =
      List.of("id", "price", "quantity", "limit", "bought");

  // This package makes MallSearchRequests and executes them.  This makes
  // testing difficult; we have testing infrastructure for testing
  // request classes, but that's not what we want to test here.
  //
  // Provide methods to create a MallSearchRequest which can be mocked.

  // A Mall search in which you supply:
  //
  // searchString - The string (including wildcards) for the item to be found
  // maximumResults - How many stores to show; non-positive number to show all
  // results -  The list in which to store the results
  //
  // The searchString can be a substring, resulting in results for multiple
  // items, or an exact name (in quotes), giving results for just one item
  //
  // The results list should initially be empty, but since KoL can return
  // multiple pages of results, KoLmafia will reuse the request to fetch all of
  // the pages and will add all of them to the list.

  public static MallSearchRequest newMallSearchRequest(
      String searchString, int maximumResults, List<PurchaseRequest> results) {
    return new MallSearchRequest(searchString, maximumResults, results);
  }

  // The data structures that this package "manages".

  // a Map from itemId -> current mall price (as visible to a scripter.)
  private static final Map<Integer, Long> mallPrices = new HashMap<>();

  // a Map from itemId -> the most resent mall search results.
  private static final Map<Integer, List<PurchaseRequest>> mallSearches = new HashMap<>();

  // How many prices the most recent bulk update recorded.
  private static int pricesUpdated = 0;

  // Constants controlling how we manage those data

  // In order to inhibit the writing of "mallbots" - processes which
  // repeatedly search for the cheapest offer of a valuable item (like a
  // Mr. Accessory) in order to snatch up an erroneous mispriced item -
  // mall_price() returns the price you'd pay for the Nth item of the
  // sort you could buy. In particular, the 5th cheapest.
  public static int NTH_CHEAPEST_COUNT = 5;

  // How many stores to request results for in a mall search. We'd like enough to find at least
  // NTH_CHEAPEST_COUNT results. Stores frequently have more than one of an item for sale, but
  // stores also frequently have limits - especially if they are offering bargain prices.
  //
  // I've observed that KoL seems to give you 30 search results if you do not request a specific
  // count. That seems likely to be enough. A count of 0 gets you the default count.
  public static int MALL_SEARCH_RESULTS = 0;

  // How many seconds before a before a "saved search" is "stale"
  public static int MALL_SEARCH_FRESHNESS = 60;

  // For testing
  public static void reset() {
    mallPrices.clear();
    mallSearches.clear();
  }

  private static boolean removeShopPurchaseRequest(
      int itemId, final int shopId, List<PurchaseRequest> search) {
    Iterator<PurchaseRequest> i = search.iterator();
    while (i.hasNext()) {
      PurchaseRequest purchase = i.next();
      if (purchase instanceof MallPurchaseRequest mallPurchase) {
        if (shopId == mallPurchase.getShopId()) {
          i.remove();
          MallPriceManager.updateMallPrice(itemId, search);
          return true;
        }
      }
    }
    return false;
  }

  public static final void flushCache(final int itemId, final int shopId) {
    // Remove shop from search results for a single item
    if (itemId != -1) {
      List<PurchaseRequest> search = MallPriceManager.mallSearches.get(itemId);
      if (search != null && MallPriceManager.removeShopPurchaseRequest(itemId, shopId, search)) {
        if (search.size() == 0) {
          MallPriceManager.mallSearches.remove(itemId);
        }
      }
      return;
    }

    // Remove shop from search results for all items
    Iterator<Entry<Integer, List<PurchaseRequest>>> i =
        MallPriceManager.mallSearches.entrySet().iterator();
    while (i.hasNext()) {
      Entry<Integer, List<PurchaseRequest>> entry = i.next();
      int key = entry.getKey();
      List<PurchaseRequest> search = entry.getValue();
      if (MallPriceManager.removeShopPurchaseRequest(key, shopId, search)) {
        if (search.size() == 0) {
          i.remove();
        }
      }
    }
  }

  // If a shop has been added or removed from forbidden, ignored, or
  // disabled status, reset save mall prices to force new mall searchs
  public static final void resetMallPrices(final int shopId) {
    // Reset saved mall prices for all items with this shopId
    for (List<PurchaseRequest> search : new ArrayList<>(mallSearches.values())) {
      for (PurchaseRequest request : search) {
        if (request instanceof MallPurchaseRequest mpr) {
          if (shopId == mpr.getShopId()) {
            int itemId = mpr.getItemId();
            MallPriceManager.updateMallPrice(itemId, search);
            break;
          }
        }
      }
    }
  }

  public static final void flushCache(final int itemId) {
    List<PurchaseRequest> search = MallPriceManager.mallSearches.get(itemId);
    if (search != null) {
      MallPriceManager.mallSearches.remove(itemId);
      MallPriceManager.mallPrices.put(itemId, 0L);
    }
  }

  public static boolean searchIsTooOld(List<PurchaseRequest> search) {
    if (search == null || search.size() == 0) {
      return true;
    }
    long now = MallPriceManager.currentTimeMillis();
    long freshnessLimit = now - MALL_SEARCH_FRESHNESS * 1000;
    long t = search.get(0).getTimestamp();
    return (t < freshnessLimit);
  }

  // For testing
  public static final void saveMallSearch(int itemId, List<PurchaseRequest> results) {
    MallPriceManager.mallSearches.put(itemId, results);
  }

  private static int purchasableQuantity(PurchaseRequest request) {
    // Stock can exceed the daily limit or fall below it after a purchase.
    return Math.min(request.getQuantity(), request.getLimit());
  }

  /** Utility method used to search the mall for a specific item. */
  public static List<PurchaseRequest> getSavedSearch(Integer id, final int needed) {
    return getSavedSearch(id, needed, false);
  }

  private static List<PurchaseRequest> getSavedSearch(Integer id, int needed, boolean mallOnly) {
    // See if we have a saved search for this id
    List<PurchaseRequest> results = MallPriceManager.mallSearches.get(id);

    if (results == null) {
      // Nothing saved
      return null;
    }

    if (results.size() == 0 || MallPriceManager.searchIsTooOld(results)) {
      // Not current
      MallPriceManager.mallSearches.remove(id);
      return null;
    }

    // Filter the results to exclude stores we cannot purchase from.
    // For mall stores, that includes disabled, ignoring, and forbidden.
    List<PurchaseRequest> filtered = filterMallSearch(results, mallOnly);

    // If we don't care how many are available, any saved search is
    // good enough
    if (needed == 0) {
      return filtered;
    }

    // See if the saved search will let you purchase enough of the item
    int available = 0;

    for (PurchaseRequest result : filtered) {
      int count = purchasableQuantity(result);

      // If there is an unlimited number of this item
      // available (because this is an NPC store), that is
      // enough for anybody
      if (count == PurchaseRequest.MAX_QUANTITY) {
        return filtered;
      }

      // Accumulate available count
      available += count;

      // If we have found enough available items, this search
      // is good enough
      if (available >= needed) {
        return filtered;
      }
    }

    // Not enough
    return null;
  }

  public static final List<PurchaseRequest> searchMall(final AdventureResult item) {
    return searchMall(item, false);
  }

  public static final List<PurchaseRequest> searchOnlyMall(final AdventureResult item) {
    return searchMall(item, true);
  }

  private static List<PurchaseRequest> searchMall(AdventureResult item, boolean mallOnly) {
    int itemId = item.getItemId();
    int needed = item.getCount();

    if (itemId <= 0) {
      // This should not happen.
      return new ArrayList<>();
    }

    Integer id = itemId;
    String name = ItemDatabase.getItemDataName(id);

    List<PurchaseRequest> results = MallPriceManager.getSavedSearch(id, needed, mallOnly);
    if (results != null) {
      if (!Preferences.getBoolean("suppressMallPriceCacheMessages")) {
        KoLmafia.updateDisplay("Using cached search results for " + name + "...");
      }
      // getSavedSearch already filtered out unavailable stores.
      return results;
    }

    results = MallPriceManager.searchMall("\"" + name + "\"", MALL_SEARCH_RESULTS);

    // Flush CoinMasterPurchaseRequests
    results.removeIf(purchaseRequest -> purchaseRequest instanceof CoinMasterPurchaseRequest);

    if (KoLmafia.permitsContinue()) {
      MallPriceManager.mallSearches.put(id, results);
      // searchMall will have saved the mall price if we got any results back (otherwise it
      // doesn't know the item ID). If no results, we should save it ourselves (as -1) here.
      if (results.size() == 0) {
        MallPriceManager.updateMallPrice(itemId, results);
      }
    }

    return filterMallSearch(results, mallOnly);
  }

  public static final List<PurchaseRequest> filterMallSearch(final List<PurchaseRequest> results) {
    return filterMallSearch(results, false);
  }

  private static List<PurchaseRequest> filterMallSearch(
      List<PurchaseRequest> results, boolean mallOnly) {
    return results.stream()
        .filter(PurchaseRequest::canPurchase)
        .filter(request -> !mallOnly || request.isMallStore())
        .collect(Collectors.toList());
  }

  public static final List<PurchaseRequest> searchNPCs(final AdventureResult item) {
    List<PurchaseRequest> results = new ArrayList<>();

    int itemId = item.getItemId();
    if (itemId <= 0) {
      // This should not happen.
      return results;
    }

    PurchaseRequest request = NPCStoreDatabase.getPurchaseRequest(itemId);

    if (request != null) {
      results.add(request);
    }

    return results;
  }

  /** Utility method used to search the mall for a search string */
  public static final List<PurchaseRequest> searchMall(
      final String searchString, final int maximumResults) {
    List<PurchaseRequest> results = new ArrayList<>();

    if (searchString == null) {
      return results;
    }

    if (GenericRequest.abortIfInFightOrChoice()) {
      return results;
    }

    // Format the search string
    String formatted = MallSearchRequest.getSearchString(searchString);

    // Issue the search request
    MallSearchRequest request = newMallSearchRequest(formatted, maximumResults, results);
    RequestThread.postRequest(request);

    // Sort the results by price within name, so that NPC stores are in the
    // appropriate place
    Collections.sort(results, PurchaseRequest.nameComparator);

    return results;
  }

  public static final void searchMall(
      final String searchString, final int maximumResults, final List<String> resultSummary) {
    resultSummary.clear();

    if (searchString == null) {
      return;
    }

    List<PurchaseRequest> results = MallPriceManager.searchMall(searchString, maximumResults);
    PurchaseRequest[] resultsArray = results.toArray(new PurchaseRequest[0]);
    TreeMap<Long, Integer> prices = new TreeMap<>();

    for (PurchaseRequest result : resultsArray) {
      if (result instanceof CoinMasterPurchaseRequest) {
        continue;
      }

      prices.merge(result.getPrice(), purchasableQuantity(result), Integer::sum);
    }

    Long[] priceArray = new Long[prices.size()];
    prices.keySet().toArray(priceArray);

    for (Long aLong : priceArray) {
      resultSummary.add(
          "  "
              + KoLConstants.COMMA_FORMAT.format(prices.get(aLong).intValue())
              + " @ "
              + KoLConstants.COMMA_FORMAT.format(aLong)
              + " meat");
    }
  }

  public static long nthCheapestPrice(int qty, List<PurchaseRequest> results) {
    // Filter out forbidden, ignored, and disabled stores
    List<PurchaseRequest> filtered = filterMallSearch(results);

    // If there are no PurchaseRequests for this item, return -1
    long price = -1;
    for (PurchaseRequest req : filtered) {
      if (req instanceof CoinMasterPurchaseRequest || !req.canPurchaseIgnoringMeat()) {
        continue;
      }
      price = req.getPrice();
      qty -= purchasableQuantity(req);
      if (qty <= 0) {
        return price;
      }
    }
    // Note that if qty > 0, we went through the entire list of results but didn't
    // find enough items for sale. Return the highest price we saw, if so.
    return price;
  }

  public static long updateMallPrice(AdventureResult item, final List<PurchaseRequest> results) {
    return MallPriceManager.updateMallPrice(item.getItemId(), results, false);
  }

  public static long updateMallPrice(int itemId, final List<PurchaseRequest> results) {
    return MallPriceManager.updateMallPrice(itemId, results, false);
  }

  private static long updateMallPrice(
      final int itemId, final List<PurchaseRequest> results, final boolean deferred) {
    if (itemId < 1) {
      return 0;
    }

    long price = MallPriceManager.nthCheapestPrice(NTH_CHEAPEST_COUNT, results);
    MallPriceManager.mallPrices.put(itemId, price);
    // Record actual prices and -1 (meaning "not purchasable")
    if (price != 0) {
      MallPriceDatabase.recordPrice(itemId, price, deferred);
    }

    return price;
  }

  // Check that a particular itemId can even HAVE a "mall price"

  private static boolean validMallItem(final int itemId) {
    return (itemId > 0)
        && (ItemDatabase.isTradeable(itemId) || NPCStoreDatabase.contains(itemId, true));
  }

  // Get the up-to-date "nth cheapest" mall price from cached local mall searches.

  // *** This used to be synchronized because ... something.
  // *** Other accesses/updates to MallPriceManager.mallPrices were not.
  // *** Which is to say, this package wasn't ever REALLY thread safe,
  // *** and synchronizing this single method will not make it so.

  public static long getMallPrice(final int itemId) {
    // Don't waste time if the item is not purchasable.
    if (!validMallItem(itemId)) {
      return 0;
    }

    long price = MallPriceManager.mallPrices.getOrDefault(itemId, 0L);

    if (price == 0L) {
      AdventureResult search = ItemPool.get(itemId, NTH_CHEAPEST_COUNT);
      MallPriceManager.searchMall(search);
      price = MallPriceManager.mallPrices.getOrDefault(itemId, 0L);
    }

    return price;
  }

  private static boolean isFromCurrentRolloverDay(long timestamp) {
    if (timestamp <= 0) {
      return false;
    }

    var now = Statics.DateTimeManager.getRolloverDateTime().toLocalDate();
    var then = Instant.ofEpochSecond(timestamp).atZone(DateTimeManager.ROLLOVER).toLocalDate();
    return then.equals(now);
  }

  public static void cachePriceIfFromCurrentRolloverDay(int itemId, long price, long timestamp) {
    if (price != 0 && isFromCurrentRolloverDay(timestamp)) {
      MallPriceManager.mallPrices.putIfAbsent(itemId, price);
    }
  }

  // Get the up-to-date "nth cheapest" mall price from cached local mall searches.
  //
  // The "count" field of the AdventureResult is meaningful; if it is no greater than
  // NTH_CHEAPEST_COUNT, we'll use a cached mall price, which is the "nth cheapest"
  // price, and return the price to buy "count" items.
  //
  // If it is greater than NTH_CHEAPEST_COUNT, and we have a saved mall search, we'll calculate the
  // total price using the "nth cheapest" price for the first N and the actual price for additional
  // items.
  //
  // If we need to make a mall search to get current results, we will do so - and save the
  // search and the calculated "nth cheapest" price for subsequent calls.

  public static long getMallPrice(final AdventureResult item) {
    // Don't waste time if the item is not purchasable.
    int itemId = item.getItemId();
    if (!validMallItem(itemId)) {
      return 0;
    }

    // If we want to know the price of no more than the "n" of an item, use a cached mall price
    int count = Math.max(1, item.getCount());
    if (count <= NTH_CHEAPEST_COUNT) {
      return MallPriceManager.getMallPrice(itemId) * count;
    }

    // Without a saved search, use a cached mall price or do a mall search
    List<PurchaseRequest> results = MallPriceManager.getSavedSearch(itemId, 0);
    if (results == null) {
      long price = MallPriceManager.mallPrices.getOrDefault(itemId, 0L);
      if (price != 0) {
        return price * count;
      }
      results = MallPriceManager.searchMall(item.getInstance(0));
    }

    // Iterate through the PurchaseRequests accumulating prices.
    int needed = count;
    int found = 0;
    long price = -1;

    long total = 0;

    for (PurchaseRequest req : results) {
      price = req.getPrice();
      int available = purchasableQuantity(req);

      // If we are still looking for the "nth-cheapest price" ...
      if (found < NTH_CHEAPEST_COUNT) {
        // If this store does not have it, simply account for available inventory
        if ((found + available) < NTH_CHEAPEST_COUNT) {
          // Don't add price until we have at least N
          found += available;
          continue;
        }

        // Otherwise, we have found the nth-cheapest price!
        // Tally the total cost of the first N items.
        available -= NTH_CHEAPEST_COUNT - found;
        found = NTH_CHEAPEST_COUNT;
        total = price * NTH_CHEAPEST_COUNT;
        needed -= NTH_CHEAPEST_COUNT;
      }

      // If we exhausted the available inventory of this shop, move to next shop.
      if (available <= 0) {
        continue;
      }

      // Calculate how much of the remaining inventory we will use
      int used = Math.min(available, needed);
      needed -= used;
      found += used;
      total += price * used;

      // If we have found enough for sale, we're done
      if (needed <= 0) {
        return total;
      }
    }

    // If we went through the entire list of results but didn't find enough items for sale, use the
    // last price we saw to fulfill the remainder.
    if (needed > 0) {
      total += price * needed;
    }

    return total;
  }

  // Look for the shared Mall price from the MallPriceDatabase. If present and
  // not "too old", this is the price to purchase the "nth cheapest" item.
  //
  // If it is too old or not present, look in the prices cached from local mall searches,
  // possibly resulting in a new mall search and an updated cached "nth cheapest" price.

  public static long getMallPrice(AdventureResult item, float maxAge) {
    int itemId = item.getItemId();
    int count = Math.max(1, item.getCount());
    return MallPriceManager.getMallPrice(itemId, maxAge) * count;
  }

  public static long getMallPrice(int itemId, float maxAge) {
    if (!validMallItem(itemId)) {
      return 0;
    }

    if (maxAge > 0.0) {

      long price = MallPriceDatabase.getPrice(itemId);
      float age = MallPriceDatabase.getAge(itemId);
      if (price > 0 && age <= maxAge) {
        return price;
      }
    }

    // If this item is not in the database, or too old, look at local cache.
    return MallPriceManager.getMallPrice(itemId);
  }

  public static int getMallPrices(AdventureResult[] items, float maxAge) {
    // Count how many items we retrieved
    int count = 0;

    try {
      for (AdventureResult item : items) {
        int itemId = item.getItemId();
        if (!validMallItem(itemId)) {
          continue;
        }
        long price = MallPriceDatabase.getPrice(itemId);
        if (price > 0 && MallPriceDatabase.getAge(itemId) <= maxAge) {
          continue;
        }
        if (MallPriceManager.mallPrices.getOrDefault(itemId, 0L) == 0) {
          AdventureResult search = item.getInstance(NTH_CHEAPEST_COUNT);
          List<PurchaseRequest> results = MallPriceManager.searchMall(search);
          MallPriceManager.flushCache(itemId);
          MallPriceManager.updateMallPrice(itemId, results, true);
          MallPriceManager.mallSearches.put(itemId, results);
          ++count;
        }
      }
    } finally {
      RequestLogger.printLine("Updating mallprices.txt with " + count + " prices.");
      MallPriceDatabase.writePrices();
    }

    return count;
  }

  public static int getMallPrices(String category) {
    return getMallPrices(category, "");
  }

  public static int getMallPrices(String category, String tiers) {
    // Validate the category. KoL will accept any category, but unknown
    // categories are the same as "allItems"
    // That takes a long time - and if the caller really wants it, so be it -
    // but don't do it for typos
    if (!MallPriceManager.validCategories.contains(category)) {
      return 0;
    }

    if (GenericRequest.abortIfInFightOrChoice()) {
      return 0;
    }

    // api.php doesn't return the changes directly, so we use a helper field
    MallPriceManager.pricesUpdated = 0;
    // Converts player provided argument "crapp EPICNESS good" into api.php accepted "good,EPIC"
    String normalizedTiers =
        Arrays.stream(CONSUMABLE_TIERS).filter(tiers::contains).collect(Collectors.joining(","));
    ApiRequest.updateMallPrices(category, normalizedTiers);
    return MallPriceManager.pricesUpdated;
  }

  /**
   * The cheapest listings of every item in a Mall search category, as returned by
   * api.php?what=mallprices
   *
   * @param json What api.php responded with
   */
  public static void parseMallPrices(final JSONObject json) {
    // If the response doesn't have enough information
    if (!MallPriceManager.canRecordPrices(json)) {
      return;
    }

    var items = json.getJSONArray("items");
    Map<Integer, List<PurchaseRequest>> itemResults = new HashMap<>();

    for (int i = 0; i < items.size(); ++i) {
      var item = items.getJSONObject(i);
      int itemId;

      // Resolve item by descid for potentially unknown items when 'descid' exists, falling back to
      // itemid
      if (item.containsKey("descid")) {
        itemId = ItemDatabase.getItemIdFromDescription(item.getString("descid"));

        // If item is unknown, fallback to item id
        if (itemId < 0) {
          itemId = item.getIntValue("id");
        }
      } else {
        itemId = item.getIntValue("id");
      }

      // If unknown item
      if (itemId <= 0 || ItemDatabase.getItemName(itemId) == null) {
        continue;
      }

      List<PurchaseRequest> results = itemResults.computeIfAbsent(itemId, _ -> new ArrayList<>());

      results.addAll(NPCStoreDatabase.getAvailablePurchaseRequests(itemId));
      results.addAll(CoinmastersDatabase.getAllPurchaseRequests(itemId));

      // Stores can be empty, notably when every seller is at mall max
      var stores = item.getJSONArray("stores");

      for (int j = 0; j < stores.size(); ++j) {
        var store = stores.getJSONObject(j);
        int quantity = store.getIntValue("quantity");
        int limit = store.getIntValue("limit");
        int remaining = limit == 0 ? quantity : Math.max(0, limit - store.getIntValue("bought"));

        results.add(
            new MallPurchaseRequest(
                itemId,
                quantity,
                store.getIntValue("id"),
                null,
                store.getLongValue("price"),
                remaining,
                remaining > 0));
      }
    }

    MallPriceManager.pricesUpdated = MallPriceManager.updateMallPrices(itemResults);
  }

  /** Whether a response holds every field needed to update internal prices */
  private static boolean canRecordPrices(final JSONObject jsonObject) {
    // If we can't figure out the count, or the count is less than our minimum
    if (!jsonObject.containsKey("count")
        || jsonObject.getIntValue("count", 0) < MallPriceManager.NTH_CHEAPEST_COUNT) {
      return false;
    }

    var items = jsonObject.getJSONArray("items");

    // If items are missing
    if (items == null || items.isEmpty()) {
      return false;
    }

    for (int i = 0; i < items.size(); ++i) {
      var item = items.getJSONObject(i);
      // If item has no identifier (ignoring name)
      if (!item.containsKey("id") && !item.containsKey("descid")) {
        return false;
      }
      var stores = item.getJSONArray("stores");
      // If stores were not part of the response
      if (stores == null) {
        return false;
      }

      // If stores is empty, it doesn't invalidate the response
      if (stores.isEmpty()) continue;

      // Return if the store contains all the information we need
      return stores.getJSONObject(0).keySet().containsAll(STORE_FIELDS);
    }

    // We failed to find an item that has a non-empty array of stores
    // But as 'count' was not 0, the response is usable
    return true;
  }

  private static int updateMallPrices(final Map<Integer, List<PurchaseRequest>> itemResults) {
    if (itemResults.isEmpty()) {
      return 0;
    }

    // Count how many items we retrieved
    int count = 0;

    try {
      for (var entry : itemResults.entrySet()) {
        var itemId = entry.getKey();
        var prs =
            entry.getValue().stream()
                .filter(x -> !(x instanceof CoinMasterPurchaseRequest))
                .sorted(PurchaseRequest.priceComparator)
                .collect(Collectors.toCollection(ArrayList::new));
        MallPriceManager.flushCache(itemId);
        MallPriceManager.updateMallPrice(itemId, prs, true);
        MallPriceManager.mallSearches.put(itemId, prs);
        ++count;
      }
    } finally {
      RequestLogger.printLine("Updating mallprices.txt with " + count + " prices.");
      MallPriceDatabase.writePrices();
    }

    return count;
  }
}
