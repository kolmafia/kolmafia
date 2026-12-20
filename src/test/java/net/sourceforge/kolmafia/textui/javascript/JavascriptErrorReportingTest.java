package net.sourceforge.kolmafia.textui.javascript;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

import net.sourceforge.kolmafia.KoLmafia;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JavascriptErrorReportingTest {
  @AfterEach
  void cleanUp() {
    JavascriptRuntime.clearSessionStorage();
    KoLmafia.forceContinue();
  }

  @Nested
  class Reports {
    @ParameterizedTest
    @ValueSource(strings = {"Promise.reject(value);", "Promise.reject(value); 42;"})
    void preservesTheErrorKindEvenAfterTheGlobalIsReplaced(String action) {
      var runtime =
          new JavascriptRuntime(
              """
              const value = new TypeError("bad argument");
              globalThis.Error = null;
              """
                  + action);
      runtime.execute(null, null);
      assertThat(KoLmafia.getLastMessage(), containsString("TypeError: bad argument"));
      assertThat(KoLmafia.permitsContinue(), is(false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Promise.reject(value);", "Promise.reject(value); 42;"})
    void reportingARejectedObjectDoesNotRunItsCoercionMethods(String action) {
      var runtime =
          new JavascriptRuntime(
              """
              const value = {toString() {
                sessionStorage.setItem("ran", "yes");
                return "misleading";
              }};
              """
                  + action);
      runtime.execute(null, null);
      assertThat(JavascriptRuntime.storedSessions.get(null).getItem("ran"), nullValue());
      assertThat(KoLmafia.permitsContinue(), is(false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Promise.reject(value);", "Promise.reject(value); 42;"})
    void reportingARejectionDoesNotReadAnErrorMessageGetter(String action) {
      var runtime =
          new JavascriptRuntime(
              """
              const value = Error("original");
              Object.defineProperty(value, "message", {get() {
                sessionStorage.setItem("ran", "yes");
                throw "misleading";
              }});
              """
                  + action);
      runtime.execute(null, null);
      assertThat(JavascriptRuntime.storedSessions.get(null).getItem("ran"), nullValue());
      assertThat(KoLmafia.permitsContinue(), is(false));
      assertThat(KoLmafia.getLastMessage(), containsString("Error"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"throw value;", "Promise.reject(value);", "Promise.reject(value); 42;"})
    void reportingAnErrorDoesNotCallACustomStackFormatter(String action) {
      var runtime =
          new JavascriptRuntime(
              """
              Error.prepareStackTrace = () => {
                sessionStorage.setItem("ran", "yes");
                return "misleading";
              };
              const value = Error("original");
              """
                  + action);
      runtime.execute(null, null);
      assertThat(JavascriptRuntime.storedSessions.get(null).getItem("ran"), nullValue());
      assertThat(KoLmafia.getLastMessage(), containsString("original"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"throw value;", "Promise.reject(value);", "Promise.reject(value); 42;"})
    void ignoresCustomStackGetters(String action) {
      new JavascriptRuntime(
              """
              const value = Error("original");
              Object.defineProperty(value, "stack", {get() {
                sessionStorage.setItem("ran", "yes");
                return "misleading";
              }});
              """
                  + action)
          .execute(null, null);
      assertThat(JavascriptRuntime.storedSessions.get(null).getItem("ran"), nullValue());
      assertThat(KoLmafia.getLastMessage(), containsString("original"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "undefined"})
    void reportsNullishReasons(String reason) {
      new JavascriptRuntime("Promise.reject(" + reason + "); 42;").execute(null, null);
      assertThat(
          KoLmafia.getLastMessage(), containsString("Unhandled rejected Promise: " + reason));
    }
  }
}
