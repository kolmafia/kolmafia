package net.sourceforge.kolmafia.textui.javascript;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class StorageTest {
  @Test
  void canFetchKeyByIndex() {
    var storage = new Storage();

    storage.setItem("a", "1");
    storage.setItem("b", "2");
    storage.setItem("c", "3");

    assertThat(storage.getLength(), is(3));
    assertThat(storage.key(1), is("b"));
  }

  @Test
  void clearRemovesValuesAndKeys() {
    var storage = new Storage();

    storage.setItem("a", "1");
    storage.setItem("b", "2");
    storage.setItem("c", "3");
    storage.clear();

    assertThat(storage.getLength(), is(0));
    assertThat(storage.getItem("a"), nullValue());
    assertThat(storage.key(0), nullValue());
  }

  @Test
  void keyIsNullIfOutOfBounds() {
    var storage = new Storage();

    storage.setItem("a", "1");
    storage.setItem("b", "2");
    storage.setItem("c", "3");

    assertThat(storage.key(3), nullValue());
  }

  @Nested
  class KeyOrder {
    private final Storage storage = new Storage();

    @Test
    void replacingAnItemKeepsItsOriginalIndex() {
      storage.setItem("a", "1");
      storage.setItem("b", "2");
      storage.setItem("a", "3");
      storage.setItem("c", "4");

      assertThat(storage.getItem("a"), is("3"));
      assertThat(storage.getLength(), is(3));
      assertThat(storage.key(0), is("a"));
      assertThat(storage.key(1), is("b"));
      assertThat(storage.key(2), is("c"));
      assertThat(storage.key(3), nullValue());
    }

    @Test
    void removingAnEqualKeyClosesTheGapAndReinsertingAppendsIt() {
      storage.setItem("a", "1");
      storage.setItem("b", "2");
      storage.removeItem(new String("a"));

      assertThat(storage.getItem("a"), nullValue());
      assertThat(storage.key(0), is("b"));
      assertThat(storage.key(1), nullValue());

      storage.setItem("a", "3");
      assertThat(storage.key(1), is("a"));
    }

    @Test
    void negativeIndexReturnsNull() {
      storage.setItem("a", "1");

      assertThat(storage.key(-1), nullValue());
    }
  }
}
