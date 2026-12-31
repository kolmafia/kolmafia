package net.sourceforge.kolmafia.request;

import java.util.EnumSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.sourceforge.kolmafia.AdventureResult;
import net.sourceforge.kolmafia.AdventureResult.AdventureLongCountResult;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.KoLConstants;
import net.sourceforge.kolmafia.KoLConstants.ConsumptionType;
import net.sourceforge.kolmafia.KoLConstants.MafiaState;
import net.sourceforge.kolmafia.KoLmafia;
import net.sourceforge.kolmafia.RequestLogger;
import net.sourceforge.kolmafia.RequestThread;
import net.sourceforge.kolmafia.objectpool.EffectPool;
import net.sourceforge.kolmafia.objectpool.ItemPool;
import net.sourceforge.kolmafia.objectpool.SkillPool;
import net.sourceforge.kolmafia.persistence.ConcoctionDatabase;
import net.sourceforge.kolmafia.persistence.ConsumablesDatabase;
import net.sourceforge.kolmafia.persistence.DailyLimitDatabase;
import net.sourceforge.kolmafia.persistence.HolidayDatabase;
import net.sourceforge.kolmafia.persistence.ItemDatabase;
import net.sourceforge.kolmafia.persistence.ItemDatabase.Attribute;
import net.sourceforge.kolmafia.persistence.MonsterDatabase.Element;
import net.sourceforge.kolmafia.preferences.Preferences;
import net.sourceforge.kolmafia.request.coinmaster.shop.JarlsbergRequest;
import net.sourceforge.kolmafia.session.InventoryManager;
import net.sourceforge.kolmafia.session.ResponseTextParser;
import net.sourceforge.kolmafia.session.ResultProcessor;
import net.sourceforge.kolmafia.ui.UserInterfaceManager;
import net.sourceforge.kolmafia.utilities.InputFieldUtilities;
import net.sourceforge.kolmafia.utilities.StringUtilities;

public class EatItemRequest extends UseItemRequest {
  private static final Pattern FORTUNE_PATTERN =
      Pattern.compile("<font size=1>(Lucky numbers: (\\d+), (\\d+), (\\d+))</td>");
  private static final Pattern INSUFFICIENT_QUANTITY_PATTERN =
      Pattern.compile("You only have (\\d+) of those, not (\\d+)");
  private static final Pattern MAYONEX_PATTERN =
      Pattern.compile("Force of Mayo Be With You</b><br>\\(duration: (\\d+) Adventure");
  private static final Pattern PIRATE_FORK_PATTERN =
      Pattern.compile("You reach over and grab some (.*?) off of a random passerby's plate");

  private static int ignorePrompt = 0;
  private static int askedAboutMilk = 0;
  private static int askedAboutLunch = 0;
  private static int askedAboutGarish = 0;
  private static int askedAboutMayodiol = 0;
  private static int askedAboutRecordHunger = 0;
  private static AdventureResult queuedFoodHelper = null;
  private static int queuedFoodHelperCount = 0;
  public static int foodConsumed = 0;
  public static boolean timeSpinnerUsed = false;

  public EatItemRequest(final AdventureResult item) {
    super(ItemDatabase.getConsumptionType(item.getItemId()), item);
  }

  @Override
  public int getAdventuresUsed() {
    if (this.itemUsed.getItemId() == ItemPool.BLACK_PUDDING) {
      // Items that can redirect to a fight
      return this.itemUsed.getCount();
    }

    return 0;
  }

  private static void logConsumption(String message) {
    RequestLogger.updateSessionLog(message);
    RequestLogger.printLine(message);
  }

  public static final void ignorePrompt() {
    EatItemRequest.ignorePrompt = KoLCharacter.getUserId();
  }

  public static final void clearFoodHelper() {
    EatItemRequest.queuedFoodHelper = null;
    EatItemRequest.queuedFoodHelperCount = 0;
  }

  public static final AdventureResult currentFoodHelper() {
    return (EatItemRequest.queuedFoodHelper != null && EatItemRequest.queuedFoodHelperCount > 0)
        ? EatItemRequest.queuedFoodHelper.getInstance(EatItemRequest.queuedFoodHelperCount)
        : null;
  }

  public static int maximumUses(final int itemId, final String itemName, final int fullness) {
    if (KoLCharacter.isGreyGoo()) {
      // If we ever track what items have already been absorbed this ascension, this is a great
      // place to use those data.
      return 1;
    }

    if (KoLCharacter.isJarlsberg() && !JarlsbergRequest.isJarlsbergian(itemId)) {
      UseItemRequest.limiter = "its non-Jarlsbergian nature";
      return 0;
    }

    var notes = ConsumablesDatabase.getNotes(itemName);

    if (KoLCharacter.inZombiecore()
        && itemId != ItemPool.STEEL_STOMACH
        && (notes == null || !notes.startsWith("Zombie Slayer"))) {
      UseItemRequest.limiter = "it not being a brain";
      return 0;
    }

    if (KoLCharacter.inNuclearAutumn() && ConsumablesDatabase.getFullness(itemName) > 1) {
      UseItemRequest.limiter = "your narrow, mutated throat";
      return 0;
    }

    if (KoLCharacter.isVampyre()
        && itemId != ItemPool.MAGICAL_SAUSAGE
        && (notes == null || !notes.startsWith("Vampyre"))) {
      UseItemRequest.limiter = "your lust for blood";
      return 0;
    } else if (!KoLCharacter.isVampyre() && notes != null && notes.startsWith("Vampyre")) {
      UseItemRequest.limiter = "not being a Vampyre";
      return 0;
    }

    switch (itemId) {
      case ItemPool.GHOST_PEPPER -> {
        if (Preferences.getInteger("ghostPepperTurnsLeft") > 0) {
          UseItemRequest.limiter = "still working on the last one";
          return 0;
        }
        return 1;
      }
      case ItemPool.SPAGHETTI_BREAKFAST -> {
        // This is your breakfast, you need to eat it first thing
        if (KoLCharacter.getStomachCapacity() == 0) {
          UseItemRequest.limiter = "cannot eat";
          return 0;
        }
        if (KoLCharacter.getFullness() > 0) {
          UseItemRequest.limiter = "have already eaten";
          return 0;
        }
      }
    }

    var dailyLimit = DailyLimitDatabase.DailyLimitType.EAT.getDailyLimit(itemId);
    if (dailyLimit != null) {
      UseItemRequest.limiter = dailyLimit.getLimitReason();
      var usesRemaining = dailyLimit.getUsesRemaining();
      return switch (itemId) {
        case ItemPool.SPAGHETTI_BREAKFAST ->
            usesRemaining - ConcoctionDatabase.queuedSpaghettiBreakfast;
        case ItemPool.AFFIRMATION_COOKIE ->
            usesRemaining - ConcoctionDatabase.queuedAffirmationCookies;
        default -> usesRemaining;
      };
    }

    int limit = KoLCharacter.getStomachCapacity();
    int fullnessLeft = limit - KoLCharacter.getFullness();
    UseItemRequest.limiter = "fullness";
    return fullness == 0 ? Integer.MAX_VALUE : fullnessLeft / fullness;
  }

