/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwtexample.client;

import com.google.gwt.user.client.rpc.AsyncCallback;

/** Greets the name typed: asks the server, and shows its answer or why there is none. */
public class GreetingPresenter {

  private final GreetingServiceAsync service;
  private final GreetingView view;

  public GreetingPresenter(GreetingServiceAsync service, GreetingView view) {
    this.service = service;
    this.view = view;
  }

  public void greet(String typed) {
    String name = Names.clean(typed);
    if (name == null) {
      view.showError("Enter a name");
      return;
    }
    view.setBusy(true);
    service.greet(
        name,
        new AsyncCallback<String>() {
          @Override
          public void onSuccess(String greeting) {
            view.setBusy(false);
            view.showGreeting(greeting);
          }

          @Override
          public void onFailure(Throwable caught) {
            view.setBusy(false);
            view.showError("Could not greet " + name + ": " + caught.getMessage());
          }
        });
  }
}
