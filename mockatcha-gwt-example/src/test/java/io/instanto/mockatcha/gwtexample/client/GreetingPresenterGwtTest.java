/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwtexample.client;

import static io.instanto.mockatcha.ArgumentMatchers.any;
import static io.instanto.mockatcha.ArgumentMatchers.eq;
import static io.instanto.mockatcha.Mockatcha.doAnswer;
import static io.instanto.mockatcha.Mockatcha.inOrder;
import static io.instanto.mockatcha.Mockatcha.mock;
import static io.instanto.mockatcha.Mockatcha.never;
import static io.instanto.mockatcha.Mockatcha.verify;

import com.google.gwt.user.client.rpc.AsyncCallback;
import io.instanto.mockatcha.ArgumentCaptor;
import io.instanto.mockatcha.InOrder;
import io.instanto.mockatcha.gwt.StrictGwtTestCase;

/** Answers the server's callback, at once or later, under a strict session for each test. */
public class GreetingPresenterGwtTest extends StrictGwtTestCase {

  private GreetingServiceAsync service;
  private GreetingView view;
  private GreetingPresenter presenter;

  @Override
  public String getModuleName() {
    return "io.instanto.mockatcha.gwtexample.GreetingTest";
  }

  @Override
  protected void gwtSetUp() throws Exception {
    super.gwtSetUp();
    service = mock(GreetingServiceAsync.class);
    view = mock(GreetingView.class);
    presenter = new GreetingPresenter(service, view);
  }

  public void testShowsTheGreetingTheServerSends() {
    doAnswer(
            invocation -> {
              @SuppressWarnings("unchecked")
              AsyncCallback<String> callback = (AsyncCallback<String>) invocation.argument(1);
              callback.onSuccess("Hello, Ada");
              return null;
            })
        .when(service)
        .greet(eq("Ada"), any());

    presenter.greet(" Ada ");

    InOrder inOrder = inOrder(view);
    inOrder.verify(view).setBusy(true);
    inOrder.verify(view).setBusy(false);
    inOrder.verify(view).showGreeting("Hello, Ada");
  }

  public void testStaysBusyUntilTheServerAnswers() {
    ArgumentCaptor<AsyncCallback<String>> reply = ArgumentCaptor.captor();

    presenter.greet("Ada");

    verify(service).greet(eq("Ada"), reply.capture());
    verify(view).setBusy(true);
    verify(view, never()).setBusy(false);

    reply.getValue().onFailure(new IllegalStateException("the server is down"));

    verify(view).setBusy(false);
    verify(view).showError("Could not greet Ada: the server is down");
  }
}
