/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.internal;

/** Makes the mocks and spies of one type, for a platform that cannot make them at run time. */
public interface MockFactory extends GeneratedSupport {

  /** The class or interface this factory mocks. */
  Class<?> mockedType();

  /**
   * Makes a mock, or a spy when {@code delegate} is not null.
   *
   * <p>A type that cannot be mocked fails here through {@link MockRuntime#refuseMock(String)}.
   */
  Object create(MockState state, Object delegate);
}