  @Override
  public void run() {
    if (GenericRequest.abortIfInFightOrChoice()) {
      return;
    }

    int count = this.itemUsed.getCount();
    String name = this.itemUsed.getName();
    int itemId = this.itemUsed.getItemId();

    if (this.consumptionType == ConsumptionType.FOOD_HELPER) {
      if (!InventoryManager.retrieveItem(this.itemUsed)) {
        KoLmafia.updateDisplay(MafiaState.ERROR, "Helper not available.");
        return;
      }

      if (this.itemUsed.equals(EatItemRequest.queuedFoodHelper)) {
        EatItemRequest.queuedFoodHelperCount += count;
      } else {
        EatItemRequest.queuedFoodHelper = this.itemUsed;
        EatItemRequest.queuedFoodHelperCount = count;
      }

      KoLmafia.updateDisplay(
          name + " queued for next " + count + " food" + (count == 1 ? "" : "s") + " eaten.");

      return;
    }

    if (!ConsumablesDatabase.meetsLevelRequirement(name)) {
      UseItemRequest.lastUpdate = "Insufficient level to consume " + this.itemUsed;
      KoLmafia.updateDisplay(MafiaState.ERROR, UseItemRequest.lastUpdate);
      return;
    }

    UseItemRequest.lastUpdate = "";

    int maximumUses = UseItemRequest.maximumUses(itemId, this.consumptionType);
    if (maximumUses < count) {
      KoLmafia.updateDisplay(
          "(usable quantity of "
              + this.itemUsed
              + " is limited to "
              + maximumUses
              + " by "
              + UseItemRequest.limiter
              + ")");
      this.itemUsed = this.itemUsed.getInstance(maximumUses);
      count = this.itemUsed.getCount();
    }

    if (count < 1) {
      return;
    }

    if (!EatItemRequest.sequentialConsume(itemId)
        && !InventoryManager.retrieveItem(this.itemUsed)) {
      return;
    }

    // If it's food we're consuming, we have a MayoMinder set, and we are autostocking it, do so
    // Don't get Mayostat if it's a 1 fullness food, or it'd be wasted
    // Don't get Mayodiol if it'd cause you to overdrink
    // Don't get Mayoflex if the food does not give adventures
    String minderSetting = Preferences.getString("mayoMinderSetting");
    AdventureResult workshedItem = CampgroundRequest.getCurrentWorkshedItem();
    if (consumptionType == ConsumptionType.EAT
        && !ConcoctionDatabase.isMayo(itemId)
        && !minderSetting.equals("")
        && Preferences.getBoolean("autoFillMayoMinder")
        && !(minderSetting.equals("Mayostat") && ConsumablesDatabase.getFullness(name) == 1)
        && !(minderSetting.equals("Mayodiol")
            && KoLCharacter.getLiverCapacity() == KoLCharacter.getInebriety())
        && !(minderSetting.equals("Mayoflex")
            && ConsumablesDatabase.getBaseAdventureRange(name).equals("0"))
        && workshedItem != null
        && workshedItem.getItemId() == ItemPool.MAYO_CLINIC) {
      int mayoCount = Preferences.getString("mayoInMouth").equals("") ? 0 : 1;
      if (count > mayoCount && ConsumablesDatabase.getFullness(name) != 0) {
        InventoryManager.retrieveItem(minderSetting, count - mayoCount);
      }
    }

    int iterations = 1;
    int origCount = count;

    // The miracle of "consume some" does not apply to black puddings
    if (origCount > 1
        && (EatItemRequest.singleConsume(itemId)
            || (EatItemRequest.sequentialConsume(itemId)
                && InventoryManager.getCount(itemId) < origCount))) {
      iterations = origCount;
      this.itemUsed = this.itemUsed.getInstance(1);
      count = this.itemUsed.getCount();
    }

    String originalURLString = this.getURLString();

    for (int i = 1; i <= iterations && KoLmafia.permitsContinue(); ++i) {
      EatItemRequest.foodConsumed = i - 1;
      if (!this.allowFoodConsumption()) {
        KoLmafia.updateDisplay(MafiaState.ERROR, "Aborted eating " + count + " " + name + ".");
        return;
      }

      this.constructURLString(originalURLString);
      this.useOnce(i, iterations, "Eating");
    }

    if (KoLmafia.permitsContinue()) {
      EatItemRequest.foodConsumed = origCount;
      KoLmafia.updateDisplay("Finished eating " + origCount + " " + name + ".");
    }
  }

