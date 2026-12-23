package net.sourceforge.kolmafia.textui.javascript;

import static internal.helpers.Player.withContinuationState;
import static internal.helpers.Player.withMallPrice;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.*;

import internal.helpers.Cleanups;
import net.sourceforge.kolmafia.KoLmafia;
import net.sourceforge.kolmafia.objectpool.ItemPool;
import net.sourceforge.kolmafia.session.ContactManager;
import net.sourceforge.kolmafia.textui.DataTypes;
import net.sourceforge.kolmafia.textui.parsetree.Value;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

public class AshInteropTest {

  @Test
  void getPlayerIdReturnsInt() {
    // The lastMessage checks are left over from some debugging.  They remain in this first test but
    // there is no obvious benefit to including them in other tests.  If the assertion fails it is a
    // suggestion that an exception was thrown but not otherwise handled.  Note that the assertion
    // failure message will include the value of lastMessage.  lastMessage is initialized to
    // KoLmafia.NO_MESSAGE.
    ContactManager.registerPlayerId("heeheehee", "354981");
    var js = new JavascriptRuntime("getPlayerId(\"heeheehee\")");
    String x = KoLmafia.getLastMessage();
    assertEquals(KoLmafia.NO_MESSAGE, x, "Last message not empty after getting runtime.");
    assertNotNull(js, "JavascriptRuntime returned as null.");
    Value ret = js.execute(null, null, true);
    x = KoLmafia.getLastMessage();
    assertEquals(KoLmafia.NO_MESSAGE, x, "Last message not empty after executing.");
    assertNotNull(ret, "Javascript execute returns null instead of a result to be tested.");
    String retS = ret.toString();
    assertEquals("354981", retS);
  }

  @Test
  void getPlayerNameReturnsString() {
    ContactManager.registerPlayerId("heeheehee", "354981");
    var js = new JavascriptRuntime("getPlayerName(354981)");
    assertNotNull(js, "JavascriptRuntime returned as null.");
    Value ret = js.execute(null, null, true);
    assertNotNull(ret, "Javascript execute returns null instead of a result to be tested.");
    String retS = ret.toString();
    assertEquals("heeheehee", retS);
  }

  @Test
  void getPlayerIdInvertsGetPlayerName() {
    ContactManager.registerPlayerId("heeheehee", "354981");
    var js = new JavascriptRuntime("getPlayerId(getPlayerName(354981))");
    assertNotNull(js, "JavascriptRuntime returned as null.");
    Value ret = js.execute(null, null, true);
    assertNotNull(ret, "Javascript execute returns null instead of a result to be tested.");
    String retS = ret.toString();
    assertEquals("354981", retS);
  }

  @Test
  void getPlayerNameInvertsGetPlayerId() {
    ContactManager.registerPlayerId("heeheehee", "354981");
    var js = new JavascriptRuntime("getPlayerName(parseInt(getPlayerId(\"heeheehee\")))");
    assertNotNull(js, "JavascriptRuntime returned as null.");
    Value ret = js.execute(null, null, true);
    assertNotNull(ret, "Javascript execute returns null instead of a result to be tested.");
    String retS = ret.toString();
    assertEquals("heeheehee", retS);
  }

  @Test
  void getClassFromId() {
    var js = new JavascriptRuntime("Class.get(1)");
    assertNotNull(js, "JavascriptRuntime returned as null.");
    Value ret = js.execute(null, null, true);
    assertNotNull(ret, "Javascript execute returns null instead of a result to be tested.");
    String retS = ret.toString();
    assertEquals("Seal Clubber", retS);
  }

  @Test
  void dataConversionHandles64bitNumbersCorrectly() {
    String testDate = "2023-03-03 00:00:00 -0600";
    String dateFormat = "yyyy-MM-dd HH:mm:ss Z";
    long timeStamp = 1677823200000L;
    double approx = 1677823200000.0;
    var js =
        new JavascriptRuntime("dateToTimestamp(\"" + dateFormat + "\" , \"" + testDate + "\")");
    assertNotNull(js, "JavascriptRuntime returned null.");
    Value ret = js.execute(null, null, true);
    assertNotNull(ret, "Javascript execute returns null instead of a result to be tested.");
    long retVal = Long.parseLong(ret.toString());

    assertTrue(retVal >= 0, "long should not be negative.");
    assertEquals(timeStamp, retVal, "expected timestamp to be Epoch value of" + testDate);

    var js2 = new JavascriptRuntime("max(" + (double) timeStamp + ", 1)");
    assertNotNull(js2, "JavascriptRuntime returned null.");
    Value JSIntFunction = js2.execute(null, null, true);
    assertNotNull(ret, "Javascript execute returns null instead of a result to be tested.");
    double result = Double.parseDouble(JSIntFunction.toString());

    assertTrue(result >= 0, "double should not be negative.");
    assertEquals(approx, result, "ASH function should return double value of result");
  }

