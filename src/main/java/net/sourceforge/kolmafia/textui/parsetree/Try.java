package net.sourceforge.kolmafia.textui.parsetree;

import java.io.PrintStream;
import net.sourceforge.kolmafia.KoLConstants.MafiaState;
import net.sourceforge.kolmafia.KoLmafia;
import net.sourceforge.kolmafia.StaticEntity;
import net.sourceforge.kolmafia.textui.AshRuntime;
import net.sourceforge.kolmafia.textui.DataTypes;
import net.sourceforge.kolmafia.textui.Location;
import net.sourceforge.kolmafia.textui.ScriptRuntime;

public class Try extends Command {
  private final Scope body, finalClause;

  public Try(final Location location, final Scope body, final Scope finalClause) {
    super(location);
    this.body = body;
    this.finalClause = finalClause;
  }

  @Override
  public Value execute(final AshRuntime interpreter) {
    // We can't catch script ABORTs
    if (!KoLmafia.permitsContinue()) {
      interpreter.setState(ScriptRuntime.State.EXIT);
      return null;
    }

    Value result = DataTypes.VOID_VALUE;
    interpreter.traceIndent();
    if (ScriptRuntime.isTracing()) {
      interpreter.trace("Entering try body");
    }

    try {
      result = this.body.execute(interpreter);
    } catch (Exception e) {
      // *** Here is where we would look at catch blocks and find which, if any
      // *** will handle this exception.
      //
      // If no catch block swallows this error, propagate it upwards
      interpreter.traceUnindent();
      throw e;
    } finally {
      if (this.finalClause != null) {
        ScriptRuntime.State oldState = interpreter.getState();
        boolean userAborted = StaticEntity.userAborted;
        MafiaState continuationState = StaticEntity.getContinuationState();

        KoLmafia.forceContinue();
        interpreter.setState(ScriptRuntime.State.NORMAL);

        if (ScriptRuntime.isTracing()) {
          interpreter.trace("Entering finally, saved state: " + oldState);
        }

        // A return or an exception in cleanup can replace an ordinary completion,
        // but the caller still has to see a hard abort.
        boolean aborted = userAborted || continuationState == MafiaState.ABORT;
        Value fresult;
        try {
          fresult = this.finalClause.execute(interpreter);
        } finally {
          if (aborted) {
            interpreter.setState(ScriptRuntime.State.EXIT);
            StaticEntity.setContinuationState(MafiaState.ABORT);
            if (userAborted) StaticEntity.userAborted = true;
          }
        }

        // The finally clause can itself abort.
        if (!KoLmafia.permitsContinue()) {
          interpreter.setState(ScriptRuntime.State.EXIT);
        }

        if (interpreter.getState() == ScriptRuntime.State.EXIT) {
          interpreter.traceUnindent();
          return null;
        }

        if (interpreter.getState() == ScriptRuntime.State.RETURN) {
          interpreter.traceUnindent();
          return fresult;
        }

        interpreter.setState(oldState);
        if (continuationState != MafiaState.CONTINUE)
          StaticEntity.setContinuationState(continuationState);
      }
    }

    interpreter.traceUnindent();
    return result;
  }

  @Override
  public boolean assertBarrier() {
    return this.body.assertBarrier() || this.finalClause.assertBarrier();
  }

  @Override
  public boolean assertBreakable() {
    return this.body.assertBreakable() || this.finalClause.assertBreakable();
  }

  @Override
  public String toString() {
    return "try";
  }

  @Override
  public void print(final PrintStream stream, final int indent) {
    AshRuntime.indentLine(stream, indent);
    stream.println("<TRY>");

    this.body.print(stream, indent + 1);

    if (this.finalClause != null) {
      AshRuntime.indentLine(stream, indent);
      stream.println("<FINALLY>");

      this.finalClause.print(stream, indent + 1);
    }
  }
}
