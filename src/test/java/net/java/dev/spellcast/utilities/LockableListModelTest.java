package net.java.dev.spellcast.utilities;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class LockableListModelTest {
  private static class RecordingListener implements LockableListModel.ListListener {
    final List<String> events = new ArrayList<>();
    final List<Object> sources = new ArrayList<>();

    @Override
    public void contentsChanged(final Object source, final int index0, final int index1) {
      this.events.add("changed " + index0 + "-" + index1);
      this.sources.add(source);
    }

    @Override
    public void intervalAdded(final Object source, final int index0, final int index1) {
      this.events.add("added " + index0 + "-" + index1);
      this.sources.add(source);
    }

    @Override
    public void intervalRemoved(final Object source, final int index0, final int index1) {
      this.events.add("removed " + index0 + "-" + index1);
      this.sources.add(source);
    }
  }

  @Nested
  class Listeners {
    @Test
    void tellsListenersWhatChanged() {
      var list = new LockableListModel<String>();
      var listener = new RecordingListener();
      list.addListListener(listener);

      list.add("a");
      list.add("b");
      list.remove("a");
      list.setSelectedItem("b");

      assertThat(list.getSelectedItem(), is("b"));
      assertThat(
          listener.events, contains("added 0-0", "added 1-1", "removed 0-0", "changed -1--1"));
      assertThat(listener.sources, contains(list, list, list, list));
    }

    @Test
    void stopsTellingRemovedListeners() {
      var list = new LockableListModel<String>();
      var listener = new RecordingListener();
      list.addListListener(listener);
      list.removeListListener(listener);

      list.add("a");

      assertThat(listener.events, empty());
    }

    @Test
    void mirrorsNameTheChangedListAsSource() {
      var list = new LockableListModel<String>();
      list.add("b");
      list.add("a");
      var mirror = list.getMirrorImage();
      var listener = new RecordingListener();
      mirror.addListListener(listener);

      list.sort();

      assertThat(mirror, contains("a", "b"));
      assertThat(listener.sources, contains(list));
    }

    @Test
    void doesNotReenterListeners() {
      var list = new LockableListModel<String>();
      var listener =
          new RecordingListener() {
            @Override
            public void intervalAdded(final Object source, final int index0, final int index1) {
              super.intervalAdded(source, index0, index1);
              list.touch();
            }
          };
      list.addListListener(listener);

      list.add("a");

      assertThat(listener.events, contains("added 0-0"));
    }

    @Test
    void tellsEveryListenerWhenOneIsRemovedMidEvent() {
      var list = new LockableListModel<String>();
      var first = new RecordingListener();
      var second =
          new RecordingListener() {
            @Override
            public void intervalAdded(final Object source, final int index0, final int index1) {
              super.intervalAdded(source, index0, index1);
              list.removeListListener(first);
            }
          };
      list.addListListener(first);
      list.addListListener(second);

      list.add("a");

      assertThat(first.events, contains("added 0-0"));
      assertThat(second.events, contains("added 0-0"));
    }

    @Test
    void clonesHaveNoListeners() {
      var list = new LockableListModel<String>();
      var listener = new RecordingListener();
      list.addListListener(listener);

      @SuppressWarnings("unchecked")
      var copy = (LockableListModel<String>) list.clone();
      copy.add("a");

      assertThat(listener.events, empty());
    }
  }

  @Nested
  class ThrowingListeners {
    /** Throws on the first event it gets, like a Swing list updated from the wrong thread. */
    private static class ThrowOnceListener implements LockableListModel.ListListener {
      boolean thrown = false;

      private void maybeThrow() {
        if (!this.thrown) {
          this.thrown = true;
          throw new IllegalStateException("listener failed");
        }
      }

      @Override
      public void contentsChanged(final Object source, final int index0, final int index1) {
        this.maybeThrow();
      }

      @Override
      public void intervalAdded(final Object source, final int index0, final int index1) {
        this.maybeThrow();
      }

      @Override
      public void intervalRemoved(final Object source, final int index0, final int index1) {
        this.maybeThrow();
      }
    }

    @Test
    void laterEventsAreStillDeliveredAfterAListenerThrows() {
      var list = new LockableListModel<String>();
      var recorder = new RecordingListener();
      list.addListListener(recorder);
      // Listeners are called last-added first, so this one fails before the recorder runs
      list.addListListener(new ThrowOnceListener());

      assertThrows(IllegalStateException.class, () -> list.add("a"));

      list.add("b");
      list.clear();
      list.sort();

      assertThat(recorder.events, hasItem("added 1-1"));
      assertThat(recorder.events, hasItem("removed 0-1"));
    }
  }
}
