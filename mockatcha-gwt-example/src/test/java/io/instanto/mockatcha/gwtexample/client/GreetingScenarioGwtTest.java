/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwtexample.client;

import static io.instanto.mockatcha.ArgumentMatchers.any;
import static io.instanto.mockatcha.ArgumentMatchers.eq;
import static io.instanto.mockatcha.Mockatcha.doAnswer;
import static io.instanto.mockatcha.Mockatcha.mock;
import static io.instanto.mockatcha.bdd.Bdd.expect;
import static io.instanto.mockatcha.bdd.Bdd.scenario;

import io.instanto.mockatcha.gwt.StrictGwtTestCase;

/** The same behaviour as Given-When-Then scenarios, with mockatcha-bdd. */
public class GreetingScenarioGwtTest extends StrictGwtTestCase {

  @Override
  public String getModuleName() {
    return "io.instanto.mockatcha.gwtexample.GreetingTest";
  }

  public void testGreetsTheNameTyped() {
    GreetingServiceAsync service = mock(GreetingServiceAsync.class);
    GreetingView view = mock(GreetingView.class);
    GreetingPresenter presenter = new GreetingPresenter(service, view);

    scenario("Greeting someone")
        .given(
            "the server greets Ada",
            () ->
                doAnswer(ServerReplies.greeting("Hello, Ada"))
                    .when(service)
                    .greet(eq("Ada"), any()))
        .when("Ada's name is typed with spaces around it", () -> presenter.greet("  Ada "))
        .then(
            "the greeting is shown",
            ignored -> expect(view, "showGreeting").toHaveBeenCalledWith("Hello, Ada"))
        .and(
            "the view is busy only while the server answers",
            () -> expect(view, "setBusy").toHaveBeenCalledTimes(2));
  }

  public void testAsksForANameWhenNoneIsTyped() {
    GreetingServiceAsync service = mock(GreetingServiceAsync.class);
    GreetingView view = mock(GreetingView.class);
    GreetingPresenter presenter = new GreetingPresenter(service, view);

    scenario("Greeting nobody")
        .when("nothing is typed", () -> presenter.greet(""))
        .then(
            "a name is asked for",
            ignored -> expect(view, "showError").toHaveBeenCalledWith("Enter a name"))
        .and("the server is not asked", () -> expect(service).toHaveNoInteractions());
  }
}
