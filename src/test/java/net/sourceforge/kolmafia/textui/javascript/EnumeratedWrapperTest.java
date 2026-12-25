package net.sourceforge.kolmafia.textui.javascript;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Collections;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.sourceforge.kolmafia.KoLCharacter;
import net.sourceforge.kolmafia.KoLConstants;
import net.sourceforge.kolmafia.KoLmafia;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class EnumeratedWrapperTest {
  @BeforeAll
  static void initialize() {
    KoLCharacter.reset("EnumeratedWrapperTest");
  }

  @AfterEach
  void cleanUp() {
    JavascriptRuntime.clearSessionStorage();
    KoLmafia.forceContinue();
  }

  @Test
  void lookupsKeepTheirTypeWhenTheReceiverIsUnrelated() {
    var runtime =
        new JavascriptRuntime(
            """
        const get = Item.get;
        const item = get.call(Skill.none, 2);
        item === get(2) && item === get.call(null, 2) && item === toItem(2);
        """);
    assertThat(runtime.execute(null, null).toString(), is("true"));
  }

  @Test
  void concurrentScriptsKeepTheirOwnItemIdentities() throws Exception {
    var barrier = new CyclicBarrier(4);
    Callable<Boolean> run =
        () -> {
          var runtime =
              new JavascriptRuntime(
                  """
          const item = Item.get(2);
          Item.get("none") === Item.none && Item.get("seal tooth") === item &&
            toItem(2) === item && Item.get([2, 2])[0] === item;
          """);
          barrier.await(10, TimeUnit.SECONDS);
          for (int i = 0; i < 10; i++) {
            var result = runtime.execute(null, null);
            if (result == null || !result.toString().equals("true")) return false;
          }
          return true;
        };
    try (var workers = Executors.newFixedThreadPool(barrier.getParties())) {
      var tasks = Collections.nCopies(barrier.getParties(), run);
      for (var result : workers.invokeAll(tasks, 30, TimeUnit.SECONDS)) {
        assertThat(result.get(), is(true));
      }
    }
  }

  @Test
  void requiredModulesShareItemIdentitiesWithTheirScript() throws IOException {
    var dir = KoLConstants.SCRIPT_LOCATION.toPath();
    var dep = Files.createTempFile(dir, "js-dep-", ".js");
    var entry = Files.createTempFile(dir, "js-entry-", ".js");
    try {
      Files.writeString(dep, "exports.item = require('kolmafia').toItem(2);");
      Files.writeString(
          entry,
          "const { item } = require('./%s'); exports.main = () => item === Item.get(2);"
              .formatted(dep.getFileName()));
      var result = new JavascriptRuntime(entry.toFile()).execute("main", null);
      assertThat(result.toString(), is("true"));
    } finally {
      Files.deleteIfExists(dep);
      Files.deleteIfExists(entry);
    }
  }
}
