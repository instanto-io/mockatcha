/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwtexample.client;

import com.google.gwt.user.client.ui.Composite;
import com.google.gwt.user.client.ui.FlowPanel;
import com.google.gwt.user.client.ui.Label;

/** Shows the greeting, or an error, with GWT widgets. */
public class GreetingPanel extends Composite implements GreetingView {

  private final Label greeting = new Label();
  private final Label error = new Label();

  public GreetingPanel() {
    FlowPanel panel = new FlowPanel();
    greeting.getElement().setAttribute("role", "status");
    error.getElement().setAttribute("role", "alert");
    error.setVisible(false);
    panel.add(greeting);
    panel.add(error);
    initWidget(panel);
    setBusy(false);
  }

  @Override
  public void setBusy(boolean busy) {
    getElement().setAttribute("aria-busy", String.valueOf(busy));
  }

  @Override
  public void showGreeting(String text) {
    error.setVisible(false);
    greeting.setText(text);
  }

  @Override
  public void showError(String message) {
    error.setText(message);
    error.setVisible(true);
  }

  /** The greeting as the page shows it. */
  public String greetingText() {
    return greeting.getText();
  }

  /** The error as the page shows it, or null when none is shown. */
  public String errorText() {
    return error.isVisible() ? error.getText() : null;
  }
}
