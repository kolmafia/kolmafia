package net.sourceforge.kolmafia;

import static internal.helpers.Player.withContinuationState;
import static internal.helpers.Player.withEquipped;
import static internal.helpers.Player.withFamiliar;
import static internal.helpers.Player.withHttpClientBuilder;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

import internal.helpers.Cleanups;
import internal.network.FakeHttpClientBuilder;
import net.sourceforge.kolmafia.KoLConstants.MafiaState;
import net.sourceforge.kolmafia.SpecialOutfit.Checkpoint;
import net.sourceforge.kolmafia.equipment.Slot;
import net.sourceforge.kolmafia.objectpool.FamiliarPool;
import net.sourceforge.kolmafia.objectpool.ItemPool;
import net.sourceforge.kolmafia.preferences.Preferences;
import net.sourceforge.kolmafia.request.EquipmentRequest;
import net.sourceforge.kolmafia.session.EquipmentManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

public class SpecialOutfitTest {
  private static final AdventureResult LEAD_NECKLACE = ItemPool.get(ItemPool.LEAD_NECKLACE, 1);
  private static final AdventureResult SUGAR_SHIELD = ItemPool.get(ItemPool.SUGAR_SHIELD, 1);

  @BeforeAll
  static void beforeAll() {
    KoLCharacter.reset("SpecialOutfitTest");
  }

  @BeforeEach
  void beforeEach() {
    Preferences.reset("SpecialOutfitTest");
  }

  @AfterEach
  void afterEach() {
    SpecialOutfit.forgetCheckpoints();
  }

  @Nested
  class FamiliarCheckpoints {
    @Test
    void recordsTheActiveFamiliar() {
      var cleanups =
          new Cleanups(
              withFamiliar(FamiliarPool.MOSQUITO),
              withEquipped(Slot.FAMILIAR, ItemPool.LEAD_NECKLACE));

      try (cleanups) {
        Checkpoint checkpoint = new Checkpoint();

        assertThat(checkpoint.getFamiliarId(), is(FamiliarPool.MOSQUITO));
        assertThat(checkpoint.get(Slot.FAMILIAR), is(LEAD_NECKLACE));
      }
    }

    @Test
    void doesNotMoveFamiliarItemOntoASwitchedFamiliar() {
      var builder = new FakeHttpClientBuilder();
      var cleanups =
          new Cleanups(
              withHttpClientBuilder(builder),
              withContinuationState(),
              withFamiliar(FamiliarPool.MOSQUITO),
              withEquipped(Slot.FAMILIAR, ItemPool.LEAD_NECKLACE));

      try (cleanups) {
        Checkpoint checkpoint = new Checkpoint();

        // Switch to a familiar with no equipment. It could wear the lead necklace.
        try (var _ = withFamiliar(FamiliarPool.LEPRECHAUN)) {
          assertThat(EquipmentManager.getEquipment(Slot.FAMILIAR), is(EquipmentRequest.UNEQUIP));

          checkpoint.close();

          // The lead necklace belongs to the Mosquito; don't try to equip it on the Leprechaun.
          assertThat(builder.client.getRequests(), empty());
          assertThat(EquipmentManager.getEquipment(Slot.FAMILIAR), is(EquipmentRequest.UNEQUIP));
          assertThat(StaticEntity.getContinuationState(), is(MafiaState.CONTINUE));
        }
      }
    }

    @Test
    void stillRestoresFamiliarItemForTheSameFamiliar() {
      var builder = new FakeHttpClientBuilder();
      var cleanups =
          new Cleanups(
              withHttpClientBuilder(builder),
              withContinuationState(),
              withFamiliar(FamiliarPool.MOSQUITO),
              withEquipped(Slot.FAMILIAR, ItemPool.LEAD_NECKLACE));

      try (cleanups) {
        Checkpoint checkpoint = new Checkpoint();

        // Same familiar, but its item was removed
        EquipmentManager.setEquipment(Slot.FAMILIAR, EquipmentRequest.UNEQUIP);

        checkpoint.close();

        // The checkpoint tries to put the lead necklace back on the Mosquito
        assertThat(builder.client.getRequests(), not(empty()));
      }
    }

    @Test
    void replacingFamiliarItemSkipsCheckpointsForOtherFamiliars() {
      var cleanups =
          new Cleanups(
              withFamiliar(FamiliarPool.MOSQUITO),
              withEquipped(Slot.FAMILIAR, ItemPool.LEAD_NECKLACE));

      try (cleanups) {
        Checkpoint checkpoint = new Checkpoint();

        try (var _ = withFamiliar(FamiliarPool.LEPRECHAUN)) {
          SpecialOutfit.replaceEquipmentInSlot(SUGAR_SHIELD, Slot.FAMILIAR);

          // Taken while the Mosquito was active, so it keeps the Mosquito's item
          assertThat(checkpoint.get(Slot.FAMILIAR), is(LEAD_NECKLACE));
        }
      }
    }

    @Test
    void replacingFamiliarItemUpdatesCheckpointsForTheSameFamiliar() {
      var cleanups =
          new Cleanups(
              withFamiliar(FamiliarPool.MOSQUITO),
              withEquipped(Slot.FAMILIAR, ItemPool.LEAD_NECKLACE));

      try (cleanups) {
        Checkpoint checkpoint = new Checkpoint();

        SpecialOutfit.replaceEquipmentInSlot(SUGAR_SHIELD, Slot.FAMILIAR);

        assertThat(checkpoint.get(Slot.FAMILIAR), is(SUGAR_SHIELD));
      }
    }
  }
}
