package net.sourceforge.kolmafia.textui.command;

import static internal.helpers.Networking.assertPostRequest;
import static internal.helpers.Networking.getPostRequestBody;
import static internal.helpers.Networking.html;
import static internal.helpers.Player.withHttpClientBuilder;
import static internal.helpers.Player.withProperty;
import static internal.helpers.Player.withWorkshedItem;
import static internal.matchers.Preference.isSetTo;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;

import internal.helpers.Cleanups;
import internal.network.FakeHttpClientBuilder;
import java.util.List;
import java.util.Map;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.KoLConstants.MafiaState;
import net.sourceforge.kolmafia.StaticEntity;
import net.sourceforge.kolmafia.objectpool.ItemPool;
import net.sourceforge.kolmafia.preferences.Preferences;
import net.sourceforge.kolmafia.session.ChoiceManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

public class HellsBellsCommandTest extends AbstractCommandTestBase {
  public HellsBellsCommandTest() {
    this.command = "hellsbells";
  }

  @BeforeEach
  public void initializeState() {
    KoLCharacter.reset("HellsBellsCommandTest");
    Preferences.reset("HellsBellsCommandTest");
    StaticEntity.setContinuationState(MafiaState.CONTINUE);
    ChoiceManager.handlingChoice = false;
    ChoiceManager.lastChoice = 0;
    ChoiceManager.lastDecision = 0;
  }

  private static FakeHttpClientBuilder withWorkshedChoice() {
    var builder = new FakeHttpClientBuilder();
    builder.client.addResponse(
        302, Map.of("location", List.of("choice.php?whichchoice=1643&option=0")), "");
    builder.client.addResponse(200, html("request/test_campground_hells_bell_choir.html"));
    builder.client.addResponse(200, "You rearrange your bells.");
    return builder;
  }

  private static void assertChoiceSubmission(final FakeHttpClientBuilder builder, final int bells) {
    var requests = builder.client.getRequests();
    assertThat(requests, hasSize(3));
    assertPostRequest(requests.get(0), "/campground.php", "action=workshed");

    var submit = requests.get(2);
    assertPostRequest(submit, "/choice.php", containsString("bells=" + bells));
    String body = getPostRequestBody(submit);
    assertThat(body, containsString("whichchoice=1643"));
    assertThat(body, containsString("option=1"));
  }

  @Test
  void failsIfNoWorkshedItem() {
    try (var _ = new Cleanups(withWorkshedItem(-1))) {
      String output = execute("");

      assertErrorState();
      assertThat(output, containsString("You do not have a Hell's Bell Choir installed."));
    }
  }

  @Test
  void failsIfWrongWorkshedItem() {
    try (var _ = new Cleanups(withWorkshedItem(ItemPool.DIABOLIC_PIZZA_CUBE))) {
      String output = execute("");

      assertErrorState();
      assertThat(output, containsString("You do not have a Hell's Bell Choir installed."));
    }
  }

  @Test
  void setsPassiveAndDemon() {
    var builder = withWorkshedChoice();

    try (var _ =
        new Cleanups(withWorkshedItem(ItemPool.HELLS_BELL_CHOIR), withHttpClientBuilder(builder))) {
      String output = execute("hpmp vibrating");

      assertContinueState();
      assertThat("hellsBellChoirBells", isSetTo("0111010"));
      assertThat(
          output, containsString("Hell's Bells: 0111010 (Restore 5 HP/MP / vibrating demon)"));
      assertChoiceSubmission(builder, 58);
    }
  }

  @Test
  void setsPassiveAndKeepsCurrentDemon() {
    var builder = withWorkshedChoice();

    try (var _ =
        new Cleanups(
            withWorkshedItem(ItemPool.HELLS_BELL_CHOIR),
            withProperty("hellsBellChoirBells", "0010110"),
            withHttpClientBuilder(builder))) {
      String output = execute("meat");

      assertContinueState();
      assertThat("hellsBellChoirBells", isSetTo("1000110"));
      assertThat(output, containsString("Hell's Bells: 1000110 (10 Meat / overdressed demon)"));
      assertChoiceSubmission(builder, 70);
    }
  }

