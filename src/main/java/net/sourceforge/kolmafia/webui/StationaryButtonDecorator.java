package net.sourceforge.kolmafia.webui;

import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.sourceforge.kolmafia.AdventureResult;
import net.sourceforge.kolmafia.AscensionClass;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.KoLCharacter.TurtleBlessing;
import net.sourceforge.kolmafia.KoLConstants;
import net.sourceforge.kolmafia.KoLmafia;
import net.sourceforge.kolmafia.MonsterData;
import net.sourceforge.kolmafia.combat.MonsterStatusTracker;
import net.sourceforge.kolmafia.objectpool.EffectPool;
import net.sourceforge.kolmafia.objectpool.ItemPool;
import net.sourceforge.kolmafia.objectpool.SkillPool;
import net.sourceforge.kolmafia.persistence.SkillDatabase;
import net.sourceforge.kolmafia.preferences.Preferences;
import net.sourceforge.kolmafia.request.FightRequest;
import net.sourceforge.kolmafia.request.GenericRequest;
import net.sourceforge.kolmafia.session.ChoiceManager;
import net.sourceforge.kolmafia.session.EquipmentManager;
import net.sourceforge.kolmafia.session.InventoryManager;
import net.sourceforge.kolmafia.session.LimitMode;
import net.sourceforge.kolmafia.utilities.CharacterEntities;
import net.sourceforge.kolmafia.utilities.ChoiceUtilities;
import net.sourceforge.kolmafia.utilities.StringUtilities;

public class StationaryButtonDecorator {
  private static final ArrayList<String> combatHotkeys = new ArrayList<>();

  private static final AdventureResult EVERYTHING_LOOKS_RED =
      EffectPool.get(EffectPool.EVERYTHING_LOOKS_RED);
  private static final AdventureResult EVERYTHING_LOOKS_YELLOW =
      EffectPool.get(EffectPool.EVERYTHING_LOOKS_YELLOW);
  private static final AdventureResult EVERYTHING_LOOKS_BLUE =
      EffectPool.get(EffectPool.EVERYTHING_LOOKS_BLUE);

  private StationaryButtonDecorator() {}

  private static boolean builtInSkill(final String skillId) {
    if (!StringUtilities.isNumeric(skillId)) {
      return false;
    }

    int skillNumber = Integer.parseInt(skillId);

    AscensionClass ascensionClass = KoLCharacter.getAscensionClass();

    if (ascensionClass != null
        && skillNumber == SkillDatabase.getSkillId(ascensionClass.getStun())) {
      return true;
    }

    // Do not save The Source skills in buttons since they are
    // usable only on Source Agents
    if ((skillNumber / 1000) == 21) {
      return true;
    }

    return switch (skillNumber) {
      case SkillPool.OLFACTION, SkillPool.CANHANDLE, SkillPool.SHOOT -> true;
      default -> false;
    };
  }

  public static void addSkillButton(final String skillId) {
    if (skillId == null || skillId.equals("none")) {
      return;
    }

    // Don't add a button for using a built-in skill
    if (StationaryButtonDecorator.builtInSkill(skillId)) {
      return;
    }

    int buttons = Preferences.getInteger("relaySkillButtonCount");
    int maximumIndex = buttons + 1;
    int insertIndex = 0;

    // Examine all buttons and find a place for this skill.
    for (int i = 1; i < maximumIndex; ) {
      String old = Preferences.getString("stationaryButton" + i);
      // Remove built-in skills.
      if (StationaryButtonDecorator.builtInSkill(old)) {
        StationaryButtonDecorator.removeSkill(i, buttons);
        continue;
      }

      // If the button is already there, use it.
      if (old.equals(skillId)) {
        insertIndex = i;
      }

      // If we already have an insertion point, keep it
      else if (insertIndex != 0) {
      }

      // Choose first unused button.
      else if (old.isEmpty() || old.equals("none")) {
        insertIndex = i;
      }
      ++i;
    }

    // If all buttons are in use, remove oldest and insert at end.
    if (insertIndex == 0) {
      StationaryButtonDecorator.removeSkill(1, buttons);
      insertIndex = buttons;
    }

    Preferences.setString("stationaryButton" + insertIndex, skillId);
  }

  private static void removeSkill(final int index, int buttons) {
    for (int i = index; i <= buttons; ++i) {
      String next = Preferences.getString("stationaryButton" + (i + 1));
      Preferences.setString("stationaryButton" + i, next);
    }
  }

  public static void removeBuiltInSkills() {
    int buttons = Preferences.getInteger("relaySkillButtonCount");
    int maximumIndex = buttons + 1;

    // Examine all buttons and find a place for this skill.
    for (int i = 1; i < maximumIndex; ) {
      String old = Preferences.getString("stationaryButton" + i);

      // Remove built-in skills.
      if (StationaryButtonDecorator.builtInSkill(old)) {
        StationaryButtonDecorator.removeSkill(i, buttons);
        continue;
      }
      i++;
    }
  }

