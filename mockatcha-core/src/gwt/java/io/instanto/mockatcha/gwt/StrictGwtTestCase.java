/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwt;

import com.google.gwt.junit.client.GWTTestCase;
import io.instanto.mockatcha.Mockatcha;
import io.instanto.mockatcha.MockatchaSession;

/**
 * A GWT test case with Mockatcha's strict, isolated per-test lifecycle: the GWT counterpart of
 * {@code StrictTest} and {@code MockatchaRule}, which are JUnit 4 and cannot run under GWT.
 *
 * <p>Each test runs in a strict {@link MockatchaSession}. A call that narrowly misses its stub
 * fails, and when the test ends, an unused stub or matcher fails it and its mocks are released. A
 * subclass that overrides {@link #gwtSetUp()} or {@link #gwtTearDown()} calls the super method.
 */
public abstract class StrictGwtTestCase extends GWTTestCase {

  private MockatchaSession session;

  @Override
  protected void gwtSetUp() throws Exception {
    super.gwtSetUp();
    session = Mockatcha.session(true);
  }

  @Override
  protected void gwtTearDown() throws Exception {
    try {
      if (session != null) {
        session.close();
      }
    } finally {
      session = null;
      super.gwtTearDown();
    }
  }
}
