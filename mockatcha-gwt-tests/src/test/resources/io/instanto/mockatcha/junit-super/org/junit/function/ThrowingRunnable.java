/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package org.junit.function;

/** GWT stand-in for JUnit 4's interface of the same name, for code passed to assertThrows. */
public interface ThrowingRunnable {
  void run() throws Throwable;
}
