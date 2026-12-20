package net.sourceforge.kolmafia.textui.javascript;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import java.io.IOException;
import java.nio.file.Files;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.KoLConstants;
import net.sourceforge.kolmafia.KoLmafia;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JavascriptBigIntTest {
  @BeforeAll
  static void initialize() {
    KoLCharacter.reset("JavascriptBigIntTest");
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

  @Nested
  class BigIntArguments {
    @Test
    void anItemIdSelectsTheIntegerOverload() {
      assertThat(evaluate("toItem(2n) === Item.get(2n) && toItem(2n).id === 2;"), is("true"));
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
    void exactIntegerAsAResultAndAnArgument(String number) {
      assertThat(evaluate(number + "n;"), is(number));
      assertThat(evaluate("toString(" + number + "n);"), is(number));
    }

    @Test
    void ashChoosesAnIntegerWithoutChangingNumberArguments() throws IOException {
      var file = Files.createTempFile(KoLConstants.SCRIPT_LOCATION.toPath(), "js-integer-", ".ash");
      try {
        Files.writeString(
            file,
            """
            string describe(int n) { return "int:" + n; }
            string describe(float n) { return "float:" + n; }
            """);
        assertThat(
            evaluate(
                """
            const { describe } = require("%s");
            [42, 42n, 42.125, 9007199254740993n].map(n => describe(n)).join(" ");
            """
                    .formatted(file.getFileName())),
            is("int:42 int:42 float:42.125 int:9007199254740993"));
      } finally {
        Files.deleteIfExists(file);
      }
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
          "9223372036854775808n",
          "-9223372036854775809n",
          "toItem((1n << 128n) + 2n)",
          "[1n << 200n]"
        })
    void rejectsIntegersOutsideTheAshRange(String expression) {
      var result = new JavascriptRuntime(expression).execute(null, null);
      assertThat(result, nullValue());
      assertThat(
          KoLmafia.getLastMessage(),
          containsString("BigInt is outside the signed 64-bit ASH int range"));
      assertThat(KoLmafia.permitsContinue(), is(false));
    }
  }
}
