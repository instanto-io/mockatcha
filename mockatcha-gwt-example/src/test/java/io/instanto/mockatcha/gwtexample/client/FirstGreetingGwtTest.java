/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwtexample.client;

import static io.instanto.mockatcha.Mockatcha.mock;
import static io.instanto.mockatcha.Mockatcha.verify;
import static io.instanto.mockatcha.Mockatcha.verifyNoInteractions;

import com.google.gwt.junit.client.GWTTestCase;
import io.instanto.mockatcha.Mockatcha;

/** A first GWT test: it extends GWTTestCase, so GWT compiles it and runs it in the browser. */
public class FirstGreetingGwtTest extends GWTTestCase {

  @Override
  public String getModuleName() {
    return "io.instanto.mockatcha.gwtexample.GreetingTest";
  }

  public void testAsksForANameInsteadOfCallingTheServer() {
    GreetingServiceAsync service = mock(GreetingServiceAsync.class);
    GreetingView view = mock(GreetingView.class);

    new GreetingPresenter(service, view).greet("   ");

    verify(view).showError("Enter a name");
    verifyNoInteractions(service);
  }

  @Override
  protected void gwtTearDown() {
    Mockatcha.releaseMocks();
  }
}