  public static void decorate(final String urlString, final StringBuffer buffer) {
    if (Preferences.getBoolean("hideServerDebugText")) {
      int beginDebug = buffer.indexOf("<div style='max-height");
      int endDebug = buffer.indexOf("</div>", beginDebug) + 6;
      if (beginDebug != -1 && endDebug != -1) {
        buffer.delete(beginDebug, endDebug);
      }
    }

    if (Preferences.getBoolean("serverAddsCustomCombat")) {
      // Apparently KoL is always using the Amazon server for the CAB
      String bufferString =
          "<td><img src='" + KoLmafia.imageServerPath() + "itemimages/book3.gif' id='skills'>";
      int imageIndex = buffer.indexOf(bufferString);
      if (imageIndex != -1) {
        boolean again = FightRequest.getCurrentRound() == 0;
        String location = again ? getAdventureAgainLocation(buffer) : "fight.php?action=custom";

        // Add a "script" button to the left

        String script =
            "<td><a href='"
                + location
                + "'><img src='"
                + KoLmafia.imageServerPath()
                + "itemimages/plexpock.gif'></a></td><td class=spacer></td>";
        buffer.insert(imageIndex, script);

        // Give it either the "script" or "again" label
        int labelIndex = buffer.indexOf("<tr class=label>", imageIndex) + 16;

        buffer.insert(labelIndex, again ? "<td>again</td><td></td>" : "<td>script</td><td></td>");

        // Also add spacers to the header
        labelIndex =
            buffer.indexOf("<tbody><tr class=label><td></td><td></td><td>1</td><td>2</td>") + 23;
        buffer.insert(labelIndex, "<td></td><td></td>");

        // Modify the 'overflow' div, after the 'content_' div, to prevent the appearance of an
        // inner scroll bar due to use link decorations
        int content_Index = buffer.indexOf("id='content_'");
        int overflowIndex = buffer.indexOf("<div style='overflow: auto'><center>", content_Index);
        if (overflowIndex != -1) {
          // What we're searching for is a bit general/vague... could happen to not be where we
          // think, AND is (instead) somewhere else...
          // To prevent accidentally replacing the wrong thing, try to limit the searches upto the
          // monster image, if present (what if it's not?).
          boolean outOfBounds = false;
          int monsterpicIndex = buffer.indexOf("id=\"monsterpic\"", content_Index);
          if (monsterpicIndex != -1 && overflowIndex > monsterpicIndex) outOfBounds = true;

          if (!outOfBounds) {
            // Replace 'auto' into 'visible'
            overflowIndex += 22;
            buffer.replace(overflowIndex, overflowIndex + 4, "visible");
          }
        }

        return;
      }

      // We are going to craft our own CAB. Pull in the necessary Javascript.
      int insertIndex = buffer.indexOf("</head>");
      if (insertIndex != -1) {
        String css1 = KoLmafia.imageServerPath() + "actionbar.6.css";
        String css2 = KoLmafia.imageServerPath() + "actionbar.ie.4.css";
        buffer.insert(
            insertIndex,
            "<link rel='stylesheet' type='text/css' href='"
                + css1
                + "'><!--[if IE]><link rel='stylesheet' type='text/css' href='"
                + css2
                + "'><![endif]-->");

        // Build the CAB in a new StringBuilder

        StringBuilder CAB = new StringBuilder();
        boolean choice =
            urlString.startsWith("choice.php")
                && buffer.indexOf("choice.php", buffer.indexOf("<body>") + 1) != -1;

        // A page shown in an iframe, such as a point-of-interest popup, has no room for the bar
        CAB.append("<script>if (window.frameElement && window.frameElement.tagName == 'IFRAME') {");
        CAB.append(" var style = document.createElement('style');");
        CAB.append(" style.textContent = '#topbar { display: none }");
        CAB.append(" #content_ { position: static; top: 0; height: auto; overflow: visible }';");
        CAB.append(" document.head.appendChild(style); }</script>");

        CAB.append("<img src='");
        CAB.append(KoLmafia.imageServerPath());
        CAB.append("itemimages/blank.gif' id='dragged'>");
        CAB.append("<div id='debug'></div>");
        CAB.append("<div class=contextmenu id='skillmenu'></div>");
        CAB.append("<div class=contextmenu id='itemsmenu'></div>");

        // *** Start of 'topbar' div
        CAB.append("<div id=topbar>");
        CAB.append("<center><table class=actionbar cellpadding=0 cellspacing=1><tbody>");

        // *** Row 1 of table: class=label cols=19
        CAB.append("<tr class=label>");
        //     Column 1
        CAB.append("<td>&nbsp;</td>");
        //     Column 2-19
        CAB.append("<td></td>".repeat(18));
        CAB.append("</tr>");

        // *** Row 2 of table: class=blueback cols=19
        CAB.append("<tr class=blueback>");
        //     Column 1
        CAB.append("<td><a href='");
        CAB.append(choice ? "choice.php?action=auto" : getAdventureAgainLocation(buffer));
        CAB.append("'><img src='");
        CAB.append(KoLmafia.imageServerPath());
        CAB.append("itemimages/plexpock.gif'></a></td>");
        //     Column 2
        CAB.append("<td class=spacer></td>");
        //     Column 3
        CAB.append("<td><img src='");
        CAB.append(KoLmafia.imageServerPath());
        CAB.append("itemimages/blank.gif' id='skills'></td>");
        //     Column 4
        CAB.append("<td class=spacer></td>");
        //     Column 5-16
        for (int i = 5; i <= 16; ++i) {
          CAB.append("<td><img src='");
          CAB.append(KoLmafia.imageServerPath());
          CAB.append("itemimages/blank.gif'></td>");
        }
        //     Column 17
        CAB.append("<td class=spacer></td>");
        //     Column 18
        CAB.append("<td class=spacer></td>");
        //     Column 19
        CAB.append("<td><img src='");
        CAB.append(KoLmafia.imageServerPath());
        CAB.append("itemimages/blank.gif'></td>");
        CAB.append("</tr>");

        // *** Row 3 of table: class=label cols=19
        CAB.append("<tr class=label>");
        //	Column 1
        CAB.append("<td>");
        CAB.append(choice ? "auto" : "again");
        CAB.append("</td>");
        //	Column 2-19
        CAB.append("<td></td>".repeat(17));
        CAB.append("</tr>");
        CAB.append("</tbody></table></center>");

        CAB.append("</div>");
        // *** End of 'topbar' div

        // *** Start of 'content' div
        CAB.append("<div class='content' id='content_'>");
        CAB.append("<div id='effdiv' style='display: none;'></div>");

        // *** Start of 'overflow' div
        CAB.append("<div style='overflow: visible;'>");

        insertIndex = buffer.indexOf("<body>") + 6;
        buffer.insert(insertIndex, CAB);

        insertIndex = buffer.indexOf("</body>");
        if (insertIndex > -1) {
          buffer.insert(insertIndex, "</div></div>");
        } else {
          buffer.append("</div></div>");
        }
        // *** End of 'overflow' div
        // *** End of 'content' div
      }

      return;
    }

    if (!Preferences.getBoolean("relayAddsCustomCombat")) {
      return;
    }

    StationaryButtonDecorator.removeBuiltInSkills();

    // Add stylesheet that controls header/page content when stationary buttons used
    int insertionPoint = buffer.indexOf("</head>");
    if (insertionPoint == -1) {
      return;
    }

    buffer.insert(
        insertionPoint,
        "<link rel=\"stylesheet\" type=\"text/css\" href=\"/"
            + KoLConstants.STATIONARYBUTTONS_CSS
            + "\">");
    buffer.insert(
        insertionPoint, "<script src=\"/" + KoLConstants.STATIONARYBUTTONS_JS + "\"></script>");

    insertionPoint = buffer.indexOf("<body");
    if (insertionPoint == -1) {
      return;
    }
    insertionPoint = buffer.indexOf(">", insertionPoint) + 1;

    StringBuffer actionBuffer = new StringBuffer();

    // *** Start of 'page' div
    actionBuffer.append("<div id=\"page\">");

    // *** Start of 'mafiabuttons' div
    actionBuffer.append("<div id=\"mafiabuttons\">");
    actionBuffer.append("<center><table width=\"95%\"><tr><td align=left>");

    // *** Start of 'btnwrap' div
    actionBuffer.append("<div id=\"btnwrap\">");

    boolean inCombat = urlString.startsWith("fight.php") && FightRequest.getCurrentRound() > 0;
    boolean inChoice =
        urlString.startsWith("choice.php")
            && buffer.indexOf("choice.php", buffer.indexOf("<body>") + 1) != -1;

    // You can have either hot keys or the macro editor, since the
    // former make it impossible to type numbers in the macro field
    boolean useHotKeys = !Preferences.getBoolean("macroLens");

    if (inCombat) {
      StationaryButtonDecorator.addCombatButtons(urlString, buffer, actionBuffer);
    } else if (inChoice) {
      StationaryButtonDecorator.addChoiceButtons(actionBuffer);
    } else {
      StationaryButtonDecorator.addNonCombatButtons(buffer, actionBuffer);
    }

    actionBuffer.append("</div>");
    // *** End of 'btnwrap' div

    actionBuffer.append("</td>");

    // If you are either in combat or finished with one, give the
    // user the opportunity to update hot keys.
    if (useHotKeys && !inChoice) {
      actionBuffer.append("<td align=right valign=top>");
      actionBuffer.append("<select id=\"hotkeyViewer\" onchange=\"updateCombatHotkey();\">");

      actionBuffer.append("<option>- update hotkeys -</option>");

      for (int i = 0; i < StationaryButtonDecorator.combatHotkeys.size(); ++i) {
        actionBuffer.append("<option>");
        actionBuffer.append(i);
        actionBuffer.append(": ");

        actionBuffer.append(StationaryButtonDecorator.combatHotkeys.get(i));
        actionBuffer.append("</option>");
      }

      actionBuffer.append("</select>");
      actionBuffer.append("</td>");
    }

    actionBuffer.append("</tr></table></center>");

    actionBuffer.append("</div>");
    // *** End of 'mafiabuttons' div

    // *** Start of 'content_' div
    actionBuffer.append("<div class='content' id='content_'>");
    actionBuffer.append("<div id='effdiv' style='display: none;'></div>");

    // *** Start of 'extra' div
    actionBuffer.append("<div>");

    buffer.insert(insertionPoint, actionBuffer);

    StringUtilities.insertBefore(buffer, "</body>", "</div>");
    // *** End of 'extra' div

    StringUtilities.insertBefore(buffer, "</body>", "</div>");
    // *** End of 'content_' div

    StringUtilities.insertBefore(buffer, "</body>", "</div>");
    // *** End of 'page' div

    if (useHotKeys) {
      StringUtilities.insertBefore(
          buffer, "</head>", "<script src=\"/" + KoLConstants.HOTKEYS_JS + "\"></script>");
      StringUtilities.insertAfter(
          buffer,
          "<body",
          " onkeyup=\"handleCombatHotkey(event,false);\" onkeydown=\"handleCombatHotkey(event,true);\" ");
    }
  }

