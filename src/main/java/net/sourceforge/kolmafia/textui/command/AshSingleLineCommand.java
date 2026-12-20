package net.sourceforge.kolmafia.textui.command;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import net.sourceforge.kolmafia.KoLConstants;
import net.sourceforge.kolmafia.KoLmafia;
import net.sourceforge.kolmafia.KoLmafiaCLI.ParameterHandling;
import net.sourceforge.kolmafia.RequestLogger;
import net.sourceforge.kolmafia.StaticEntity;
import net.sourceforge.kolmafia.textui.AshRuntime;
import net.sourceforge.kolmafia.textui.DataTypes;
import net.sourceforge.kolmafia.textui.RuntimeLibrary;
import net.sourceforge.kolmafia.textui.parsetree.CompositeValue;
import net.sourceforge.kolmafia.textui.parsetree.Value;

public class AshSingleLineCommand extends AbstractCommand {
  public AshSingleLineCommand() {
    this.flags = ParameterHandling.FULL_LINE;
    this.usage = " <statement> - test a line of ASH code without having to edit a script.";
  }

  @Override
  public void run(final String cmd, String parameters) {
    if (!parameters.endsWith(";") && !parameters.endsWith("}")) {
      parameters += ";";
    }

    ByteArrayInputStream istream =
        new ByteArrayInputStream(
            (parameters + KoLConstants.LINE_BREAK).getBytes(StandardCharsets.UTF_8));

    AshRuntime interpreter = new AshRuntime();
    if (!interpreter.validate(null, istream)) return;
    Value rv;

    try {
      interpreter.cloneRelayScript(this.callerController);
      rv = interpreter.execute("main", null);
    } finally {
      interpreter.finishRelayScript();
    }

    if (cmd.endsWith("q")) {
      return;
    }

    switch (StaticEntity.getContinuationState()) {
      case CONTINUE -> KoLmafia.updateDisplay("Returned: " + rv);
      case ERROR -> {
        // Some library functions return a fallback on error. Show it without
        // clearing the error or replacing the original message for the caller.
        if (rv == null || rv.getType().equals(DataTypes.VOID_TYPE)) return;
        RequestLogger.printLine("Returned: " + rv);
      }
      default -> {
        return;
      }
    }

    rv = Value.asProxy(rv);
    if (rv instanceof CompositeValue) {
      RuntimeLibrary.dump((CompositeValue) rv);
    }
  }
}