  @Override
  public void useOnce(
      final int currentIteration, final int totalIterations, String useTypeAsString) {
    UseItemRequest.lastUpdate = "";

    // Check to make sure the character has the item in their
    // inventory first - if not, report the error message and
    // return from the method.

    if (!InventoryManager.retrieveItem(this.itemUsed)) {
      UseItemRequest.lastUpdate = "Insufficient items to use.";
      return;
    }

    if (this.consumptionType == ConsumptionType.USE_MULTIPLE && this.itemUsed.getCount() > 1) {
      this.addFormField("action", "useitem");
    }

    this.addFormField("ajax", "1");
    this.addFormField("quantity", String.valueOf(this.itemUsed.getCount()));

    if (EatItemRequest.queuedFoodHelper != null && EatItemRequest.queuedFoodHelperCount > 0) {
      int helperItemId = EatItemRequest.queuedFoodHelper.getItemId();
      switch (helperItemId) {
        case ItemPool.SCRATCHS_FORK:
          // Check it can be safely used
          UseItemRequest.lastUpdate = UseItemRequest.elementalHelper("Hotform", Element.HOT, 1000);
          if (!UseItemRequest.lastUpdate.equals("")) {
            KoLmafia.updateDisplay(MafiaState.ERROR, UseItemRequest.lastUpdate);
            EatItemRequest.queuedFoodHelper = null;
            return;
          }
        // deliberate fallthrough
        case ItemPool.FUDGE_SPORK:
          // Items submitted with utensil
          this.addFormField("utensil", String.valueOf(helperItemId));
          break;
        default:
          // Autoused helpers are ignored
          this.removeFormField("utensil");
      }
      EatItemRequest.queuedFoodHelperCount -= 1;
    } else {
      this.removeFormField("utensil");
    }

    super.runOneIteration(currentIteration, totalIterations, useTypeAsString);
  }

  private static boolean singleConsume(final int itemId) {
    // Consume one at a time when a helper is involved.
    // Multi-consume with a helper actually DOES work, even though
    // there is no interface for doing so in game, but that's
    // probably not something that should be relied on.
    if (EatItemRequest.queuedFoodHelper != null && EatItemRequest.queuedFoodHelperCount > 0) {
      return true;
    }

    return switch (itemId) {
      // Multi-eating s'mores doesn't update the smoresEaten
      // preference correctly.
      case ItemPool.SMORE,
          // Eating a black pudding can lead to a combat with no
          // feedback about how many were successfully eaten
          // before the combat.
          ItemPool.BLACK_PUDDING ->
          true;
      default -> false;
    };
  }

  private static boolean sequentialConsume(final int itemId) {
    return switch (itemId) {
      // Allow multiple pies to be made and eaten with only one key.
      case ItemPool.BORIS_PIE, ItemPool.JARLSBERG_PIE, ItemPool.SNEAKY_PETE_PIE -> true;
      default -> false;
    };
  }

  private boolean allowFoodConsumption() {
    int count = this.itemUsed.getCount();
    String itemName = this.itemUsed.getName();

    return EatItemRequest.allowFoodConsumption(itemName, count);
  }

  public static final boolean allowFoodConsumption(String itemName, int count) {
    int itemId = ItemDatabase.getItemId(itemName);

    if (!UserInterfaceManager.get().hasOpenWindows()) {
      return true;
    }

    // Before prompt suppression as it contains automation
    if (!askAboutGarish(itemName)) {
      return false;
    }

    if (EatItemRequest.ignorePrompt == KoLCharacter.getUserId()) {
      return true;
    }

    if (!askAboutMayodiol(itemId)) {
      return false;
    }

    if (!EatItemRequest.askAboutMilk(itemName, count)) {
      return false;
    }

    if (!UseItemRequest.askAboutPvP(itemName)) {
      return false;
    }

    // If we are not a Pastamancer, that's good enough. If we are,
    // make sure the player isn't going to accidentally scuttle the
    // stupid Spaghettihose trophy.
    if (!KoLCharacter.isPastamancer()) {
      return true;
    }

    // If carboLoading is 0, it doesn't matter what you eat.
    // If it's 1, this might be normal aftercore eating.
    // If it's 10, the character will qualify for the trophy
    int carboLoading = Preferences.getInteger("carboLoading");
    if (carboLoading <= 1 || carboLoading >= 10) {
      return true;
    }

    // If the food is not made with noodles, no fear
    if (ConcoctionDatabase.noodleCreation(itemId) == null) {
      return true;
    }

    // Nag
    return InputFieldUtilities.confirm(
        "Eating pasta with only "
            + carboLoading
            + " levels of Carboloading will ruin your chance to get the Spaghettihose trophy. Are you sure?");
  }

  public static boolean askAboutMilk(final String name, final int count) {
    // If user specifically said not to worry about milk, don't nag
    int myUserId = KoLCharacter.getUserId();
    if (EatItemRequest.ignorePrompt == myUserId) {
      return true;
    }

    // If the item doesn't give any adventures, it won't benefit from using milk
    String note = ConsumablesDatabase.getNotes(name);
    String advGain = ConsumablesDatabase.getBaseAdventureRange(name);
    if (advGain.equals("0")) {
      if (note == null || !note.contains("Unspaded")) {
        return true;
      }
    }

    // If we are not in Axecore, don't even consider Lunch
    if (!KoLCharacter.inAxecore()) {
      EatItemRequest.askedAboutLunch = myUserId;
    }

    // If we are not in Nuclear Autumn or don't have 7th Floor, don't even consider Record Hunger
    if (!KoLCharacter.inNuclearAutumn() || Preferences.getInteger("falloutShelterLevel") < 7) {
      EatItemRequest.askedAboutRecordHunger = myUserId;
    }

    boolean skipMilkNag = (EatItemRequest.askedAboutMilk == myUserId);
    boolean skipLunchNag = (EatItemRequest.askedAboutLunch == myUserId);
    boolean skipRecordHungerNag = (EatItemRequest.askedAboutRecordHunger == myUserId);

    // If we've already asked about milk and/or lunch or record hunger, don't nag
    if (skipMilkNag && skipLunchNag && skipRecordHungerNag) {
      return true;
    }

    // See if the character can cast Song of the Glorious Lunch
    boolean canLunch = KoLCharacter.inAxecore() && KoLCharacter.hasSkill(SkillPool.GLORIOUS_LUNCH);

    // See if the character has (or can buy) a milk of magnesium.
    boolean canMilk = InventoryManager.itemAvailable(ItemPool.MILK_OF_MAGNESIUM);

    // If you either can't get or don't care about both effects, don't nag
    if ((!canLunch || skipLunchNag) && (!canMilk || skipMilkNag) && skipRecordHungerNag) {
      return true;
    }

    // Calculate how much fullness we are about to add

    int fullness = ConsumablesDatabase.getFullness(name);
    int consumptionTurns = count * fullness;

    // Check for Glorious Lunch
    if (!skipLunchNag && canLunch) {
      // See if already have enough of the Glorious Lunch effect
      int lunchTurns = ConsumablesDatabase.GLORIOUS_LUNCH.getCount(KoLConstants.activeEffects);

      if (lunchTurns < consumptionTurns) {
        String message =
            lunchTurns > 0
                ? "Song of the Glorious Lunch will run out before you finish eating that. Are you sure?"
                : "Are you sure you want to eat without Song of the Glorious Lunch?";
        if (!InputFieldUtilities.confirm(message)) {
          return false;
        }

        EatItemRequest.askedAboutLunch = myUserId;
      }
    }

    // Check for Got Milk
    if (!skipMilkNag && canMilk) {
      // Certain foods do not benefit from milk of magnesium
      // This is not fully spaded yet, but magical sausages
      // (a size 0 food) do not. Assume true of all size 0.
      if (consumptionTurns > 0) {
        // See if already used milk of magnesium today
        boolean milkUsed = Preferences.getBoolean("_milkOfMagnesiumUsed");
        boolean milkActive = Preferences.getBoolean("milkOfMagnesiumActive");

        if (!milkUsed && !milkActive) {
          String message = "Are you sure you want to eat without milk?";
          if (!InputFieldUtilities.confirm(message)) {
            return false;
          }

          EatItemRequest.askedAboutMilk = myUserId;
        }
      }
    }

    // Check for Record Hunger
    if (!skipRecordHungerNag) {
      // See if already have Record Hunger effect
      int recordHungerTurns =
          ConsumablesDatabase.RECORD_HUNGER.getCount(KoLConstants.activeEffects);

      if (recordHungerTurns < 1) {
        String message = "Are you sure you want to eat without Record Hunger?";
        if (!InputFieldUtilities.confirm(message)) {
          return false;
        }

        EatItemRequest.askedAboutRecordHunger = myUserId;
      }
    }

    return true;
  }