  public static void addCombatButtons(
      final String urlString, final StringBuffer buffer, final StringBuffer actionBuffer) {
    // If we fighting a source agent, create buttons for exactly
    // those skills which are usable against them.
    if (KoLCharacter.inTheSource() && FightRequest.isSourceAgent()) {
      StationaryButtonDecorator.addScriptButton(urlString, actionBuffer, true);
      for (int skillId : KoLConstants.availableCombatSkillsList) {
        if (SkillDatabase.sourceAgentSkill(skillId)) {
          StationaryButtonDecorator.addFightButton(actionBuffer, String.valueOf(skillId), true);
        }
      }
      return;
    }

    // If you are Batfellow, you cannot "attack". Instead, you have
    // skills based on items you might have.
    if (KoLCharacter.getLimitMode() == LimitMode.BATMAN) {
      StationaryButtonDecorator.addScriptButton(urlString, actionBuffer, true);
      StationaryButtonDecorator.addBatButton(actionBuffer, "Bat-Punch", 0);
      StationaryButtonDecorator.addBatButton(actionBuffer, "Bat-Kick", 0);
      StationaryButtonDecorator.addBatButton(actionBuffer, "Bat-oomerang", ItemPool.BAT_OOMERANG);
      StationaryButtonDecorator.addBatButton(actionBuffer, "Bat-Jute", ItemPool.BAT_JUTE);
      StationaryButtonDecorator.addBatButton(actionBuffer, "Bat-o-mite", ItemPool.BAT_O_MITE);
      StationaryButtonDecorator.addBatButton(
          actionBuffer, "Ultracoagulator", ItemPool.ULTRACOAGULATOR);
      StationaryButtonDecorator.addBatButton(actionBuffer, "Kickball", ItemPool.EXPLODING_KICKBALL);
      StationaryButtonDecorator.addBatButton(actionBuffer, "Bat-Glue", ItemPool.GLOB_OF_BAT_GLUE);
      StationaryButtonDecorator.addBatButton(actionBuffer, "Bat-Bearing", ItemPool.BAT_BEARING);
      StationaryButtonDecorator.addBatButton(actionBuffer, "Use Bat-Aid", ItemPool.BAT_AID_BANDAGE);
      return;
    }

    if (KoLCharacter.isPlumber() || KoLCharacter.isMildManneredProfessor()) {
      // No "attack" button for plumbers or mild-mannered professors
      StationaryButtonDecorator.addScriptButton(urlString, actionBuffer, true);
    } else if (Preferences.getBoolean("relayScriptButtonFirst")) {
      StationaryButtonDecorator.addScriptButton(urlString, actionBuffer, true);
      StationaryButtonDecorator.addFightButton(
          actionBuffer, "attack", FightRequest.getCurrentRound() > 0);
    } else {
      StationaryButtonDecorator.addFightButton(
          actionBuffer, "attack", FightRequest.getCurrentRound() > 0);
      StationaryButtonDecorator.addScriptButton(urlString, actionBuffer, false);
    }

    boolean inBirdForm = KoLCharacter.getLimitMode() == LimitMode.BIRD;
    if (KoLCharacter.isSneakyPete()) {
      // If you are Sneaky Pete and can steal, you can also mug
      StationaryButtonDecorator.addFightButton(actionBuffer, "7201", FightRequest.canStillSteal());
    }

    if (KoLCharacter.canPickpocket()) {
      StationaryButtonDecorator.addFightButton(actionBuffer, "steal", FightRequest.canStillSteal());
    }

    if (KoLCharacter.isAccordionThief() && buffer.indexOf("Steal Accordion") != -1) {
      StationaryButtonDecorator.addFightButton(actionBuffer, "steal accordion", true);
    }

    if (EquipmentManager.usingChefstaff()) {
      boolean enabled = FightRequest.getCurrentRound() > 0;
      StationaryButtonDecorator.addFightButton(actionBuffer, "jiggle", enabled);
    }

    if (EquipmentManager.holsteredSixgun()) {
      StationaryButtonDecorator.addFightButton(actionBuffer, "shoot", !FightRequest.shotSixgun());
    }

    if (FightRequest.canHandleCan()) {
      StationaryButtonDecorator.addFightButton(actionBuffer, "shake", !FightRequest.handledCan());
    }

    AscensionClass ascensionClass = KoLCharacter.getAscensionClass();
    String classStun = ascensionClass == null ? "none" : ascensionClass.getStun();
    // Some skills can be available in combat but aren't always stuns. Disable if so or change to
    // Shadow Noodles if appropriate.
    if (classStun.equals("Shell Up") && KoLCharacter.getBlessingType() != TurtleBlessing.STORM) {
      classStun = Preferences.getBoolean("considerShadowNoodles") ? "Shadow Noodles" : "none";
    }

    int classStunId = SkillDatabase.getSkillId(classStun);
    if (!inBirdForm && KoLCharacter.hasSkill(classStunId)) {
      boolean enabled =
          FightRequest.getCurrentRound() > 0 && KoLCharacter.hasCombatSkill(classStunId);
      // Only enable Club Foot when character has Fury, as it's only a stun then.
      enabled &= !(classStun.equals("Club Foot") && KoLCharacter.getFury() == 0);
      // Only enable Soul Bubble when character has 5 Soulsauce, as it's only a stun then.
      enabled &= !(classStun.equals("Soul Bubble") && KoLCharacter.getSoulsauce() < 5);
      // In Class Act 2, Stuns don't work at +76 and higher monster level
      enabled &= !(KoLCharacter.inClasscore2() && KoLCharacter.getMonsterLevelAdjustment() > 75);
      StationaryButtonDecorator.addFightButton(actionBuffer, String.valueOf(classStunId), enabled);
    }

    if (!inBirdForm && KoLCharacter.hasSkill(SkillPool.OLFACTION)) {
      boolean enabled = FightRequest.getCurrentRound() > 0 && FightRequest.canOlfact();
      StationaryButtonDecorator.addFightButton(actionBuffer, "19", enabled);
    }

    if (!inBirdForm && FightRequest.canPirateInsult()) {
      boolean enabled = FightRequest.getCurrentRound() > 0;
      StationaryButtonDecorator.addFightButton(actionBuffer, "insult", enabled);
    }

    if (!inBirdForm && FightRequest.canJamFlyer()) {
      boolean enabled = FightRequest.getCurrentRound() > 0;
      StationaryButtonDecorator.addFightButton(actionBuffer, "jam flyer", enabled);
    }

    if (!inBirdForm && FightRequest.canRockFlyer()) {
      boolean enabled = FightRequest.getCurrentRound() > 0;
      StationaryButtonDecorator.addFightButton(actionBuffer, "rock flyer", enabled);
    }

    if (KoLCharacter.isMildManneredProfessor()) {
      if (FightRequest.canPerformAdvancedResearch()) {
        StationaryButtonDecorator.addFightButton(actionBuffer, "7512", true);
      }

      if (FightRequest.dartsLeft > 0) {
        // Mild-Mannered Professors cannot use skills, but they can use
        // darts.  The darts skills do not appear in availableCombatSkills,
        // so add the buttons here.

        // Darts: Aim for the Bullseye
        addFightButton(actionBuffer, "7521", true);
        for (int skill : FightRequest.dartSkillToPart.keySet()) {
          addFightButton(actionBuffer, String.valueOf(skill), true);
        }
      }

      return;
    }

    int buttons = Preferences.getInteger("relaySkillButtonCount");
    for (int i = 1; i <= buttons; ++i) {
      String action = Preferences.getString("stationaryButton" + i);
      if (action.isEmpty() || action.equals("none")) {
        continue;
      }

      // We use Skill IDs for button actions, but users can screw them up.
      if (!StringUtilities.isNumeric(action)) {
        action = String.valueOf(SkillDatabase.getSkillId(action));
      }

      String name = SkillDatabase.getSkillName(Integer.parseInt(action));
      boolean hasSkill = name != null && KoLCharacter.hasSkill(name);

      boolean remove = false;

      // If it's a completely bogus skill id, flush it
      if (name == null) {
        remove = true;
      }
      // If we are in bird form, we can only use birdform skills.
      else if (inBirdForm) {
        // Birdform skills do not appear on our list of
        // known skills. Display only unknown skills
        // but keep known skills in the preferences
        if (hasSkill) {
          continue;
        }
      }
      // Otherwise, remove unknown skills from preferences
      else if (!hasSkill) {
        remove = true;
      }
      // We tie this skill to the "shake" button

      if (remove) {
        for (int j = i; j < buttons; ++j) {
          Preferences.setString(
              "stationaryButton" + j, Preferences.getString("stationaryButton" + (j + 1)));
        }

        Preferences.setString("stationaryButton" + buttons, "");
        --i; // retry with the skill that's now in this position
        continue;
      }

      // Show this skill.
      StationaryButtonDecorator.addFightButton(
          actionBuffer, action, FightRequest.getCurrentRound() > 0);
    }

    // Add conditionally available combat skills parsed from the fight page
    // They are in the order that KoL had them in the dropdown.

    for (int actionId : KoLConstants.availableCombatSkillsList) {
      if (actionId >= 7000 && actionId < 8000 && actionId != classStunId && actionId != 7201) {
        StationaryButtonDecorator.addFightButton(
            actionBuffer, String.valueOf(actionId), FightRequest.getCurrentRound() > 0);
      }
    }

    if (StationaryButtonDecorator.combatHotkeys.isEmpty()) {
      StationaryButtonDecorator.reloadCombatHotkeyMap();
    }
  }

