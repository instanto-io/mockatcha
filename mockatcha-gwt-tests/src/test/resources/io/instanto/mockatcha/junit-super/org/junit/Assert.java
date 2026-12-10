/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package org.junit;

import java.util.Objects;
import org.junit.function.ThrowingRunnable;

/**
 * GWT stand-in for JUnit 4's assertions, so tests written for JUnit 4 compile under GWT unchanged.
 * It covers the assertions Mockatcha's suites use, with JUnit's failure messages.
 */
public class Assert {

  protected Assert() {}

  public static void fail() {
    fail(null);
  }

  public static void fail(String message) {
    throw new AssertionError(message == null ? "" : message);
  }

  public static void assertTrue(boolean condition) {
    assertTrue(null, condition);
  }

  public static void assertTrue(String message, boolean condition) {
    if (!condition) {
      fail(message);
    }
  }

  public static void assertFalse(boolean condition) {
    assertFalse(null, condition);
  }

  public static void assertFalse(String message, boolean condition) {
    assertTrue(message, !condition);
  }

  public static void assertEquals(Object expected, Object actual) {
    assertEquals(null, expected, actual);
  }

  public static void assertEquals(String message, Object expected, Object actual) {
    if (!Objects.equals(expected, actual)) {
      fail(prefix(message) + "expected:<" + expected + "> but was:<" + actual + ">");
    }
  }

  public static void assertEquals(long expected, long actual) {
    assertEquals(null, expected, actual);
  }

  public static void assertEquals(String message, long expected, long actual) {
    if (expected != actual) {
      fail(prefix(message) + "expected:<" + expected + "> but was:<" + actual + ">");
    }
  }

  public static void assertEquals(double expected, double actual, double delta) {
    assertEquals(null, expected, actual, delta);
  }

  public static void assertEquals(String message, double expected, double actual, double delta) {
    if (Double.compare(expected, actual) != 0 && !(Math.abs(expected - actual) <= delta)) {
      fail(prefix(message) + "expected:<" + expected + "> but was:<" + actual + ">");
    }
  }

  public static void assertEquals(float expected, float actual, float delta) {
    assertEquals(null, (double) expected, (double) actual, (double) delta);
  }

  public static void assertNotEquals(Object unexpected, Object actual) {
    assertNotEquals(null, unexpected, actual);
  }

  public static void assertNotEquals(String message, Object unexpected, Object actual) {
    if (Objects.equals(unexpected, actual)) {
      fail(prefix(message) + "Values should be different. Actual: " + actual);
    }
  }

  public static void assertNotEquals(long unexpected, long actual) {
    if (unexpected == actual) {
      fail("Values should be different. Actual: " + actual);
    }
  }

  public static void assertArrayEquals(Object[] expected, Object[] actual) {
    if (!Objects.deepEquals(expected, actual)) {
      fail("arrays differ");
    }
  }

  public static void assertNull(Object object) {
    assertNull(null, object);
  }

  public static void assertNull(String message, Object object) {
    if (object != null) {
      fail(prefix(message) + "expected null, but was:<" + object + ">");
    }
  }

  public static void assertNotNull(Object object) {
    assertNotNull(null, object);
  }

  public static void assertNotNull(String message, Object object) {
    assertTrue(message, object != null);
  }

  public static void assertSame(Object expected, Object actual) {
    assertSame(null, expected, actual);
  }

  public static void assertSame(String message, Object expected, Object actual) {
    if (expected != actual) {
      fail(prefix(message) + "expected same:<" + expected + "> was not:<" + actual + ">");
    }
  }

  public static void assertNotSame(Object unexpected, Object actual) {
    assertNotSame(null, unexpected, actual);
  }

  public static void assertNotSame(String message, Object unexpected, Object actual) {
    if (unexpected == actual) {
      fail(prefix(message) + "expected not same");
    }
  }

  public static <T extends Throwable> T assertThrows(
      Class<T> expectedThrowable, ThrowingRunnable runnable) {
    return assertThrows(null, expectedThrowable, runnable);
  }

  @SuppressWarnings("unchecked")
  public static <T extends Throwable> T assertThrows(
      String message, Class<T> expectedThrowable, ThrowingRunnable runnable) {
    try {
      runnable.run();
    } catch (Throwable actual) {
      // GWT's Class has no isInstance; an exception type is a class, so its superclass chain says.
      for (Class<?> type = actual.getClass(); type != null; type = type.getSuperclass()) {
        if (type == expectedThrowable) {
          return (T) actual;
        }
      }
      AssertionError mismatch =
          new AssertionError(
              prefix(message)
                  + "unexpected exception type thrown; expected:<"
                  + expectedThrowable.getName()
                  + "> but was:<"
                  + actual.getClass().getName()
                  + ">");
      mismatch.initCause(actual);
      throw mismatch;
    }
    throw new AssertionError(
        prefix(message)
            + "expected "
            + expectedThrowable.getName()
            + " to be thrown, but nothing was thrown");
  }

  private static String prefix(String message) {
    return message == null || message.isEmpty() ? "" : message + " ";
  }
}