  @Test
  void setsDemonAndKeepsCurrentPassive() {
    var builder = withWorkshedChoice();

    try (var _ =
        new Cleanups(
            withWorkshedItem(ItemPool.HELLS_BELL_CHOIR),
            withProperty("hellsBellChoirBells", "0010110"),
            withHttpClientBuilder(builder))) {
      String output = execute("vibrating");

      assertContinueState();
      assertThat("hellsBellChoirBells", isSetTo("0010010"));
      assertThat(
          output, containsString("Hell's Bells: 0010010 (Mysticality substats / vibrating demon)"));
      assertChoiceSubmission(builder, 18);
    }
  }

  @Test
  void silencesBellsWithNoneNone() {
    var builder = withWorkshedChoice();

    try (var _ =
        new Cleanups(
            withWorkshedItem(ItemPool.HELLS_BELL_CHOIR),
            withProperty("hellsBellChoirBells", "0111010"),
            withHttpClientBuilder(builder))) {
      String output = execute("none none");

      assertContinueState();
      assertThat("hellsBellChoirBells", isSetTo("0000000"));
      assertThat(output, containsString("Hell's Bells: 0000000 (No effect / No demon)"));
      assertChoiceSubmission(builder, 0);
    }
  }

  @Test
  void setsPassiveToNoneWithDemon() {
    var builder = withWorkshedChoice();

    try (var _ =
        new Cleanups(
            withWorkshedItem(ItemPool.HELLS_BELL_CHOIR),
            withProperty("hellsBellChoirBells", "0111010"),
            withHttpClientBuilder(builder))) {
      String output = execute("none vibrating");

      assertContinueState();
      assertThat("hellsBellChoirBells", isSetTo("0000010"));
      assertThat(output, containsString("Hell's Bells: 0000010 (No effect / vibrating demon)"));
      assertChoiceSubmission(builder, 2);
    }
  }

  @Test
  void setsDemonToNoneWithPassive() {
    var builder = withWorkshedChoice();

    try (var _ =
        new Cleanups(
            withWorkshedItem(ItemPool.HELLS_BELL_CHOIR),
            withProperty("hellsBellChoirBells", "0111010"),
            withHttpClientBuilder(builder))) {
      String output = execute("hpmp none");

      assertContinueState();
      assertThat("hellsBellChoirBells", isSetTo("0111000"));
      assertThat(output, containsString("Hell's Bells: 0111000 (Restore 5 HP/MP / No demon)"));
      assertChoiceSubmission(builder, 56);
    }
  }

  @Test
  void clearsBothWithNone() {
    var builder = withWorkshedChoice();

    try (var _ =
        new Cleanups(
            withWorkshedItem(ItemPool.HELLS_BELL_CHOIR),
            withProperty("hellsBellChoirBells", "0111010"),
            withHttpClientBuilder(builder))) {
      String output = execute("none");

      assertContinueState();
      assertThat("hellsBellChoirBells", isSetTo("0000000"));
      assertThat(output, containsString("Hell's Bells: 0000000 (No effect / No demon)"));
      assertChoiceSubmission(builder, 0);
    }
  }

  @Test
  void clearsPassiveWithNoPassive() {
    var builder = withWorkshedChoice();

    try (var _ =
        new Cleanups(
            withWorkshedItem(ItemPool.HELLS_BELL_CHOIR),
            withProperty("hellsBellChoirBells", "0111010"),
            withHttpClientBuilder(builder))) {
      String output = execute("nopassive");

      assertContinueState();
      assertThat("hellsBellChoirBells", isSetTo("0000010"));
      assertThat(output, containsString("Hell's Bells: 0000010 (No effect / vibrating demon)"));
      assertChoiceSubmission(builder, 2);
    }
  }

