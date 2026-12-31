package net.sourceforge.kolmafia.textui;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.sourceforge.kolmafia.KoLConstants;
import net.sourceforge.kolmafia.KoLmafia;
import net.sourceforge.kolmafia.RequestLogger;
import net.sourceforge.kolmafia.textui.parsetree.Function;
import net.sourceforge.kolmafia.textui.parsetree.Type;
import net.sourceforge.kolmafia.textui.parsetree.UserDefinedFunction;
import net.sourceforge.kolmafia.textui.parsetree.Value;
import net.sourceforge.kolmafia.textui.parsetree.VarArgType;
import net.sourceforge.kolmafia.textui.parsetree.Variable;
import net.sourceforge.kolmafia.textui.parsetree.VariableReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class AshRuntimeTest {
  @Test
  void parsedScriptKeepsNoTokens() {
    AshRuntime runtime = new AshRuntime();

    assertTrue(
        runtime.validate(
            new File(KoLConstants.SCRIPT_LOCATION, "self_importing_script.ash"), null));
    assertTrue(runtime.getParser().getTokens().isEmpty());
  }

  @Nested
  class RequestUserParams {
    AshRuntime runtime = new AshRuntime();

    // boolean requestUserParams(
    //     final Function targetFunction,
    //     final Object[] parameters,
    //     Object[] values)
    //
    // parameters is an array of Strings from user input
    // values is an array of parsed Values from parameters
    // values[0] is the AshRuntime interpreter

    VariableReference makeVariableReference(Type type, String name) {
      Location location = null;
      Variable variable = new Variable(name, type, location);
      return new VariableReference(location, variable);
    }

    @Nested
    class VarArgs {
      // void main(string command, int... args)
      Function main1 =
          new UserDefinedFunction(
              "main",
              DataTypes.VOID_TYPE,
              List.of(
                  makeVariableReference(DataTypes.STRING_TYPE, "command"),
                  makeVariableReference(new VarArgType(DataTypes.INT_TYPE), "args")),
              null);

      @Test
      void requiredParameterAndZeroOptionalParameters() {
        Object[] parameters = {"list"};
        Object[] values = new Object[3];
        values[0] = runtime;
        boolean result = runtime.requestUserParams(main1, parameters, values);
        assertTrue(result);
        assertTrue(values[1] instanceof Value);
        Value value1 = (Value) values[1];
        assertEquals(DataTypes.STRING_TYPE, value1.getType());
        assertEquals("list", value1.toString());
        assertTrue(values[2] instanceof Value);
        Value value2 = (Value) values[2];
        assertTrue(value2.getType() instanceof VarArgType);
        assertTrue(value2.content instanceof Value[]);
        Value[] content = (Value[]) value2.content;
        assertEquals(0, content.length);
      }

      @Test
      void requiredParameterAndOptionalParameters() {
        Object[] parameters = {"list", "10", "20", "30"};
        Object[] values = new Object[3];
        values[0] = runtime;
        boolean result = runtime.requestUserParams(main1, parameters, values);
        assertTrue(result);
        assertTrue(values[1] instanceof Value);
        Value value1 = (Value) values[1];
        assertEquals(DataTypes.STRING_TYPE, value1.getType());
        assertEquals("list", value1.toString());
        assertTrue(values[2] instanceof Value);
        Value value2 = (Value) values[2];
        assertTrue(value2.getType() instanceof VarArgType);
        assertTrue(value2.content instanceof Value[]);
        Value[] content = (Value[]) value2.content;
        assertEquals(3, content.length);
        assertEquals(10, content[0].contentLong);
        assertEquals(20, content[1].contentLong);
        assertEquals(30, content[2].contentLong);
      }

      // void main(string... params)
      Function main2 =
          new UserDefinedFunction(
              "main",
              DataTypes.VOID_TYPE,
              List.of(makeVariableReference(new VarArgType(DataTypes.STRING_TYPE), "params")),
              null);

      @Test
      void noRequiredParameterAndZeroOptionalParameters() {
        Object[] parameters = {};
        Object[] values = new Object[2];
        values[0] = runtime;
        boolean result = runtime.requestUserParams(main2, parameters, values);
        assertTrue(result);
        assertTrue(values[1] instanceof Value);
        Value value1 = (Value) values[1];
        assertTrue(value1.getType() instanceof VarArgType);
        assertTrue(value1.content instanceof Value[]);
        Value[] content = (Value[]) value1.content;
        assertEquals(0, content.length);
      }

      @Test
      void noRequiredParameterAndOneOptionalParameters() {
        Object[] parameters = {"foo bar baz"};
        Object[] values = new Object[2];
        values[0] = runtime;
        boolean result = runtime.requestUserParams(main2, parameters, values);
        assertTrue(result);
        assertTrue(values[1] instanceof Value);
        Value value1 = (Value) values[1];
        assertTrue(value1.getType() instanceof VarArgType);
        assertTrue(value1.content instanceof Value[]);
        Value[] content = (Value[]) value1.content;
        assertEquals(1, content.length);
        assertEquals("foo bar baz", content[0].contentString);
      }

      @Test
      void noRequiredParameterAndThreeOptionalParameters() {
        Object[] parameters = {"foo", "bar", "baz"};
        Object[] values = new Object[2];
        values[0] = runtime;
        boolean result = runtime.requestUserParams(main2, parameters, values);
        assertTrue(result);
        assertTrue(values[1] instanceof Value);
        Value value1 = (Value) values[1];
        assertTrue(value1.getType() instanceof VarArgType);
        assertTrue(value1.content instanceof Value[]);
        Value[] content = (Value[]) value1.content;
        assertEquals(3, content.length);
        assertEquals("foo", content[0].contentString);
        assertEquals("bar", content[1].contentString);
        assertEquals("baz", content[2].contentString);
      }

      // void main(int... args)
      Function main3 =
          new UserDefinedFunction(
              "main",
              DataTypes.VOID_TYPE,
              List.of(makeVariableReference(new VarArgType(DataTypes.ITEM_TYPE), "args")),
              null);

      @Test
      void noParameterAndBogusOptionalParameter() {
        Object[] parameters = {"bogus"};
        Object[] values = new Object[2];
        values[0] = runtime;
        ByteArrayOutputStream ostream = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(ostream, true)) {
          RequestLogger.openCustom(out);
          boolean result = runtime.requestUserParams(main3, parameters, values);
          String output = ostream.toString().trim();
          RequestLogger.closeCustom();
          assertFalse(result);
          assertEquals("Bad item value: \"bogus\"", output);
        }
      }
    }
  }

  @Nested
  class Invocation {
    @AfterEach
    void reset() {
      AshRuntime.forgetPendingState();
      KoLmafia.forceContinue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abort('halt');", "session_logs(-1);", "exit;"})
    void anEarlyExitLeavesNoInterpreterForTheNextCommand(String source) {
      var runtime = new AshRuntime();
      assertThat(
          runtime.validate(null, new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))),
          is(true));
      runtime.execute("main", null, true);
      KoLmafia.forceContinue();
      // With no active ASH call, pending state must not attach to a finished script.
      AshRuntime.rememberPendingState();
      assertThat(AshRuntime.getContinueValue(), is(true));
    }

    @Test
    void canceledArgumentsLeaveNoMainFrame() {
      var runtime = new AshRuntime();
      assertThat(
          runtime.validate(
              null,
              new ByteArrayInputStream("void main(int n) {}".getBytes(StandardCharsets.UTF_8))),
          is(true));
      runtime.execute("main", new Object[] {null}, true);
      assertThat(runtime.getCallFrames(), empty());
    }

    @Test
    void failedInvocationReleasesOnlyItsOwnFrames() {
      var runtime =
          new AshRuntime() {
            @Override
            boolean requestUserParams(Function function, Object[] arguments, Object[] values) {
              pushFrame("nested");
              throw new ScriptException("failed to get arguments");
            }
          };
      assertThat(
          runtime.validate(
              null, new ByteArrayInputStream("void main() {}".getBytes(StandardCharsets.UTF_8))),
          is(true));
      runtime.pushFrame("caller");
      var caller = runtime.getCallFrames();
      runtime.execute("main", null, true);
      assertThat(runtime.getCallFrames(), is(caller));
    }

    @Test
    void pendingStateIsLocalToAnActiveInvocation() {
      var runtime =
          new AshRuntime() {
            @Override
            boolean requestUserParams(Function function, Object[] arguments, Object[] values) {
              rememberPendingState();
              assertThat(getContinueValue(), is(false));
              assertThat(
                  CompletableFuture.supplyAsync(AshRuntime::getContinueValue).join(), is(true));
              new AshRuntime().execute(null, null, true);
              assertThat(getContinueValue(), is(false));
              return false;
            }
          };
      assertThat(
          runtime.validate(
              null, new ByteArrayInputStream("void main() {}".getBytes(StandardCharsets.UTF_8))),
          is(true));
      runtime.execute("main", null, true);
      assertThat(AshRuntime.getContinueValue(), is(true));
    }
  }
}
