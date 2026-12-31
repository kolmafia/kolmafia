package net.sourceforge.kolmafia.textui.command;

import static internal.helpers.Player.withEffect;
import static internal.helpers.Player.withEquipped;
import static internal.helpers.Player.withFamiliar;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

import internal.helpers.Cleanups;
import net.sourceforge.kolmafia.KoLConstants.MafiaState;
import net.sourceforge.kolmafia.StaticEntity;
import net.sourceforge.kolmafia.equipment.Slot;
import net.sourceforge.kolmafia.objectpool.FamiliarPool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class ModifierTraceCommandTest extends AbstractCommandTestBase {

  public ModifierTraceCommandTest() {
    this.command = "modtrace";
  }

  @BeforeEach
  public void setUp() {
    StaticEntity.setContinuationState(MafiaState.CONTINUE);
  }

  @Test
  public void noMatchIsError() {
    String output = execute("fhqwhgads");

    assertErrorState();
    assertThat(output.trim(), equalTo("No matching modifiers - use 'modref' to list."));
  }

  @Test
  public void tooManyMatchIsError() {
    String output = execute("");

    assertErrorState();
    assertThat(output.trim(), equalTo("Too many matching modifiers - use 'modref' to list."));
  }

  @Test
  public void matchDisplaysExtantModifiers() {
    var cleanups = withEffect("Fat Leon's Phat Loot Lyric");

    try (cleanups) {
      String output = execute("item drop");

      assertContinueState();
      assertThat(output, containsString("Fat Leon's Phat Loot Lyric"));
      assertThat(output, containsString("+20.00"));
      assertThat(output, not(containsString("Cosmic Ball in the Air")));
    }
  }

  @Test
  public void tracesPowerBasedWeightCapOnHatrackHat() {
    var cleanups =
        new Cleanups(
            withFamiliar(FamiliarPool.HATRACK, 400), withEquipped(Slot.FAMILIAR, "antique helmet"));

    try (cleanups) {
      String output = execute("familiar weight cap");

      assertContinueState();
      assertThat(output, containsString("Fam Eq"));
      assertThat(output, containsString("antique helmet"));
      assertThat(output, containsString("37.00"));
    }
  }

  @Test
  public void tracesNakedHatrackWeightCap() {
    var cleanups = withFamiliar(FamiliarPool.HATRACK, 400);

    try (cleanups) {
      String output = execute("familiar weight cap");

      assertContinueState();
      assertThat(output, containsString("Familiar"));
      assertThat(output, containsString("naked hatrack"));
      assertThat(output, containsString("1.00"));
    }
  }
}