  private static boolean askAboutGarish(String itemName) {
    // Only affects lasagna
    if (!ConsumablesDatabase.isLasagna(ItemDatabase.getItemId(itemName))) {
      return true;
    }

    // If you've got Garish, or it's Monday, no need to ask
    if (KoLConstants.activeEffects.contains(EffectPool.get(EffectPool.GARISH))
        || HolidayDatabase.isMonday()) {
      return true;
    }

    // If we've already asked about Garish, don't nag
    if (EatItemRequest.askedAboutGarish == KoLCharacter.getUserId()) {
      return true;
    }

    // If we don't have skill, all summons are used, and we can't get one, no need to ask
    if ((!KoLCharacter.hasSkill(SkillPool.CLIP_ART)
            || UseSkillRequest.getUnmodifiedInstance(SkillPool.CLIP_ART).getMaximumCast() == 0)
        && !InventoryManager.itemAvailable(ItemPool.FIELD_GAR_POTION)) {
      return true;
    }

    // If autoGarish is true, get Gar-ish
    if (Preferences.getBoolean("autoGarish")) {
      RequestThread.postRequest(UseItemRequest.getInstance(ItemPool.FIELD_GAR_POTION));
      if (!KoLConstants.activeEffects.contains(EffectPool.get(EffectPool.GARISH))) {
        KoLmafia.updateDisplay(MafiaState.ERROR, "Failed to use Potion of the Field Gar.");
        return false;
      } else {
        return true;
      }
    }

    if (EatItemRequest.ignorePrompt != KoLCharacter.getUserId()
        && !InputFieldUtilities.confirm(
            "Are you sure you want to eat Lasagna without Potion of the Field Gar ?")) {
      return false;
    }

    EatItemRequest.askedAboutGarish = KoLCharacter.getUserId();

    return true;
  }

  private static boolean askAboutMayodiol(final int id) {
    // If we've already asked about Mayodiol, don't nag
    if (EatItemRequest.askedAboutMayodiol == KoLCharacter.getUserId()) {
      return true;
    }

    // If we're not at drunk limit, it's ok
    if (KoLCharacter.getLiverCapacity() != KoLCharacter.getInebriety()) {
      return true;
    }

    // If it's Mayo, warning is only needed if Mayodiol
    if (ConcoctionDatabase.isMayo(id)) {
      if (id == ItemPool.MAYODIOL) {
        if (!InputFieldUtilities.confirm(
            "Putting this in your mouth will cause you to overdrink with the next food, are you sure ?")) {
          return false;
        }
      } else {
        return true;
      }
    } else {
      // It's food
      // If we will use MayoMinder to automatically use Mayodiol, warn
      if (Preferences.getString("mayoInMouth").equals("")
          && Preferences.getString("mayoMinderSetting").equals("Mayodiol")
          && InventoryManager.hasItem(ItemPool.MAYODIOL)) {
        if (!InputFieldUtilities.confirm(
            "Eating this will cause you to overdrink due to Mayodiol in inventory with Mayo Minder&trade; set to use it, are you sure ?")) {
          return false;
        }
      }
      // If we already have Mayodiol in our mouth, warn
      else if (Preferences.getString("mayoInMouth").equals("Mayodiol")) {
        if (!InputFieldUtilities.confirm(
            "Eating this will cause you to overdrink due to Mayodiol in your mouth, are you sure ?")) {
          return false;
        }
      }
      // Otherwise no warning needed
      else {
        return true;
      }
    }

    EatItemRequest.askedAboutMayodiol = KoLCharacter.getUserId();

    return true;
  }

