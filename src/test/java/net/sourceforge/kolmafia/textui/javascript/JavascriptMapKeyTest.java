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
            [...sellCost(it.seller, it)].map(x => x[0]).join(",")
            """),
        is("1,0,dedigitizer schematic: virtual cybertattoo"));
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
            "[...h].map(x => x[0]).join(\",\")"),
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
            "[[...h].map(x => x[0]).join(\",\"), h[2], h[\"10\"], h[1], h[\"02\"]].join(\" \")"),
        is("02,1,10,2 two ten one zero two"));
  }

  private static final String MIXED_KEYS =
      """
      string[string] entries() {
        string[string] h;
        h["a"] = "a";
        h["9"] = "nine";
        h["02"] = "zero two";
        h["10"] = "ten";
        return h;
      }
      """;

  @Test
  void entriesFollowsAshOrderForMixedKeys() throws IOException {
    assertThat(readMap(MIXED_KEYS, "[...h].map(x => x[0]).join(\",\")"), is("02,10,9,a"));
  }

  @Test
  void jsonStringifyFollowsSpecOrder() throws IOException {
    assertThat(
        readMap(MIXED_KEYS, "JSON.stringify(h)"),
        is("{\"9\":\"nine\",\"10\":\"ten\",\"02\":\"zero two\",\"a\":\"a\"}"));
  }

  @Test
  void keysAddedInJavascriptFollowAshKeys() throws IOException {
    assertThat(
        readMap(MIXED_KEYS, "h.c = 'c'; h[0] = 'zero'; [...h].map(x => x[0]).join(\",\")"),
        is("02,10,9,a,c,0"));
  }

  @Test
  void deletedAndReaddedKeysMoveToEnd() throws IOException {
    assertThat(
        readMap(
            MIXED_KEYS,
            "delete h['02']; delete h[10]; h[10] = 'ten'; h['02'] = 'zero two';"
                + " [...h].map(x => x[0]).join(\",\")"),
        is("9,a,10,02"));
  }

  @Test
  void copiesUseJavascriptOrder() throws IOException {
    assertThat(
        readMap(MIXED_KEYS, "[Object.keys({...h}), Object.keys(Object.assign({}, h))].join(\" \")"),
        is("9,10,02,a 9,10,02,a"));
  }

  @Test
  void deletingKeysWhileIteratingSkipsUnvisitedKeys() throws IOException {
    assertThat(
        readMap(
            MIXED_KEYS,
            """
            const seen = [];
            for (let entry of h) {
              seen.push(entry[0]);
              if (entry[0] === "02") {
                delete h["02"];
                delete h["9"];
              }
            }
            seen.join(",")
            """),
        is("02,10,a"));
  }
}
