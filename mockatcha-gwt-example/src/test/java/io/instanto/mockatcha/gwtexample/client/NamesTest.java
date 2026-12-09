/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwtexample.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** An ordinary JUnit test: it does not extend GWTTestCase, so it runs on the JVM. */
public class NamesTest {

  @Test
  public void joinsTheWordsOfANameWithSingleSpaces() {
    assertEquals("Ada Lovelace", Names.clean("  Ada   Lovelace "));
  }

  @Test
  public void findsNoNameInBlankInput() {
    assertNull(Names.clean("   "));
    assertNull(Names.clean(null));
  }
}