  public static final void parseConsumption(
      final AdventureResult item,
      final AdventureResult helper,
      final String responseText,
      final boolean showHTML) {
    // Make sure the global value is reset before returning
    boolean timeSpinnerUsed = EatItemRequest.timeSpinnerUsed;
    EatItemRequest.timeSpinnerUsed = false;

    int itemId = item.getItemId();
    EnumSet<Attribute> attrs = ItemDatabase.getAttributes(itemId);

    // Handle item-specific consumption failure
    switch (itemId) {
      case ItemPool.FORTUNE_COOKIE -> {
        if (responseText.contains("You brutally smash the fortune cookie")) {
          ResultProcessor.processResult(item.getNegation());
          return;
        }
      }
      case ItemPool.CARTON_OF_SNAKE_MILK -> {
        if (responseText.contains("cream cheese")) {
          ResultProcessor.processResult(item.getNegation());
          return;
        }
      }
      case ItemPool.GHOST_PEPPER -> {
        if (responseText.contains("You shouldn't eat one of those")) {
          // If we weren't already tracking this, update the pref defensively
          if (Preferences.getInteger("ghostPepperTurnsLeft") == 0) {
            Preferences.setInteger("ghostPepperTurnsLeft", 4);
          }
          UseItemRequest.lastUpdate = "You already have a ghost pepper terrifying your innards.";
          KoLmafia.updateDisplay(MafiaState.ERROR, UseItemRequest.lastUpdate);
          return;
        }
      }
    }

    // You're really, really hungry, but that isn't what you're hungry for.
    if (KoLCharacter.inZombiecore() && responseText.contains("that isn't what you're hungry for")) {
      UseItemRequest.lastUpdate = "You can only eat tasty, tasty brains.";
      KoLmafia.updateDisplay(MafiaState.ERROR, UseItemRequest.lastUpdate);
      return;
    }

    // Breakfast has to be the first thing you eat in a day. That's what breakfast means.
    if (responseText.contains("That's what breakfast means")) {
      UseItemRequest.lastUpdate = "A spaghetti breakfast must be your the first food of the day.";
      KoLmafia.updateDisplay(MafiaState.ERROR, UseItemRequest.lastUpdate);
      return;
    }

    // You may only eat one of those per day.
    if (responseText.contains("may only eat one of those per day")) {
      UseItemRequest.lastUpdate = "You may only eat one of those per day.";
      KoLmafia.updateDisplay(MafiaState.ERROR, UseItemRequest.lastUpdate);
      if (itemId == ItemPool.AFFIRMATION_COOKIE) {
        Preferences.setBoolean("_affirmationCookieEaten", true);
      }
      return;
    }

    if (responseText.contains("You may only eat one of those per lifetime")) {
      UseItemRequest.lastUpdate = "You may only eat one of those per lifetime.";
      KoLmafia.updateDisplay(MafiaState.ERROR, UseItemRequest.lastUpdate);
      switch (itemId) {
        case ItemPool.DEEP_DISH_OF_LEGEND -> Preferences.setBoolean("deepDishOfLegendEaten", true);
        case ItemPool.CALZONE_OF_LEGEND -> Preferences.setBoolean("calzoneOfLegendEaten", true);
        case ItemPool.PIZZA_OF_LEGEND -> Preferences.setBoolean("pizzaOfLegendEaten", true);
      }
      return;
    }

    // You can only use one pirate fork per day.
    if (responseText.contains("only use one pirate fork per day")) {
      UseItemRequest.lastUpdate = "You may only eat from the pirate fork once per day.";
      KoLmafia.updateDisplay(MafiaState.ERROR, UseItemRequest.lastUpdate);
      Preferences.setBoolean("_pirateForkUsed", true);
      return;
    }

    // Food is restricted by Standard.
    if (responseText.contains("That item is too old to be used on this path")) {
      UseItemRequest.lastUpdate = item.getName() + " is too old to be used on this path.";
      KoLmafia.updateDisplay(MafiaState.ERROR, UseItemRequest.lastUpdate);
      return;
    }

    // You only have 1 of those, not 2
    Matcher quantityMatcher = EatItemRequest.INSUFFICIENT_QUANTITY_PATTERN.matcher(responseText);
    if (quantityMatcher.find()) {
      int count = StringUtilities.parseInt(quantityMatcher.group(1));
      int requested = StringUtilities.parseInt(quantityMatcher.group(2));
      UseItemRequest.lastUpdate = "You only have " + count + " of those, not " + requested;
      KoLmafia.updateDisplay(MafiaState.ERROR, UseItemRequest.lastUpdate);
      return;
    }

    if (attrs.contains(Attribute.MESSAGE)) {
      // The item is not consumed.
      UseItemRequest.showItemUsage(showHTML, responseText);
      return;
    }

    int failureIndex = responseText.indexOf("too full");
    if (failureIndex != -1) {
      int fullness = ConsumablesDatabase.getFullness(item.getName());
      int count = item.getCount();

      UseItemRequest.lastUpdate = "Consumption limit reached.";
      KoLmafia.updateDisplay(MafiaState.ERROR, UseItemRequest.lastUpdate);

      // If we have no fullness data for this item, we can't tell what,
      // if anything, consumption did to our fullness.
      if (fullness == 0) {
        return;
      }

      // Each separator before the failure represents a successful eating attempt.
      String separator = "<center><b>and then...</b></center>";
      int couldEat =
          Math.min(
              count - 1,
              responseText.substring(0, failureIndex).split(Pattern.quote(separator), -1).length
                  - 1);
      if (couldEat > 0) {
        EatItemRequest.handleSuccessfulConsumption(
            item.getInstance(couldEat), helper, responseText, timeSpinnerUsed);
      }

      // We know that KoL did not let us eat as many as we
      // requested, so adjust for how many we could eat.
      if (fullness > 0) {
        int estimatedFullness = KoLCharacter.getStomachCapacity() - fullness + 1;
        if (estimatedFullness > KoLCharacter.getFullness()) {
          KoLCharacter.setFullness(estimatedFullness);
        }
      }
      KoLCharacter.updateStatus();

      return;
    }

    EatItemRequest.handleSuccessfulConsumption(item, helper, responseText, timeSpinnerUsed);
  }

