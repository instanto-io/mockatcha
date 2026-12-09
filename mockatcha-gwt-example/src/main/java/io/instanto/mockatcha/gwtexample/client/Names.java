/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwtexample.client;

/** Tidies a name as a person typed it. Plain Java, so it is tested on the JVM. */
public final class Names {

  private Names() {}

  /** The name with its words joined by single spaces, or null when nothing was typed. */
  public static String clean(String typed) {
    if (typed == null) {
      return null;
    }
    String cleaned = typed.trim().replaceAll("\\s+", " ");
    return cleaned.isEmpty() ? null : cleaned;
  }
}
