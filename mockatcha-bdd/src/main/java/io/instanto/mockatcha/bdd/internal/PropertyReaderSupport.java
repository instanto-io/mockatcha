/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.bdd.internal;

import io.instanto.mockatcha.bdd.PropertyReader;
import io.instanto.mockatcha.internal.GeneratedSupport;

/**
 * A property reader Mockatcha's annotation processor wrote for one type, for a platform that cannot
 * read properties reflectively or generate a reader while it compiles.
 */
public interface PropertyReaderSupport extends PropertyReader<Object>, GeneratedSupport {

  /** The type this reader reads. */
  Class<?> type();

  /** Why the type has no readable properties, in the TeaVM build's words, or null. */
  String rejection();
}