  private static void handleSuccessfulConsumption(
      final AdventureResult item,
      final AdventureResult helper,
      final String responseText,
      final boolean timeSpinnerUsed) {
    int itemId = item.getItemId();
    EnumSet<Attribute> attrs = ItemDatabase.getAttributes(itemId);
    boolean shouldUpdateFullness = !responseText.contains(" Fullness");

    // Check for consumption helpers, which will need to be removed
    // from inventory if they were successfully used.

    if (helper != null) {
      // Check for success message, since there are multiple
      // ways these could fail:

      boolean success = true;

      switch (helper.getItemId()) {
        case ItemPool.SCRATCHS_FORK:

          // "You eat the now piping-hot <food> -- it's
          // sizzlicious! The salad fork cools, and you
          // discard it."

          if (responseText.contains("The salad fork cools")) {
            Preferences.setBoolean("_saladForkUsed", true);
          } else {
            success = false;
            // Only special failure case to care about, since it lets us fix the preference
            if (responseText.contains("You may only use one of those per day.")) {
              Preferences.setBoolean("_saladForkUsed", true);
            }
          }
          break;

        case ItemPool.FUDGE_SPORK:

          // "You eat the <food> with your fudge spork,
          // and then you eat your fudge spork. How sweet it is!"

          if (responseText.contains("you eat your fudge spork")) {
            Preferences.setBoolean("_fudgeSporkUsed", true);
          } else {
            success = false;
          }
          break;
      }

      if (!success) {
        UseItemRequest.lastUpdate = "Consumption helper failed.";
        KoLmafia.updateDisplay(MafiaState.ERROR, UseItemRequest.lastUpdate);
        return;
      }

      // Remove the consumption helper from inventory.
      ResultProcessor.processResult(helper.getNegation());
    }

    ConsumptionType consumptionType = UseItemRequest.getConsumptionType(item);
    if (consumptionType == ConsumptionType.FOOD_HELPER) {
      // Consumption helpers are removed above when you
      // successfully eat or drink.
      return;
    }

    // The food was consumed successfully
    EatItemRequest.handleFoodHelper(item.getName(), item.getCount(), responseText);

    EatItemRequest.updateTimeSpinner(itemId, timeSpinnerUsed);

    if (Preferences.getBoolean("universalSeasoningActive")) {
      // Either universal seasoning activated or it was never active. Either way, once something has
      // been eaten
      // If this preference is true it should be false
      Preferences.setBoolean("universalSeasoningActive", false);
    }

    if (!timeSpinnerUsed && !attrs.contains(Attribute.REUSABLE)) {
      ResultProcessor.processResult(item.getNegation());
    }
    KoLCharacter.updateStatus();

    // Re-sort consumables list if needed
    if (Preferences.getBoolean("sortByRoom")) {
      ConcoctionDatabase.getUsables().sort();
    }

    // Perform item-specific processing

    switch (itemId) {
      case ItemPool.LUCIFER -> {
        // Jumbo Dr. Lucifer reduces your hit points to 1.
        ResultProcessor.processResult(
            new AdventureLongCountResult(AdventureResult.HP, 1 - KoLCharacter.getCurrentHP()));
      }
      case ItemPool.BLACK_PUDDING -> {
        // "You screw up your courage and eat the black pudding.
        // It turns out to be the blood sausage sort of
        // pudding. You're not positive that that's a good
        // thing. Bleah."

        if (responseText.contains("blood sausage")) {
          return;
        }

        // If we are actually redirected to a fight, the item
        // is consumed elsewhere. Eating a black pudding via
        // the in-line ajax support no longer redirects to a
        // fight. Instead, the fight is forced by a script:
        //
        // <script type="text/javascript">top.mainpane.document.location = "fight.php";</script>
        //
        // If we got here, we removed it above and incremented
        // our fullness, but it wasn't actually consumed.

        ResultProcessor.processResult(item);
        if (shouldUpdateFullness) {
          KoLCharacter.setFullness(KoLCharacter.getFullness() - 3);
        }

        // "You don't have time to properly enjoy a black
        // pudding right now."
        if (responseText.contains("don't have time")) {
          UseItemRequest.lastUpdate = "Insufficient adventures left.";
        }

        // "You're way too beaten up to enjoy a black pudding
        // right now. Because they're tough to chew. Yeah."
        else if (responseText.contains("too beaten up")) {
          UseItemRequest.lastUpdate = "Too beaten up.";
        }
        if (!UseItemRequest.lastUpdate.equals("")) {
          KoLmafia.updateDisplay(MafiaState.ERROR, UseItemRequest.lastUpdate);
        }
      }
      case ItemPool.STEEL_STOMACH -> {
        if (responseText.contains("You acquire a skill")) {
          ResponseTextParser.learnSkill("Stomach of Steel");
        }
      }
      case ItemPool.GHOST_PEPPER -> Preferences.setInteger("ghostPepperTurnsLeft", 4);
      case ItemPool.DRIPPY_CAVIAR -> {
        Preferences.setBoolean("_drippyCaviarUsed", true);
        Preferences.increment("drippyJuice", 5);
      }
      case ItemPool.DRIPPY_NUGGET -> {
        Preferences.setBoolean("_drippyNuggetUsed", true);
        Preferences.increment("drippyJuice", 5);
      }
      case ItemPool.DRIPPY_PLUM -> {
        Preferences.setBoolean("_drippyPlumUsed", true);
        Preferences.increment("drippyJuice", 5);
      }
      case ItemPool.EXTRA_GREASY_SLIDER -> {
        Preferences.setBoolean("_extraGreasySliderEaten", true);
        KoLCharacter.setSpleenUse(KoLCharacter.getSpleenUse() - 5 * item.getCount());
        KoLCharacter.updateStatus();
      }
      case ItemPool.TIN_CUP_OF_MULLIGAN_STEW -> {
        Preferences.setBoolean("_mulliganStewEaten", true);
      }
      case ItemPool.SPAGHETTI_BREAKFAST -> Preferences.setBoolean("_spaghettiBreakfastEaten", true);
      case ItemPool.SMORE -> {
        Preferences.increment("smoresEaten", 1);
        ConsumablesDatabase.setSmoresData();
        ConsumablesDatabase.calculateAllAverageAdventures();
      }
      case ItemPool.AFFIRMATION_COOKIE -> {
        // Not correcting based on actual consumption, as too many other things can affect it.
        Preferences.increment("affirmationCookiesEaten", 1);
        Preferences.setBoolean("_affirmationCookieEaten", true);
        ConsumablesDatabase.setAffirmationCookieData();
        ConsumablesDatabase.calculateAllAverageAdventures();
      }
      case ItemPool.KUDZU_SALAD -> Preferences.setBoolean("_kudzuSaladEaten", true);
      case ItemPool.PLUMBERS_MUSHROOM_STEW ->
          Preferences.setBoolean("_plumbersMushroomStewEaten", true);
      case ItemPool.MR_BURNSGER -> Preferences.setBoolean("_mrBurnsgerEaten", true);
      case ItemPool.MAGICAL_SAUSAGE ->
          Preferences.increment("_sausagesEaten", item.getCount(), 23, false);
      case ItemPool.ELECTRIC_KOOL_AID ->
          Preferences.increment("electricKoolAidEaten", item.getCount());
      case ItemPool.PIRATE_FORK -> {
        // You reach over and grab some <food> off of a random passerby's plate. Yum!
        if (responseText.contains("You reach over and grab")) {
          Matcher m = PIRATE_FORK_PATTERN.matcher(responseText);
          if (m.find()) {
            String food = m.group(1);
            String message = "Your pirate fork grabbed some " + food + "!";
            RequestLogger.printLine(message);
            RequestLogger.updateSessionLog(message);
          }
        }
      }
      case ItemPool.PIZZA_OF_LEGEND -> Preferences.setBoolean("pizzaOfLegendEaten", true);
      case ItemPool.CALZONE_OF_LEGEND -> Preferences.setBoolean("calzoneOfLegendEaten", true);
      case ItemPool.DEEP_DISH_OF_LEGEND -> Preferences.setBoolean("deepDishOfLegendEaten", true);
      case ItemPool.STENCH_TOAST -> Preferences.setBoolean("noncombatForcerActive", true);
      case ItemPool.HOT_TOAST -> Preferences.increment("_hotJellyUses");
      case ItemPool.SPOOKY_TOAST -> Preferences.increment("_spookyJellyUses");
      case ItemPool.SOYBEAN_FUTURES ->
          Preferences.increment("soybeanFuturesEaten", item.getCount(), 50);
    }
  }