  public static void addBatButton(final StringBuffer actionBuffer, String skillName, int itemId) {
    if (itemId != 0 && InventoryManager.getCount(itemId) == 0) {
      return;
    }
    int skillId = SkillDatabase.getSkillId(skillName);
    if (skillId != -1) {
      StationaryButtonDecorator.addFightButton(actionBuffer, String.valueOf(skillId), true);
    }
  }

  public static void addChoiceButtons(final StringBuffer buffer) {
    int choice = ChoiceManager.currentChoice();

    // Certain choices require extra parameters
    switch (choice) {
      case 0:
        return;
      case 999:
        // Shrubberatin'
        return;
    }

    boolean goal = ChoiceManager.hasGoalButton(choice);
    String name = goal ? "Go To Goal" : "auto";
    String action = "choice.php?action=auto";

    StationaryButtonDecorator.addButton(buffer, name, action, true, false);

    String responseText = ChoiceManager.lastResponseText;

    Set<Integer> formDecisions = new TreeSet<>();
    // parse buttons, possibly with hidden fields
    for (ChoiceUtilities.FormChoice formChoice : ChoiceUtilities.parseFormChoices(responseText)) {
      formDecisions.add(formChoice.decision());
      StationaryButtonDecorator.addChoiceButton(
          buffer, choice, formChoice.decision(), formChoice.hidden(), formChoice.label());
    }

    // parse any remaining links
    Map<Integer, String> choices = ChoiceUtilities.parseChoices(responseText);
    for (Map.Entry<Integer, String> entry : choices.entrySet()) {
      int decision = entry.getKey();
      // skip if matches already known
      if (formDecisions.contains(decision)) {
        continue;
      }
      StationaryButtonDecorator.addChoiceButton(
          buffer, choice, decision, Map.of(), entry.getValue());
    }
  }