  @ParameterizedTest
  @CsvSource({
    "'joinStrings([])', ''",
    "'joinStrings([], \",\")', ''",
  })
  void infersTypeOfEmptyAggregates(String fn, String expected) {
    var js = new JavascriptRuntime(fn);
    assertNotNull(js, "JavascriptRuntime returned null.");
    Value ret = js.execute(null, null, true);
    assertNotNull(ret, "Javascript execute returns null instead of a result to be tested.");
    String retS = ret.toString();
    assertEquals(expected, retS);
  }

  @Test
  void reportsEcmaErrors() {
    var cleanups = new Cleanups(withContinuationState());

    try (cleanups) {
      new JavascriptRuntime("null.property").execute(null, null, true);

      assertThat(KoLmafia.getLastMessage(), containsString("JavaScript error:"));
    }
  }

  @Test
  void reportsTheCapturedStackForRejectedErrors() {
    var cleanups = new Cleanups(withContinuationState());

    try (cleanups) {
      new JavascriptRuntime("Promise.reject(new Error(\"rejected\"))").execute(null, null, true);

      assertThat(
          KoLmafia.getLastMessage(), containsString("JavaScript exception: Error: rejected"));
      assertThat(KoLmafia.getLastMessage(), containsString("command line"));
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"\"\"", "1"})
  void ignoresUnusableCapturedErrorStacks(String stack) {
    var cleanups = new Cleanups(withContinuationState());

    try (cleanups) {
      new JavascriptRuntime(
              "const error = new Error(\"rejected\"); error.stack = "
                  + stack
                  + "; Promise.reject(error)")
          .execute(null, null, true);

      assertThat(
          KoLmafia.getLastMessage(), containsString("JavaScript exception: Error: rejected"));
    }
  }

  @Nested
  class ArgumentConversion {
    private Value run(String script) {
      return new JavascriptRuntime(script).execute(null, null);
    }

    @Test
    void looksUpThePriceOncePerReport() {
      try (var _ = withMallPrice(ItemPool.SEAL_TOOTH, 123)) {
        var result =
            run(
                """
            let reads = 0;
            const report = {
              get price() {
                reads++;
                return mallPrice(Item.get("seal tooth"));
              }
            };
            toJson(report) + ":" + reads;
            """);
        assertThat(result.toString(), is("{\"price\":123}:1"));
      }
    }

    @Test
    void readsNestedPropertiesOnce() {
      var result =
          run(
              """
          let reads = 0;
          const item = { get price() { return ++reads; } };
          toJson([{items: [item]}]);
          """);
      assertThat(result.toString(), is("[{\"items\":[{\"price\":1}]}]"));
    }

    @Test
    void reportingAnInvalidCallDoesNotReadTheArgumentAgain() {
      try (var _ = withContinuationState()) {
        run(
            """
            let reads = 0;
            const report = {
              quantity: 2,
              get price() {
                if (++reads > 1) throw "Read twice";
                return 123;
              }
            };
            toJson(report, true);
            """);
        assertThat(KoLmafia.getLastMessage(), containsString("to_json"));
      }
    }

    @Test
    void allowsSharedChildren() {
      var result = run("const item = {price: 123}; toJson([item, item]);");
      assertThat(result.toString(), is("[{\"price\":123},{\"price\":123}]"));
    }

    @Test
    void reportsCircularReferences() {
      try (var _ = withContinuationState()) {
        run("const report = {}; report.items = [report]; toJson(report);");
        assertThat(KoLmafia.getLastMessage(), containsString("Circular reference"));
      }
    }
  }

  @Nested
  class BigInts {
    private static Value evaluate(String source) {
      var result = new JavascriptRuntime(source).execute(null, null, true);
      assertNotNull(result, KoLmafia.getLastMessage());
      return result;
    }

    @Test
    void anItemIdSelectsTheIntegerOverload() {
      assertEquals(
          "true", evaluate("toItem(2n) === Item.get(2n) && toItem(2n).id === 2").toString());
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
          "0",
          "9007199254740993",
          "-9007199254740993",
          "9223372036854775807",
          "-9223372036854775808"
        })
    void bigIntRoundTripsThroughAshWithoutPrecisionLoss(String number) {
      assertEquals(number, evaluate(number + "n").toString());
      assertEquals(number, evaluate("toString(" + number + "n)").toString());
    }

    @Test
    void negativeZeroIsZero() {
      assertEquals("0", evaluate("-0n").toString());
    }

    @Test
    void bigIntSelectsTheIntegerOverload() {
      assertEquals("9007199254740993", evaluate("max(9007199254740993n, 1)").toString());
    }

    @Test
    void bigIntCoercesToAFloatParameter() {
      assertEquals("2", evaluate("squareRoot(4n)").toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"9223372036854775808n", "-9223372036854775809n"})
    void bigIntOutsideTheIntRangeIsAFloat(String expression) {
      assertEquals(DataTypes.FLOAT_TYPE, evaluate(expression).getType());
    }
  }
}