  public static final void handleFoodHelper(
      final String itemName, final int count, final String responseText) {
    // Well, that sure was filling.  Go diet pills!
    if (responseText.contains("Go diet pills!")) {
      var chargesUsed = Math.min(count, Preferences.getInteger("dietingPillCharges"));
      if (chargesUsed > 1) {
        EatItemRequest.logConsumption(
            "You used " + chargesUsed + " dieting pill charges with your food");
      } else {
        EatItemRequest.logConsumption("You used a dieting pill charge with your food");
      }
      Preferences.decrement("dietingPillCharges", chargesUsed);
    }

    // You chase it with that salt you made in the chemistry
    // lab. Man. Teenagers will eat anything.
    if (responseText.contains("You chase it with that salt you made")) {
      int itemsUsed =
          Math.min(
              Math.min(count, InventoryManager.getCount(ItemPool.GRAINS_OF_SALT)),
              3 - Preferences.getInteger("_saltGrainsConsumed"));
      EatItemRequest.logConsumption("You ate " + itemsUsed + " grains of salt with your food");
      ResultProcessor.processItem(ItemPool.GRAINS_OF_SALT, -itemsUsed);
      Preferences.increment("_saltGrainsConsumed", itemsUsed);
    }

    // You dip the spaghetti breakfast in swamp honey before you
    // eat it. Mmmmm!
    if (responseText.contains("in swamp honey before you eat it.")) {
      int itemsUsed = Math.min(count, InventoryManager.getCount(ItemPool.JAR_OF_SWAMP_HONEY));
      if (itemsUsed > 1) {
        EatItemRequest.logConsumption(
            "You ate " + itemsUsed + " jars of swamp honey with your food");
      } else {
        EatItemRequest.logConsumption("You ate a jar of swamp honey with your food");
      }
      ResultProcessor.processItem(ItemPool.JAR_OF_SWAMP_HONEY, -itemsUsed);
    }

    // You give the barrel cracker a nice dry rubbing before going to work on it...
    if (responseText.contains("a nice dry rubbing before going to work on it")) {
      int itemsUsed = Math.min(count, InventoryManager.getCount(ItemPool.DRY_RUB));
      if (itemsUsed > 1) {
        EatItemRequest.logConsumption(
            "You ate " + itemsUsed + " shakers of dry rub with your food");
      } else {
        EatItemRequest.logConsumption("You ate a shaker of dry rub with your food");
      }
      ResultProcessor.processItem(ItemPool.DRY_RUB, -itemsUsed);
    }

    // You add a packet of your Special Seasoning and kick things up a notch.
    if (responseText.contains("packet of your Special Seasoning")) {
      int itemsUsed = Math.min(count, InventoryManager.getCount(ItemPool.SPECIAL_SEASONING));
      if (itemsUsed > 1) {
        EatItemRequest.logConsumption("You ate " + itemsUsed + " Special Seasoning with your food");
      } else {
        EatItemRequest.logConsumption("You ate Special Seasoning with your food");
      }
      ResultProcessor.processItem(ItemPool.SPECIAL_SEASONING, -itemsUsed);
    }

    // With your sharpened appetite, that really hits the spot.
    if (responseText.contains("With your sharpened appetite")) {
      var chargesUsed = Math.min(count, Preferences.getInteger("whetstonesUsed"));
      if (chargesUsed > 1) {
        EatItemRequest.logConsumption(
            "You used " + chargesUsed + " whetstone charges with your food");
      } else {
        EatItemRequest.logConsumption("You used a whetstone charge with your food");
      }
      Preferences.decrement("whetstonesUsed", chargesUsed);
    }

    // Wow, that fatty kiwi flavor really kicks it up a notch.
    if (responseText.contains("that fatty kiwi flavor")) {
      var chargesUsed = Math.min(count, Preferences.getInteger("miniKiwiAiolisUsed"));
      if (chargesUsed > 1) {
        EatItemRequest.logConsumption(
            "You used " + chargesUsed + " mini kiwi aioli charges with your food");
      } else {
        EatItemRequest.logConsumption("You used a mini kiwi aioli charge with your food");
      }
      Preferences.decrement("miniKiwiAiolisUsed", chargesUsed);
    }

    // You slather the chocolate chip muffin with festive Christmas jelly.
    if (responseText.contains("festive Christmas jelly")) {
      EatItemRequest.logConsumption("Your Bowl of Infinite Jelly kicked in");
      Preferences.setBoolean("_infiniteJellyUsed", true);
    }

    // Satisfied, you let loose a nasty magnesium-flavored belch.
    if (responseText.contains("magnesium-flavored belch")) {
      EatItemRequest.logConsumption("Your milk of magnesium kicked in");
      Preferences.setBoolean("milkOfMagnesiumActive", false);
    }

    if (KoLCharacter.isPastamancer()) {
      // You feel the canticle take hold, and feel suddenly bloated
      // as the pasta expands in your belly.
      if (responseText.contains("feel suddenly bloated")) {
        Preferences.setInteger("carboLoading", 0);
      }

      // Mmm, this tastes a little bit spicier than normal.
      if (responseText.contains("Mmm, this tastes a little bit spicier")) {
        Preferences.setBoolean("_legendarySpiceGhostFood", true);
      }
    }

    // If you have Mayo Minder running, you don't need to use the mayo helpers, but they are still
    // used up
    // Your Mayo Minder™ beeps, reminding you to squirt some mayonnaise in your mouth before eating.
    // You feel the Mayonex gurgling in your stomach.
    // The Mayodiol kicks in and converts some of what you just ate into pure ethanol.
    // The Mayostat kicks in and you belch up a mayonnaise-coated bolus of food.
    // The Mayozapine kicks in and makes the food extra-delicious!
    // The Mayoflex kicks in and makes the food more nutritious.
    if (responseText.contains("reminding you to squirt some mayonnaise")) {
      Preferences.increment("mayoLevel", count);
      if (responseText.contains("feel the Mayonex gurgling")) {
        int itemsUsed = Math.min(count, InventoryManager.getCount(ItemPool.MAYONEX));
        EatItemRequest.logConsumption(
            "Mayo Minder&trade; reminded you to use Mayonex (" + itemsUsed + " times)");
        ResultProcessor.processItem(ItemPool.MAYONEX, -itemsUsed);
      } else if (responseText.contains("Mayodiol kicks in")) {
        int itemsUsed = Math.min(count, InventoryManager.getCount(ItemPool.MAYODIOL));
        EatItemRequest.logConsumption(
            "Mayo Minder&trade; reminded you to use Mayodiol (" + itemsUsed + " times)");
        ResultProcessor.processItem(ItemPool.MAYODIOL, -itemsUsed);
      } else if (responseText.contains("Mayostat kicks in")) {
        int itemsUsed = Math.min(count, InventoryManager.getCount(ItemPool.MAYOSTAT));
        EatItemRequest.logConsumption(
            "Mayo Minder&trade; reminded you to use Mayostat (" + itemsUsed + " times)");
        ResultProcessor.processItem(ItemPool.MAYOSTAT, -itemsUsed);
      } else if (responseText.contains("Mayozapine kicks in")) {
        int itemsUsed = Math.min(count, InventoryManager.getCount(ItemPool.MAYOZAPINE));
        EatItemRequest.logConsumption(
            "Mayo Minder&trade; reminded you to use Mayozapine (" + itemsUsed + " times)");
        ResultProcessor.processItem(ItemPool.MAYOZAPINE, -itemsUsed);
      } else if (responseText.contains("Mayoflex kicks in")) {
        int itemsUsed = Math.min(count, InventoryManager.getCount(ItemPool.MAYOFLEX));
        EatItemRequest.logConsumption(
            "Mayo Minder&trade; reminded you to use Mayoflex (" + itemsUsed + " times)");
        ResultProcessor.processItem(ItemPool.MAYOFLEX, -itemsUsed);
      }
    }

    // With Mayonex, you gain mayoLevel rather than adventures
    if (responseText.contains("feel the Mayonex gurgling")) {
      Matcher mayonexMatcher = EatItemRequest.MAYONEX_PATTERN.matcher(responseText);
      while (mayonexMatcher.find()) {
        Preferences.increment("mayoLevel", StringUtilities.parseInt(mayonexMatcher.group(1)));
      }
    }

    // If you had mayo in your mouth, you do no longer
    Preferences.setString("mayoInMouth", "");

    boolean gluttonyRefund = responseText.contains("your tummy is adapted to huge meals");
    if (gluttonyRefund) {
      Preferences.setBoolean("_gluttonyEnthusiastUsed", true);
      if (Preferences.getBoolean("showGainsPerUnit")) {
        ConcoctionDatabase.getUsables().sort();
      }
    }

    // If the user has fullness display turned on ( "You gain x
    // Fullness" ) DON'T touch fullness here.  It is handled in
    // ResultProcessor.
    if (!responseText.contains(" Fullness")) {
      int fullness = ConsumablesDatabase.getFullness(itemName);
      int fullnessUsed = fullness * count;

      // The Mayodiol kicks in and converts some of what you just ate into pure ethanol.
      fullnessUsed -= responseText.split("Mayodiol kicks in", -1).length - 1;

      if (gluttonyRefund) {
        fullnessUsed -= 1;
      }

      KoLCharacter.setFullness(KoLCharacter.getFullness() + fullnessUsed);
    }

    Preferences.decrement("munchiesPillsUsed", count);
    Preferences.decrement("legendaryNoodlesStomach", count);
  }

