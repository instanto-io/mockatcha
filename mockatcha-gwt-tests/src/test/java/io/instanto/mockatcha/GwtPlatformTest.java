/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha;

import static io.instanto.mockatcha.AdditionalMatchers.find;
import static io.instanto.mockatcha.AdditionalMatchers.gt;
import static io.instanto.mockatcha.ArgumentMatchers.any;
import static io.instanto.mockatcha.Mockatcha.mock;
import static io.instanto.mockatcha.Mockatcha.verify;
import static io.instanto.mockatcha.Mockatcha.when;

import io.instanto.mockatcha.gwt.StrictGwtTestCase;
import java.util.List;

/** What the shared suites do not reach: GWT's own Platform and StrictGwtTestCase. */
public class GwtPlatformTest extends StrictGwtTestCase {

  interface Repository<T> {
    T find(String id);

    void save(T item);
  }

  @Override
  public String getModuleName() {
    return "io.instanto.mockatcha.MockatchaGwtTests";
  }

  @SuppressWarnings("unchecked")
  public void testMocksAGenericInterface() {
    Repository<String> names = mock(Repository.class);
    when(names.find("1")).thenReturn("Ada");

    assertEquals("Ada", names.find("1"));
    verify(names).find("1");
  }

  @SuppressWarnings("unchecked")
  public void testMocksAnInterfaceFromTheJdk() {
    List<String> list = mock(List.class);
    when(list.size()).thenReturn(3);

    assertEquals(3, list.size());
    assertEquals("Mockatcha mock of java.util.List", list.toString());
  }

  @SuppressWarnings("unchecked")
  public void testMatchesAValueByAnInterfaceItImplements() {
    Repository<Object> store = mock(Repository.class);
    store.save((Runnable) () -> {});
    store.save("not a task");

    verify(store).save(any(Runnable.class));
    verify(store).save(any(String.class));
  }

  @SuppressWarnings("unchecked")
  public void testFindsARegularExpressionWithGwtsRegExp() {
    Repository<String> orders = mock(Repository.class);
    orders.find("order-42");

    verify(orders).find(find("-[0-9]+$"));
  }

  @SuppressWarnings("unchecked")
  public void testComparesWithABoundOfTheSameClass() {
    Repository<String> names = mock(Repository.class);
    names.find("b");

    verify(names).find(gt("a"));
  }
}
