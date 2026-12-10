/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.internal;

/** An {@code instanceof} test for one type, for a platform whose {@code Class} cannot make one. */
public interface TypeCheck extends GeneratedSupport {

  /** The type this check tests for. */
  Class<?> type();

  /** Whether {@code value} is a non-null instance of {@link #type()}. */
  boolean isInstance(Object value);
}