  @Test
  void clearsDemonWithNoDemon() {
    var builder = withWorkshedChoice();

    try (var _ =
        new Cleanups(
            withWorkshedItem(ItemPool.HELLS_BELL_CHOIR),
            withProperty("hellsBellChoirBells", "0111010"),
            withHttpClientBuilder(builder))) {
      String output = execute("nodemon");

      assertContinueState();
      assertThat("hellsBellChoirBells", isSetTo("0111000"));
      assertThat(output, containsString("Hell's Bells: 0111000 (Restore 5 HP/MP / No demon)"));
      assertChoiceSubmission(builder, 56);
    }
  }

  @Test
  void clearsBothWithNoPassiveAndNoDemon() {
    var builder = withWorkshedChoice();

    try (var _ =
        new Cleanups(
            withWorkshedItem(ItemPool.HELLS_BELL_CHOIR),
            withProperty("hellsBellChoirBells", "0111010"),
            withHttpClientBuilder(builder))) {
      String output = execute("nopassive nodemon");

      assertContinueState();
      assertThat("hellsBellChoirBells", isSetTo("0000000"));
      assertThat(output, containsString("Hell's Bells: 0000000 (No effect / No demon)"));
      assertChoiceSubmission(builder, 0);
    }
  }

  @Test
  void printsCurrentBellsWithNoArgumentsAndDoesNotSendRequests() {
    var builder = new FakeHttpClientBuilder();

    try (var _ =
        new Cleanups(
            withWorkshedItem(ItemPool.HELLS_BELL_CHOIR),
            withProperty("hellsBellChoirBells", "0111010"),
            withHttpClientBuilder(builder))) {
      String output = execute("");

      assertContinueState();
      assertThat("hellsBellChoirBells", isSetTo("0111010"));
      assertThat(
          output, containsString("Hell's Bells: 0111010 (Restore 5 HP/MP / vibrating demon)"));
      assertThat(builder.client.getRequests(), is(empty()));
    }
  }

  @Test
  void doesNotSendRequestsWhenBellsAreUnchanged() {
    var builder = new FakeHttpClientBuilder();

    try (var _ =
        new Cleanups(
            withWorkshedItem(ItemPool.HELLS_BELL_CHOIR),
            withProperty("hellsBellChoirBells", "0111010"),
            withHttpClientBuilder(builder))) {
      String output = execute("hpmp vibrating");

      assertContinueState();
      assertThat(
          output, containsString("Hell's Bells: 0111010 (Restore 5 HP/MP / vibrating demon)"));
      assertThat(builder.client.getRequests(), is(empty()));
    }
  }

  @Test
  void rejectsUnknownOption() {
    try (var _ = new Cleanups(withWorkshedItem(ItemPool.HELLS_BELL_CHOIR))) {
      String output = execute("nope");

      assertErrorState();
      assertThat(output, containsString("Unknown Hell's Bell Choir option: nope"));
      assertThat(output, containsString("Usage: hellsbells"));
      assertThat("hellsBellChoirBells", isSetTo("0000000"));
    }
  }

  @Test
  void rejectsTooManyOptions() {
    try (var _ = new Cleanups(withWorkshedItem(ItemPool.HELLS_BELL_CHOIR))) {
      String output = execute("meat hot vibrating");

      assertErrorState();
      assertThat(output, containsString("Too many Hell's Bell Choir options."));
      assertThat(output, containsString("Usage: hellsbells"));
      assertThat("hellsBellChoirBells", isSetTo("0000000"));
    }
  }

  @ParameterizedTest
  @CsvSource({
    "nopassive hpmp, Unknown Hell's Bell Choir demon: hpmp",
    "vibrating nodemon, Unknown Hell's Bell Choir passive: vibrating"
  })
  void rejectsOptionsInWrongPosition(final String parameters, final String message) {
    try (var _ = new Cleanups(withWorkshedItem(ItemPool.HELLS_BELL_CHOIR))) {
      String output = execute(parameters);

      assertErrorState();
      assertThat(output, containsString(message));
      assertThat("hellsBellChoirBells", isSetTo("0000000"));
    }
  }
}
