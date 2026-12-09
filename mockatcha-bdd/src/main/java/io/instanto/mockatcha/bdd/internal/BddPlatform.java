/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.bdd.internal;

import io.instanto.mockatcha.bdd.PropertyReader;
import io.instanto.mockatcha.bdd.jvm.JvmObjectMatchers;
import io.instanto.mockatcha.bdd.teavm.TeaVmObjectMatchers;
import java.util.Map;
import org.teavm.interop.PlatformMarker;

/**
 * Everything in the BDD module's shared code that works differently on each platform.
 *
 * <p>The rest of the module calls this class rather than branching itself, so a platform that
 * cannot compile one of these bodies replaces this one class and nothing else. Type checks and
 * regular expressions come from core's {@code Platform}.
 */
@SuppressWarnings("java:S2583") // onTeaVm() is substituted by TeaVM compiler at AOT time
public final class BddPlatform {

  private BddPlatform() {}

  @PlatformMarker
  private static boolean onTeaVm() {
    return false;
  }

  /** Matches an object of this type whose named property equals a value. */
  public static <T> T objectContaining(Class<T> type, String property, Object expected) {
    if (onTeaVm()) {
      return TeaVmObjectMatchers.objectContaining(type, property, expected);
    }
    return JvmObjectMatchers.objectContaining(type, property, expected);
  }

  /** Matches an object of this type whose named properties all equal their values. */
  public static <T> T objectContaining(Class<T> type, Map<String, Object> properties) {
    if (onTeaVm()) {
      return TeaVmObjectMatchers.objectContaining(type, properties);
    }
    return JvmObjectMatchers.objectContaining(type, properties);
  }

  /** Builds a reader for a type's properties. */
  public static <T> PropertyReader<T> propertiesOf(Class<T> type) {
    if (onTeaVm()) {
      return TeaVmObjectMatchers.propertiesOf(type);
    }
    return JvmObjectMatchers.propertiesOf(type);
  }
}
