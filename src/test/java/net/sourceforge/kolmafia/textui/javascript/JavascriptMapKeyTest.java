package net.sourceforge.kolmafia.textui.javascript;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;

import java.io.IOException;
import java.nio.file.Files;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.KoLConstants;
import net.sourceforge.kolmafia.KoLmafia;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class JavascriptMapKeyTest {
  @BeforeAll
  static void initialize() {
    KoLCharacter.reset("JavascriptMapKeyTest");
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

  private static String readMap(String body, String expression) throws IOException {
    var file = Files.createTempFile(KoLConstants.SCRIPT_LOCATION.toPath(), "js-keys-", ".ash");
    try {
      Files.writeString(file, body);
      return evaluate(
          "const h = require('./" + file.getFileName() + "').entries();\n" + expression);
    } finally {
      Files.deleteIfExists(file);
    }
  }

  @Test
  void integerMapKeysAreDistinctAndAddressable() throws IOException {
    assertThat(
        readMap(
            """
        string[int] entries() {
          string[int] h;
          h[9223372036854775807] = "long max";
          h[2] = "small";
          h[-2] = "negative";
          h[4294967298] = "large";
          h[-4294967294] = "large negative";
          h[2147483647] = "int max";
          h[2147483648] = "past max";
          h[4294967294] = "last index";
          h[4294967295] = "past last index";
          return h;
        }
        """,
            """
        [Object.keys(h).length, h[2], h[-2], h[4294967298], h[-4294967294], h[2147483647],
          h[2147483648], h[4294967294], h[4294967295], h["9223372036854775807"]].join(" ");
        """),
        is(
            "9 small negative large large negative int max past max last index past last index long max"));
  }

  @Test
  void stringMapKeysAreOwnDataIncludingNumericAndPrototypeNames() throws IOException {
    assertThat(
        readMap(
            """
        string[string] entries() {
          string[string] h;
          h["2"] = "two";
          h["02"] = "leading zero";
          h["-2"] = "minus";
          h["__proto__"] = "safe";
          h["constructor"] = "ctor";
          h["toString"] = "data";
          return h;
        }
        """,
            """
        [Object.keys(h).length, h[2], h["02"], h[-2], h["__proto__"], h.constructor, h.toString,
          Object.getPrototypeOf(h) === Object.prototype].join(" ");
        """),
        is("6 two leading zero minus safe ctor data true"));
  }

  @Test
  void objectWithMixedIntegerAndStringKeysConvertsToStringKeyedMap() {
    assertThat(evaluate("({1: 2, a: 3})"), is("aggregate int [string]"));
  }

  @Test
  void itemKeyedMapWithNumericItemNamesConverts() {
    assertThat(
        evaluate("sellCost(Coinmaster.get('The Dedigitizer'), Item.get('virtual cybertattoo'))"),
        is("aggregate int [string]"));
  }

  @Test
  void mapKeyOrderFollowsAshIterationOrder() {
    assertThat(
        evaluate(
            """
            var it = Item.get("virtual cybertattoo");
            Object.entries(sellCost(it.seller, it))
              .map(x => `${x[1]} [[${x[0]}]]${x[1] == 1 ? '' : 's'}`).join(", ")
            """),
        is("512 [[1]]s, 128 [[0]]s, 1 [[dedigitizer schematic: virtual cybertattoo]]"));
  }

  @Test
  void integerMapKeysPreserveAshOrder() throws IOException {
    assertThat(
        readMap(
            """
        string[int] entries() {
          string[int] h;
          h[2] = "small";
          h[-2] = "negative";
          h[4294967298] = "large";
          h[2147483647] = "int max";
          h[2147483648] = "past max";
          return h;
        }
        """,
            "Object.keys(h).join(\",\")"),
        is("-2,2,2147483647,2147483648,4294967298"));
  }

  @Test
  void stringMapKeysPreserveAshOrderAndRemainAddressable() throws IOException {
    assertThat(
        readMap(
            """
        string[string] entries() {
          string[string] h;
          h["2"] = "two";
          h["10"] = "ten";
          h["1"] = "one";
          h["02"] = "zero two";
          return h;
        }
        """,
            "[Object.keys(h).join(\",\"), h[2], h[\"10\"], h[1], h[\"02\"]].join(\" \")"),
        is("02,1,10,2 two ten one zero two"));
  }
}