  private static void addChoiceButton(
      final StringBuffer buffer,
      final int choice,
      final int decision,
      final Map<String, String> extras,
      final String label) {
    StringBuilder actionBuffer = new StringBuilder();
    actionBuffer.append("choice.php?whichchoice=");
    actionBuffer.append(choice);
    actionBuffer.append("&option=");
    actionBuffer.append(decision);
    actionBuffer.append("&pwd=");
    actionBuffer.append(GenericRequest.passwordHash);

    for (Map.Entry<String, String> extra : extras.entrySet()) {
      actionBuffer.append("&");
      actionBuffer.append(extra.getKey());
      actionBuffer.append("=");
      actionBuffer.append(GenericRequest.encodeURL(extra.getValue()));
    }

    String name = label.isEmpty() ? "(secret choice)" : label;
    StationaryButtonDecorator.addButton(buffer, name, actionBuffer.toString(), true, false);
  }

  public static void addNonCombatButtons(final StringBuffer response, final StringBuffer buffer) {
    String name = "again";
    String action = getAdventureAgainLocation(response);
    boolean isEnabled = !action.equals("main.php");
    boolean forceFocus = true;

    StationaryButtonDecorator.addButton(buffer, name, action, isEnabled, forceFocus);
  }

  private static void addScriptButton(
      final String urlString, final StringBuffer buffer, final boolean forceFocus) {
    String name;
    String action;
    boolean isEnabled = true;

    if (urlString.endsWith("action=script")) {
      name = "abort";
      action = "fight.php?action=abort";
    } else {
      name = "script";
      action = "fight.php?action=custom";
    }

    StationaryButtonDecorator.addButton(buffer, name, action, isEnabled, forceFocus);
  }

