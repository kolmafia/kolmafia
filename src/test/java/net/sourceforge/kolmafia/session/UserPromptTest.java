package net.sourceforge.kolmafia.session;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import net.sourceforge.kolmafia.ui.UserInterface;
import net.sourceforge.kolmafia.ui.UserInterfaceManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class UserPromptTest {
  @AfterEach
  void afterEach() {
    var prompt = UserPrompt.current();
    if (prompt != null) {
      prompt.complete(null);
    }
  }

  @Test
  void answerCompletesMatchingPrompt() {
    var prompt = UserPrompt.open(new UserPrompt.Text("name?", null));

    assertThat(UserPrompt.current(), sameInstance(prompt));
    assertThat(UserPrompt.answer(prompt.id, "Bob"), is(true));
    assertThat(prompt.join(), is("Bob"));
    assertThat(UserPrompt.current(), nullValue());
  }

  @Test
  void answerParsesIdAndValue() {
    var prompt = UserPrompt.open(new UserPrompt.Text("name?", null));

    assertThat(UserPrompt.answer(prompt.id + " Bob Smith"), is(true));
    assertThat(prompt.join(), is("Bob Smith"));
  }

  @Test
  void answerWithoutValueCancels() {
    var prompt = UserPrompt.open(new UserPrompt.Text("name?", null));

    UserPrompt.answer(String.valueOf(prompt.id));

    assertThat(prompt.join(), nullValue());
  }

  @Test
  void answerIgnoresWrongId() {
    var prompt = UserPrompt.open(new UserPrompt.Confirm("sure?"));

    assertThat(UserPrompt.answer(prompt.id + 1, "true"), is(false));
    assertThat(prompt.isDone(), is(false));
  }

  @Test
  void firstAnswerWins() {
    var prompt = UserPrompt.open(new UserPrompt.Confirm("sure?"));

    assertThat(prompt.complete(true), is(true));
    assertThat(prompt.complete(false), is(false));
    assertThat(prompt.join(), is(true));
  }

  @Test
  void expiredPromptCompletesWithFallback() {
    var prompt = UserPrompt.open(new UserPrompt.Confirm("sure?"));

    prompt.expireAfter(10, false);

    assertThat(prompt.join(), is(false));
    assertThat(UserPrompt.current(), nullValue());
  }

  @Test
  void promptIsClosedBeforeItIsAnswered() {
    var prompt = UserPrompt.open(new UserPrompt.Confirm("sure?"));
    var currentWhenAnswered = new AtomicReference<UserPrompt<?>>(prompt);
    prompt.onAnswer(() -> currentWhenAnswered.set(UserPrompt.current()));

    prompt.complete(true);

    assertThat(currentWhenAnswered.get(), nullValue());
  }

  @Test
  void answerBeforeExpiryWins() {
    var prompt = UserPrompt.open(new UserPrompt.Confirm("sure?"));

    prompt.expireAfter(60_000, false);
    UserPrompt.answer(prompt.id, "true");

    assertThat(prompt.join(), is(true));
  }

  @Test
  void secondPromptWaitsForFirst() throws Exception {
    var first = UserPrompt.open(new UserPrompt.Text("one", null));
    var pool = Executors.newSingleThreadExecutor();
    try {
      var second = pool.submit(() -> UserPrompt.open(new UserPrompt.Text("two", null)));

      Thread.sleep(100);
      assertThat(second.isDone(), is(false));

      first.complete("a");
      assertThat(second.get(5, TimeUnit.SECONDS).request.message(), is("two"));
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void interruptedWaitDoesNotReplaceOpenPrompt() throws Exception {
    var first = UserPrompt.open(new UserPrompt.Text("one", null));
    var pool = Executors.newSingleThreadExecutor();
    try {
      var second = pool.submit(() -> UserPrompt.open(new UserPrompt.Text("two", null)));

      Thread.sleep(100);
      pool.shutdownNow();

      var thrown = assertThrows(ExecutionException.class, () -> second.get(5, TimeUnit.SECONDS));
      assertThat(thrown.getCause(), instanceOf(CancellationException.class));
      assertThat(UserPrompt.current(), sameInstance(first));
    } finally {
      pool.shutdownNow();
    }
  }

  @Nested
  class Decoding {
    @Test
    void selectDecodesIndex() {
      var request = new UserPrompt.Select<>("pick", List.of("a", "b", "c"), null, null);

      assertThat(request.decode("1"), is("b"));
      assertThat(request.decode("7"), nullValue());
      assertThat(request.decode(null), nullValue());
    }

    @Test
    void multipleDecodesIndices() {
      var request = new UserPrompt.Multiple<>("pick", List.of("a", "b", "c"), null);

      assertThat(request.decode("0,2"), contains("a", "c"));
      assertThat(request.decode(""), empty());
      assertThat(request.decode(null), empty());
    }

    @Test
    void multipleOnlyOffersVisibleChoices() {
      var request = new UserPrompt.Multiple<>("pick", List.of("a", "b", "c"), o -> !o.equals("b"));

      assertThat(request.options(), contains("a", "c"));
      assertThat(request.decode("1"), contains("c"));
    }

    @Test
    void kindIsRecordName() {
      assertThat(new UserPrompt.Confirm("sure?").kind(), is("confirm"));
      assertThat(new UserPrompt.Multiple<>("pick", List.of(), null).kind(), is("multiple"));
    }
  }

  @Nested
  class Asking {
    @AfterEach
    void afterEach() {
      UserInterfaceManager.set(null);
    }

    @Test
    @SuppressWarnings("unchecked")
    void asksThroughTheUserInterface() {
      UserInterfaceManager.set(
          new UserInterface() {
            @Override
            public <R> void showPrompt(final UserPrompt<R> prompt) {
              ((UserPrompt<Boolean>) prompt).complete(true);
            }
          });

      assertThat(UserPrompt.ask(new UserPrompt.Confirm("sure?")), is(true));
      assertThat(UserPrompt.current(), nullValue());
    }

    @Test
    void fallsBackWhenNobodyAnswersInTime() {
      UserInterfaceManager.set(
          new UserInterface() {
            @Override
            public <R> void showPrompt(final UserPrompt<R> prompt) {}
          });

      assertThat(UserPrompt.ask(new UserPrompt.Text("name?", null), 10, "Bob"), is("Bob"));
    }

    @Test
    void asksOnTheConsoleByDefault() {
      assertThat(UserPrompt.ask(new UserPrompt.Text("name?", null)), nullValue());
      assertThat(UserPrompt.current(), nullValue());
    }

    @Test
    void closesAConsolePromptThatFails() {
      assertThrows(RuntimeException.class, () -> UserPrompt.ask(new UserPrompt.Confirm("sure?")));
      assertThat(UserPrompt.current(), nullValue());
    }
  }
}
