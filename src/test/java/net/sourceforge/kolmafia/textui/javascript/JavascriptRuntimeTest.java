package net.sourceforge.kolmafia.textui.javascript;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

import java.io.IOException;
import java.nio.file.Files;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.KoLConstants;
import net.sourceforge.kolmafia.KoLmafia;
import net.sourceforge.kolmafia.textui.parsetree.Value;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JavascriptRuntimeTest {
  @BeforeAll
  static void initialize() {
    KoLCharacter.reset("JavascriptRuntimeTest");
  }

  @AfterEach
  void cleanUp() {
    KoLmafia.forceContinue();
  }

  @Nested
  class EntryPoint {
    private Value runScript(String source, Object... args) throws IOException {
      return invoke(source, "main", args);
    }

    private Value invoke(String source, String hook, Object... args) throws IOException {
      var entry = Files.createTempFile(KoLConstants.SCRIPT_LOCATION.toPath(), "js-entry-", ".js");
      try {
        Files.writeString(entry, source);
        return new JavascriptRuntime(entry.toFile()).execute(hook, args);
      } finally {
        Files.deleteIfExists(entry);
      }
    }

    @Test
    void aReturnDuringAbortedInitializationCannotLaunchMain() throws IOException {
      var result =
          runScript(
              """
              const { abort } = require("kolmafia");
              (function () {
                try { abort("Stopped in module"); }
                finally { return 1; }
              })();
              exports.main = () => { throw Error("Ran main"); };
              """);
      assertThat(result, nullValue());
      assertThat(KoLmafia.getLastMessage(), is("Stopped in module"));
      assertThat(KoLmafia.refusesContinue(), is(true));
    }

    @Test
    void abortInGetterPreventsCallingTheReturnedFunction() throws IOException {
      runScript(
          """
          const { abort } = require("kolmafia");
          Object.defineProperty(exports, "main", {
            get() {
              try { abort("Stopped in getter"); }
              finally { return () => { throw Error("Ran main"); }; }
            }
          });
          """);
      assertThat(KoLmafia.getLastMessage(), is("Stopped in getter"));
      assertThat(KoLmafia.refusesContinue(), is(true));
      KoLmafia.forceContinue();
      assertThat(runScript("exports.main = () => 42;").intValue(), is(42L));
    }

    @Test
    void warnsWhenTheEntryDeclaresMainButDoesNotExportIt() throws IOException {
      runScript("function main() { throw Error('not exported'); }");
      assertThat(KoLmafia.permitsContinue(), is(false));
      assertThat(
          KoLmafia.getLastMessage(),
          containsString("You defined 'main' in this script, but did not export it."));
    }

    @Test
    void ignoresNestedDeclarations() throws IOException {
      runScript("function outer() { function main() {} }");
      assertThat(KoLmafia.permitsContinue(), is(true));
    }

    @Test
    void respectsAnExplicitUndefinedMain() throws IOException {
      runScript("function main() {} exports.main = undefined;");
      assertThat(KoLmafia.permitsContinue(), is(true));
    }

    @Test
    void ignoresTheLocalNameWhenTheEntryHasADefaultExport() throws IOException {
      runScript("function main() {} module.exports = {__esModule: true, default: main};");
      assertThat(KoLmafia.permitsContinue(), is(true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"main", "default"})
    void readsTheSelectedGetterOnce(String name) throws IOException {
      var source =
          """
          function main() { return reads; }
          let reads = 0;
          exports.__esModule = true;
          Object.defineProperty(exports, "%s", {
            get() { reads++; return main; }
          });
          """;
      assertThat(runScript(source.formatted(name)).intValue(), is(1L));
    }

    @Test
    void acceptsMainOnAFunctionObject() throws IOException {
      assertThat(
          runScript("module.exports = function() {}; module.exports.main = () => 42;").intValue(),
          is(42L));
    }

    @Test
    void defaultIsOnlyPreferredForMain() throws IOException {
      var source =
          """
          exports.__esModule = true;
          exports.default = () => "default";
          exports.other = () => "other";
          """;
      assertThat(runScript(source).toString(), is("default"));
      assertThat(invoke(source, "other").toString(), is("other"));
    }

    @Test
    void unrelatedHooksDoNotReadMain() throws IOException {
      var source =
          """
          function main() {}
          Object.defineProperty(exports, "main", { get() { throw Error("unexpected read"); } });
          exports.other = () => 42;
          """;
      assertThat(invoke(source, null), nullValue());
      assertThat(KoLmafia.permitsContinue(), is(true));
      assertThat(invoke(source, "other").intValue(), is(42L));
    }

    @Test
    void namedHooksDoNotRunTheDefaultExport() throws IOException {
      var source =
          """
          exports.__esModule = true;
          Object.defineProperty(exports, "default", { get() { throw Error("unexpected read"); } });
          exports.n = 40;
          exports.other = function (x) { return this.n + x; };
          """;
      assertThat(invoke(source, "other", 2).intValue(), is(42L));
    }

    @Test
    void loadingADependencyDoesNotEvaluateItsDefaultExport() throws IOException {
      var dir = KoLConstants.SCRIPT_LOCATION.toPath();
      var dep = Files.createTempFile(dir, "js-dep-", ".js");
      try {
        Files.writeString(
            dep,
            """
            exports.__esModule = true;
            Object.defineProperty(exports, "default", { get() { throw Error("unexpected read"); } });
            exports.value = 42;
            """);
        assertThat(
            runScript("exports.main = () => require('./" + dep.getFileName() + "').value;")
                .intValue(),
            is(42L));
      } finally {
        Files.deleteIfExists(dep);
      }
    }

    @Test
    void callsAProxiedEntryThroughItsApplyTrap() throws IOException {
      var result =
          runScript(
              """
              module.exports.main = new Proxy(input => input + "?", {
                apply(target, receiver, args) { return target(args[0]) + "!"; }
              });
              """,
              "help");
      assertThat(result.toString(), is("help?!"));
    }

    @Test
    void aReturnDuringAnAbortedDependencyCannotLaunchMain() throws IOException {
      var dep = Files.createTempFile(KoLConstants.SCRIPT_LOCATION.toPath(), "js-dep-", ".js");
      try {
        Files.writeString(
            dep,
            """
            const { abort } = require("kolmafia");
            (function () {
              try { abort("Stopped in dependency"); }
              finally { return 1; }
            })();
            """);
        var result =
            runScript(
                "require('./%s'); exports.main = () => { throw Error('Ran main'); };"
                    .formatted(dep.getFileName()));
        assertThat(result, nullValue());
        assertThat(KoLmafia.getLastMessage(), is("Stopped in dependency"));
        assertThat(KoLmafia.refusesContinue(), is(true));
      } finally {
        Files.deleteIfExists(dep);
      }
    }

    @Test
    void aNonCallableDefaultDoesNotFallBackToMain() throws IOException {
      var result =
          runScript(
              """
              exports.__esModule = true;
              exports.default = 42;
              exports.main = () => { throw Error("Ran main"); };
              """);
      assertThat(result, nullValue());
      assertThat(KoLmafia.permitsContinue(), is(true));
    }
  }
}