  private static void addFightButton(
      final StringBuffer buffer, final String action, boolean isEnabled) {
    boolean forceFocus = action.equals("attack");
    String name = StationaryButtonDecorator.getActionName(action);

    StringBuilder actionBuffer = new StringBuilder("fight.php?action=");

    switch (action) {
      case "attack", "steal" -> actionBuffer.append(action);
      case "steal accordion" ->
          actionBuffer.append("skill&whichskill=").append(SkillPool.STEAL_ACCORDION);
      case "jiggle" -> {
        actionBuffer.append("chefstaff");
        isEnabled &= !FightRequest.alreadyJiggled();
      }
      case "shake" -> actionBuffer.append("skill&whichskill=").append(SkillPool.CANHANDLE);
      case "shoot" -> actionBuffer.append("skill&whichskill=").append(SkillPool.SHOOT);
      case "insult" -> {
        int itemId =
            KoLCharacter.inBeecore()
                ? ItemPool.MARAUDER_MOCKERY_MANUAL
                : ItemPool.PIRATE_INSULT_BOOK;
        if (InventoryManager.getCount(itemId) > 0) {
          actionBuffer.append("useitem&whichitem=").append(itemId);
        } else {
          isEnabled = false;
        }
      }
      case "jam flyer" -> actionBuffer.append("useitem&whichitem=2404");
      case "rock flyer" -> actionBuffer.append("useitem&whichitem=2405");
      default -> {
        actionBuffer.append("skill&whichskill=").append(action);
        int skillID = StringUtilities.parseInt(action);
        // Throwing a dart is a combat skill, but is available to
        // characters who can't use combat skills
        if (KoLCharacter.isMildManneredProfessor()) {
          isEnabled = SkillDatabase.isDartSkill(skillID);
        } else {
          isEnabled &= KoLCharacter.hasCombatSkill(skillID);
        }
        // Some skills cannot be used but KoL does not remove them
        switch (skillID) {
          case SkillPool.LASH_OF_COBRA -> isEnabled = !Preferences.getBoolean("edUsedLash");
          case SkillPool.GINGERBREAD_MOB_HIT ->
              isEnabled = !Preferences.getBoolean("_gingerbreadMobHitUsed");
          case SkillPool.FREE_FOR_ALL ->
              isEnabled = !KoLConstants.activeEffects.contains(EVERYTHING_LOOKS_RED);
          case SkillPool.DART_BULLSEYE ->
              isEnabled = !KoLConstants.activeEffects.contains(EVERYTHING_LOOKS_RED);
          case SkillPool.FONDELUGE ->
              isEnabled = !KoLConstants.activeEffects.contains(EVERYTHING_LOOKS_YELLOW);
          case SkillPool.MOTIF ->
              isEnabled = !KoLConstants.activeEffects.contains(EVERYTHING_LOOKS_BLUE);
          case SkillPool.ADVANCED_RESEARCH -> {
            var monster = MonsterStatusTracker.getLastMonster();
            isEnabled = monster != null && !FightRequest.hasResearchedMonster(monster.getId());
          }
        }
      }
    }

    StationaryButtonDecorator.addButton(
        buffer, name, actionBuffer.toString(), isEnabled, forceFocus);
  }

