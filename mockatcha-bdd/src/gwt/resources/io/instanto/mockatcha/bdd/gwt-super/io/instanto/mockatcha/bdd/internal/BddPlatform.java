/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.bdd.internal;

import io.instanto.mockatcha.bdd.PropertyMatching;
import io.instanto.mockatcha.bdd.PropertyReader;
import io.instanto.mockatcha.internal.GeneratedSupport;
import io.instanto.mockatcha.internal.Platform;
import java.util.HashMap;
import java.util.Map;

/**
 * GWT's replacement for the shared {@code BddPlatform}: property readers come from those
 * Mockatcha's annotation processor wrote.
 */
public final class BddPlatform {

  private static Map<Class<?>, PropertyReaderSupport> readers;

  private BddPlatform() {}

  public static <T> T objectContaining(Class<T> type, String property, Object expected) {
    PropertyMatching.matchOne(readerOf(type), property, expected);
    return null;
  }

  public static <T> T objectContaining(Class<T> type, Map<String, Object> properties) {
    PropertyMatching.matchAll(readerOf(type), properties);
    return null;
  }

  public static <T> PropertyReader<T> propertiesOf(Class<T> type) {
    return readerOf(type);
  }

  @SuppressWarnings("unchecked")
  private static <T> PropertyReader<T> readerOf(Class<T> type) {
    if (readers == null) {
      readers = new HashMap<>();
      for (GeneratedSupport support : Platform.generated()) {
        if (support instanceof PropertyReaderSupport reader) {
          readers.put(reader.type(), reader);
        }
      }
    }
    PropertyReaderSupport reader = readers.get(type);
    if (reader == null) {
      throw new IllegalStateException(
          "GWT has no property reader for "
              + type.getName()
              + ". Mockatcha's annotation processor writes one for each class literal it reads at"
              + " an objectContaining() or propertiesOf() call: write the literal at the call.");
    }
    if (reader.rejection() != null) {
      PropertyMatching.refuseType(reader.rejection());
    }
    return (PropertyReader<T>) (PropertyReader<?>) reader;
  }
}
