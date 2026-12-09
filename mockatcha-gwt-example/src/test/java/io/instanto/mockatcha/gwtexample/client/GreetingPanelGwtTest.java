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
import static io.instanto.mockatcha.Mockatcha.spy;
import static io.instanto.mockatcha.Mockatcha.verify;

import com.google.gwt.user.client.ui.RootPanel;
import io.instanto.mockatcha.gwt.StrictGwtTestCase;

/** Real widgets in the browser's page, with only the server mocked. */
public class GreetingPanelGwtTest extends StrictGwtTestCase {

  private GreetingPanel panel;
  private GreetingServiceAsync service;
  private GreetingView view;

  @Override
  public String getModuleName() {
    return "io.instanto.mockatcha.gwtexample.GreetingTest";
  }

  @Override
  protected void gwtSetUp() throws Exception {
    super.gwtSetUp();
    panel = new GreetingPanel();
    RootPanel.get().add(panel);
    service = mock(GreetingServiceAsync.class);
    // A spy draws on the real panel and still records what the presenter asked of it.
    view = spy(GreetingView.class, panel);
  }

  @Override
  protected void gwtTearDown() throws Exception {
    RootPanel.get().remove(panel);
    super.gwtTearDown();
  }

  public void testShowsTheGreetingOnThePage() {
    doAnswer(ServerReplies.greeting("Hello, Ada")).when(service).greet(eq("Ada"), any());

    new GreetingPresenter(service, view).greet("Ada");

    assertEquals("Hello, Ada", panel.greetingText());
    assertEquals("false", panel.getElement().getAttribute("aria-busy"));
    assertNull(panel.errorText());
    verify(view).showGreeting("Hello, Ada");
  }

  public void testShowsWhyThereIsNoGreeting() {
    doAnswer(ServerReplies.failure(new IllegalStateException("the server is down")))
        .when(service)
        .greet(eq("Ada"), any());

    new GreetingPresenter(service, view).greet("Ada");

    assertEquals("Could not greet Ada: the server is down", panel.errorText());
    assertEquals("", panel.greetingText());
  }
}