  private static void addButton(
      final StringBuffer buffer,
      final String name,
      final String action,
      final boolean isEnabled,
      final boolean forceFocus) {
    buffer.append("<input type=\"button\" onClick=\"document.location.href='");
    buffer.append(action);
    buffer.append("';void(0);\" value=\"");
    buffer.append(CharacterEntities.escape(name));
    buffer.append("\"");

    if (forceFocus) {
      buffer.append(" id=\"defaultButton\"");
    }

    if (!isEnabled) {
      buffer.append(" disabled");
    }

    buffer.append(">&nbsp;");
  }

  private static final Pattern BODY_PATTERN = Pattern.compile("<body>.*</body>", Pattern.DOTALL);
  private static final Pattern LOCATION_PATTERN =
      Pattern.compile("<[aA] (id=\"againlink\" )?href=[\"']?([^\"'>]*)", Pattern.DOTALL);

  public static String getAdventureAgainLocation(StringBuffer response) {
    // Get the "adventure again" link from the page.
    // Search only in the body of the page

    Matcher m = BODY_PATTERN.matcher(response);
    if (!m.find()) {
      // This will not happen
      return "main.php";
    }

    boolean againLinkExists = response.indexOf("id=againlink") != -1;

    m = LOCATION_PATTERN.matcher(m.group(0));
    while (m.find()) {
      // Skip Monster Manuel's link to a new factoid
      // questlog.php?which=6&vl=p#mon1429

      String again = m.group(1);
      String link = m.group(2);
      // If KoL says that this is the "adventure again" link, believe it
      if (again != null) {
        return link;
      }

      if (againLinkExists && again == null) {
        continue;
      }

      if (!link.contains("questlog.php")
          && !link.contains("desc_item.php")
          && !link.contains("showplayer.php")) {
        return link;
      }
    }

    // If there is none, perhaps we fought a monster as a result of
    // using an item.

    MonsterData monster = MonsterStatusTracker.getLastMonster();
    if (monster != null) {
      String monsterName = monster.getName();

      if (monsterName.equals("giant sandworm")) {
        AdventureResult drumMachine = ItemPool.get(ItemPool.DRUM_MACHINE, 1);
        if (KoLConstants.inventory.contains(drumMachine)) {
          return "inv_use.php?pwd="
              + GenericRequest.passwordHash
              + "&which=3&whichitem="
              + ItemPool.DRUM_MACHINE;
        }

        // Look for more drum machines in the Oasis
        return "adventure.php?snarfblat=122";
      }

      if (monsterName.equals("scary pirate")) {
        return "inv_use.php?pwd="
            + GenericRequest.passwordHash
            + "&which=3&whichitem="
            + ItemPool.CURSED_PIECE_OF_THIRTEEN;
      }
    }

    return "main.php";
  }

