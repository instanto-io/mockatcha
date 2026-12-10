/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwtexample.client;

/** What the presenter shows. GreetingPanel draws it with GWT widgets. */
public interface GreetingView {

  /** Says whether a greeting is on its way. */
  void setBusy(boolean busy);

  void showGreeting(String greeting);

  void showError(String message);
}
