package net.sourceforge.kolmafia.textui.javascript;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;

import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.KoLmafia;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JavascriptIdentifierTest {
  @BeforeAll
  static void initialize() {
    KoLCharacter.reset("JavascriptIdentifierTest");
  }

  @AfterEach
  void cleanUp() {
    KoLmafia.forceContinue();
  }

  private static String evaluate(String source) {
    var result = new JavascriptRuntime(source).execute(null, null);
    assertThat(KoLmafia.getLastMessage(), result, notNullValue());
    assertThat(KoLmafia.getLastMessage(), KoLmafia.permitsContinue(), is(true));
    return result.toString();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "4294967298",
        "-4294967294",
        "4294967298n",
        "(1n << 128n) + 2n",
        "[1, 4294967298]",
        "NaN",
        "Infinity"
      })
  void strictLookupRejectsInvalidIds(String key) {
    assertThat(
        evaluate(
            """
        let message = "";
        try {Item.get(%s);} catch (e) {message = String(e);}
        message.includes("Bad item value");
        """
                .formatted(key)),
        is("true"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"-1", "1000000", "2147483647"})
  void invalidSlotIdsGiveScriptErrors(String key) {
    assertThat(
        evaluate(
            """
        let message = "";
        try {Slot.get(%s);} catch (e) {message = String(e);}
        message.includes("Bad slot value");
        """
                .formatted(key)),
        is("true"));
  }

  @Test
  void acceptsNamesBigIntsAndRoundedIds() {
    assertThat(
        evaluate(
            """
        const tooth = Item.get(2);
        tooth.id === 2 && Item.get(["seal tooth", 2n, 1.6, 2.49]).every(i => i === tooth);
        """),
        is("true"));
  }

  @Test
  void nonIdentifiersKeepTheNoneFallbackWithoutStringifyingObjects() {
    assertThat(
        evaluate(
            """
        const bad = { toString() { throw Error("unexpected conversion"); } };
        [null, undefined, false, bad].every(v => Item.get(v) === Item.none);
        """),
        is("true"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "toItem",
        "toSkill",
        "toEffect",
        "toFamiliar",
        "toMonster",
        "toPath",
        "toServant",
        "toThrall",
        "toClass",
        "toLocation"
      })
  void forgivingLookupsReturnNoneForOutOfRangeIds(String name) {
    assertThat(
        evaluate(
            """
        const convert = %s;
        const missing = convert("none");
        [1, 2, 543].some(id => convert(id) !== missing) &&
          [1, 2, 543].every(id => convert(id + 2 ** 32) === missing && convert(id - 2 ** 32) === missing);
        """
                .formatted(name)),
        is("true"));
  }
}
