/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.internal;

import io.instanto.mockatcha.jvm.JvmMocks;
import io.instanto.mockatcha.teavm.TeaVmMocks;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.teavm.interop.PlatformMarker;

/**
 * Everything in Mockatcha's shared code that works differently on each platform.
 *
 * <p>The rest of the shared code calls this class rather than branching itself, so a platform that
 * cannot compile one of these bodies replaces this one class and nothing else.
 */
@SuppressWarnings("java:S2583") // onTeaVm() is substituted by TeaVM compiler at AOT time
public final class Platform {

  private Platform() {}

  // TeaVM replaces this call with true and removes the JVM branches that follow it before it
  // analyses dependencies, so the JVM mock factory never reaches a TeaVM build.
  @PlatformMarker
  private static boolean onTeaVm() {
    return false;
  }

  /** Makes a mock of an interface or an ordinary class. */
  public static <T> T mock(Class<T> type) {
    if (onTeaVm()) {
      return TeaVmMocks.mock(type);
    }
    return JvmMocks.mock(type);
  }

  /** Makes a mock whose name is used in diagnostics. */
  public static <T> T mock(Class<T> type, String name) {
    if (onTeaVm()) {
      return TeaVmMocks.mock(type, name);
    }
    return JvmMocks.mock(type, name);
  }

  /** Makes a spy that hands unstubbed calls to {@code delegate}. */
  public static <T> T spy(Class<T> type, T delegate) {
    if (onTeaVm()) {
      return TeaVmMocks.spy(type, delegate);
    }
    return JvmMocks.spy(type, delegate);
  }

  /** Makes a named spy whose name is used in diagnostics. */
  public static <T> T spy(Class<T> type, T delegate, String name) {
    if (onTeaVm()) {
      return TeaVmMocks.spy(type, delegate, name);
    }
    return JvmMocks.spy(type, delegate, name);
  }

  /** Whether {@code value} is a non-null instance of {@code type}. */
  public static boolean isInstance(Class<?> type, Object value) {
    return type.isInstance(value);
  }

  /** Whether {@code value} is an instance of {@code example}'s own class. */
  public static boolean isInstanceOfClassOf(Object example, Object value) {
    return example.getClass().isInstance(value);
  }

  /**
   * Compiles a regular expression now and answers whether it is found anywhere in a text.
   *
   * <p>An invalid expression fails here, when a matcher or expectation is built, not when it is
   * first used.
   */
  public static Predicate<CharSequence> finder(String regularExpression) {
    Pattern pattern = Pattern.compile(regularExpression);
    return text -> pattern.matcher(text).find();
  }
}
