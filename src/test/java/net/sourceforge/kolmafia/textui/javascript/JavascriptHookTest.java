package net.sourceforge.kolmafia.textui.javascript;

import static internal.helpers.Networking.html;
import static internal.helpers.Player.withCounter;
import static internal.helpers.Player.withHandlingChoice;
import static internal.helpers.Player.withHttpClientBuilder;
import static internal.helpers.Player.withPasswordHash;
import static internal.helpers.Player.withProperty;
import static internal.helpers.Player.withoutCounters;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;

import internal.network.FakeHttpClientBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.KoLConstants;
import net.sourceforge.kolmafia.KoLmafia;
import net.sourceforge.kolmafia.request.GenericRequest;
import net.sourceforge.kolmafia.session.ChoiceManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Exercise configured hooks through choice and turn-counter automation. */
class JavascriptHookTest {
  private Path script;
  private Storage storage;

  @BeforeAll
  static void initialize() {
    KoLCharacter.reset("JavascriptHookTest");
  }

  @BeforeEach
  void install() throws IOException {
    script = Files.createTempFile(KoLConstants.SCRIPT_LOCATION.toPath(), "js-hook-", ".js");
    Files.writeString(
        script,
        """
        const {sessionStorage} = require('kolmafia');
        sessionStorage.setItem('loads', String(Number(sessionStorage.getItem('loads') || 0) + 1));
        exports.__esModule = true;
        Object.defineProperty(exports, "default", {
          get() { throw Error("unexpected default"); }
        });
        exports.choose = (id, page) => sessionStorage.setItem("choice", id + ":" + page.length);
        exports.count = (label, turns) => {
          sessionStorage.setItem("counter", label + ":" + turns);
          return true;
        };
        """);
    storage = new Storage();
    JavascriptRuntime.storedSessions.put(script.toFile().getAbsolutePath(), storage);
  }

  @AfterEach
  void cleanup() throws IOException {
    KoLmafia.forceContinue();
    JavascriptRuntime.storedSessions.remove(script.toFile().getAbsolutePath());
    Files.deleteIfExists(script);
  }

  private void processChoice(String name, boolean open) {
    var client = new FakeHttpClientBuilder();
    String page = html("request/test_choice_manager_unknown_tomb_1.html");
    var old = ChoiceManager.CHOICE_HANDLER.responseText;
    try (var _ = withPasswordHash("test");
        var _ = withHandlingChoice(open);
        var _ = withProperty("choiceAdventure1049", "1");
        var _ = withHttpClientBuilder(client);
        var _ = withProperty("choiceAdventureScript", name + "@" + script.getFileName())) {
      ChoiceManager.processChoiceAdventure(page);
      assertThat(client.client.getRequests(), empty());
    } finally {
      ChoiceManager.CHOICE_HANDLER.responseText = old;
    }
  }

  @Test
  void callsANamedChoiceHook() {
    processChoice("choose", false);
    assertThat(
        storage.getItem("choice"),
        is("1049:" + html("request/test_choice_manager_unknown_tomb_1.html").length()));
    assertThat(storage.getItem("loads"), is("1"));
    assertThat(KoLmafia.permitsContinue(), is(true));
  }

  @Test
  void doesNotSubmitAnAutomatedChoiceAfterAHookFailure() {
    processChoice("missing", true);
    assertThat(KoLmafia.getLastMessage(), containsString("Expected callable export missing"));
    assertThat(KoLmafia.permitsContinue(), is(false));
  }

  private static boolean checkCounter(String hook) {
    return checkCounter(hook, "observed");
  }

  private static boolean checkCounter(String hook, String label) {
    try (var _ = withoutCounters();
        var _ = withCounter(0, label, "image");
        var _ = withProperty("dontStopForCounters", false);
        var _ = withProperty("counterScript", hook)) {
      return new GenericRequest("place.php?whichplace=nemesiscave&action=nmcave_boss")
          .stopForCounters();
    }
  }

  @Test
  void callsANamedCounterHookAndUsesItsReturnValue() {
    assertThat(checkCounter("count@" + script.getFileName()), is(false));
    assertThat(storage.getItem("counter"), is("observed:0"));
    assertThat(storage.getItem("loads"), is("1"));
    assertThat(KoLmafia.permitsContinue(), is(true));
  }

  @Test
  void missingNamedCounterHookStopsAndRetainsTheError() {
    assertThat(checkCounter("missing@" + script.getFileName()), is(true));
    assertThat(KoLmafia.getLastMessage(), containsString("Expected callable export missing"));
    assertThat(KoLmafia.permitsContinue(), is(false));
  }

  @Test
  void failingInformationalCounterStopsAutomation() throws IOException {
    Files.writeString(script, "exports.count = () => { throw Error('counter failed'); };");

    assertThat(checkCounter("count@" + script.getFileName(), "observed loc=*"), is(true));
    assertThat(KoLmafia.getLastMessage(), containsString("counter failed"));
    assertThat(KoLmafia.permitsContinue(), is(false));
  }

  @Test
  void ordinaryCounterScriptStillUsesItsDefaultExport() throws IOException {
    Files.writeString(script, "exports.__esModule = true; exports.default = () => true;");

    assertThat(checkCounter(script.getFileName().toString()), is(false));
    assertThat(KoLmafia.permitsContinue(), is(true));
  }

  @Test
  void aNamedAshHookSkipsTopLevelCommands() throws IOException {
    var ash = Files.createTempFile(KoLConstants.SCRIPT_LOCATION.toPath(), "ash-hook-", ".ash");
    try {
      Files.writeString(
          ash,
          """
          abort("unwanted top-level command");
          boolean count_hook(string label, string turns) { return label == "observed" && turns == "0"; }
          """);
      assertThat(checkCounter("count_hook@" + ash.getFileName()), is(false));
      assertThat(KoLmafia.permitsContinue(), is(true));
    } finally {
      Files.deleteIfExists(ash);
    }
  }
}
