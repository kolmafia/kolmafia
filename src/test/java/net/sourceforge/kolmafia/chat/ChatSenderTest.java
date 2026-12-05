package net.sourceforge.kolmafia.chat;

import static internal.helpers.Networking.html;
import static internal.matchers.Preference.isSetTo;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.alibaba.fastjson2.JSON;
import java.util.LinkedList;
import java.util.List;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.preferences.Preferences;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

public class ChatSenderTest {
  private static final String HELLS_BELL_CHOIR_SUCCESS =
      "<font color=green>You rearrange your bells.<br><!--js(parent.charpane.location.href=\"charpane.php\";)-->Hell's Bells: <span title=\"extra-sharp G miser\" style=\"white-space: nowrap\">G F</span> (they can be changed now)</font>";

  @BeforeEach
  public void beforeEach() {
    KoLCharacter.reset("ChatSenderTest");
    Preferences.reset("ChatSenderTest");
  }

  @Test
  public void itShouldNotParseOutputItCannotAttributeToOneCommand() {
    String output =
        JSON.parseObject(html("request/test_chat_batched_graf.json")).getString("output");

    // KoL merges the replies to all three batched /who commands into one output field, so there
    // is no way to tell ChatParser which of them it is looking at.
    assertEquals(3, output.split("Players in channel", -1).length - 1);

    List<ChatMessage> messages = new LinkedList<>();
    ChatSender.processResponse(messages, output, null);

    assertEquals(0, messages.size());
  }

  @Nested
  class HellsBells {
    @ParameterizedTest
    @CsvSource({
      "0010110,0010110",
      "1000010,1000010",
      "22,0010110",
      "10,0001010",
      "127,1111111",
      "0,0000000"
    })
    public void itShouldTrackHellsBellChoirFromChatCommand(
        final String argument, final String expected) {
      List<ChatMessage> messages = new LinkedList<>();

      ChatSender.processResponse(messages, HELLS_BELL_CHOIR_SUCCESS, "/hellsbells " + argument);

      assertThat("hellsBellChoirBells", isSetTo(expected));
    }

    @Test
    public void itShouldNotTrackHellsBellChoirWhenCommandIsInvalid() {
      List<ChatMessage> messages = new LinkedList<>();

      ChatSender.processResponse(
          messages,
          "Usage: /hellsbells 0010110 (seven bells, 1 = ringing) or /hellsbells 22 (0-127).",
          "/hellsbells 1000010x");

      assertThat("hellsBellChoirBells", isSetTo("0000000"));
    }
  }
}