  public static String getActionName(final String action) {
    if (action.equals("attack")) {
      return FightRequest.getCurrentRound() == 0 ? "again" : "attack";
    }

    if (action.equals("insult")) {
      return "pirate insult";
    }

    if (action.equals("steal")
        || action.equals("steal accordion")
        || action.equals("jiggle")
        || action.equals("shake")
        || action.equals("shoot")
        || action.equals("script")
        || action.equals("jam flyer")
        || action.equals("rock flyer")) {
      return action;
    }

    int skillId = StringUtilities.parseInt(action);
    String name = SkillDatabase.getSkillName(skillId).toLowerCase();

    switch (skillId) {
      case SkillPool.SHAKE_HANDS,
          SkillPool.HOT_BREATH,
          SkillPool.COLD_BREATH,
          SkillPool.SPOOKY_BREATH,
          SkillPool.STINKY_BREATH,
          SkillPool.SLEAZY_BREATH -> {
        name = StringUtilities.globalStringDelete(name, " ");
      }
      case SkillPool.GIVE_IN_TO_YOUR_VAMPIRIC_URGES -> {
        name = "bakula";
      }
      case SkillPool.FIRE_RED_BOTTLE_ROCKET,
          SkillPool.FIRE_BLUE_BOTTLE_ROCKET,
          SkillPool.FIRE_ORANGE_BOTTLE_ROCKET,
          SkillPool.FIRE_PURPLE_BOTTLE_ROCKET,
          SkillPool.FIRE_BLACK_BOTTLE_ROCKET -> {
        name = StringUtilities.globalStringDelete(name, "fire ");
        name = StringUtilities.globalStringDelete(name, "bottle-");
      }
      case SkillPool.THRUST_SMACK -> {
        name = "thrust";
      }
      case SkillPool.LUNGE_SMACK -> {
        name = "lunge";
      }
      case SkillPool.LUNGING_THRUST_SMACK -> {
        name = "lunging";
      }
      case SkillPool.CHRONIC_INDIGESTION,
          SkillPool.MAGIC_MISSILE,
          SkillPool.ENTANGLING_NOODLES,
          SkillPool.BANDAGES,
          SkillPool.FEARFUL_FETTUCINI,
          SkillPool.OLFACTION,
          SkillPool.FALLING_LEAF_WHIRLWIND -> {
        name = name.substring(name.lastIndexOf(" ") + 1);
      }
      case SkillPool.BREAK_IT_ON_DOWN,
          SkillPool.POP_AND_LOCK,
          SkillPool.RUN_LIKE_THE_WIND,
          SkillPool.RAVIOLI_SHURIKENS,
          SkillPool.CANNELLONI_CANNON,
          SkillPool.STUFFED_MORTAR_SHELL,
          SkillPool.WEAPON_PASTALORD,
          SkillPool.SPAGHETTI_SPEAR,
          SkillPool.STREAM_OF_SAUCE,
          SkillPool.WAVE_OF_SAUCE,
          SkillPool.TANGO_OF_TERROR,
          SkillPool.SPRING_RAINDROP_ATTACK,
          SkillPool.SUMMER_SIESTA,
          SkillPool.WINTERS_BITE_TECHNIQUE,
          SkillPool.MUG_FOR_THE_AUDIENCE -> {
        name = name.substring(0, name.indexOf(" "));
      }
      case SkillPool.DISCO_EYE_POKE -> {
        name = "eyepoke";
      }
      case SkillPool.DISCO_DANCE_OF_DOOM -> {
        name = "dance1";
      }
      case SkillPool.DISCO_DANCE_II_ELECTRIC_BOOGALOO -> {
        name = "dance2";
      }
      case SkillPool.DISCO_DANCE_3 -> {
        name = "dance3";
      }
      case SkillPool.DISCO_FACE_STAB -> {
        name = "facestab";
      }
      case SkillPool.DART_PART1,
          SkillPool.DART_PART2,
          SkillPool.DART_PART3,
          SkillPool.DART_PART4,
          SkillPool.DART_PART5,
          SkillPool.DART_PART6,
          SkillPool.DART_PART7,
          SkillPool.DART_PART8,
          SkillPool.LEFT_PUNCH,
          SkillPool.RIGHT_PUNCH,
          SkillPool.LEFT_KICK,
          SkillPool.RIGHT_KICK,
          SkillPool.STEAL_HEART -> {
        name = SkillDatabase.getPrettySkillName(skillId).toLowerCase();
      }
    }

    return name;
  }

  public static void reloadCombatHotkeyMap() {
    StationaryButtonDecorator.combatHotkeys.clear();

    for (int i = 0; i <= 9; ++i) {
      StationaryButtonDecorator.combatHotkeys.add(Preferences.getString("combatHotkey" + i));
    }
  }
}