  public static final void updateTimeSpinner(final int itemId, final boolean timeSpinnerUsed) {
    // This will also track Thanksgetting foods, since all foods that count for it
    // show up in the Time-Spinner list
    if (timeSpinnerUsed) {
      Preferences.increment("_timeSpinnerMinutesUsed", 3);
      return;
    }

    if (!ItemDatabase.isDiscardable(itemId)
        || !ItemDatabase.isTradeable(itemId)
        || ItemDatabase.isGiftItem(itemId)) {
      return;
    }
    String itemString = String.valueOf(itemId);
    String foodAvailable = Preferences.getString("_timeSpinnerFoodAvailable");
    String[] foods = foodAvailable.split(",");
    for (String food : foods) {
      if (food.equals(itemString)) {
        return;
      }
    }
    if (!foodAvailable.isEmpty()) {
      foodAvailable += ",";
    }
    foodAvailable += itemString;
    Preferences.setString("_timeSpinnerFoodAvailable", foodAvailable);
    if (itemId >= ItemPool.CANDIED_SWEET_POTATOES && itemId <= ItemPool.BREAD_ROLL) {
      Preferences.increment("_thanksgettingFoodsEaten");
    }
  }

  public static final boolean registerRequest() {
    AdventureResult item = UseItemRequest.lastItemUsed;
    int count = item.getCount();
    String name = item.getName();

    String useString = "eat " + count + " " + name;

    RequestLogger.updateSessionLog();
    RequestLogger.updateSessionLog(useString);
    return true;
  }
}
