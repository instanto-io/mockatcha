/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.internal;

import com.google.gwt.core.client.GWT;
import com.google.gwt.regexp.shared.RegExp;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * GWT's replacement for the shared {@code Platform}: mocks come from the factories Mockatcha's
 * annotation processor wrote, found through {@link GeneratedIndex}.
 */
public final class Platform {

  private static GeneratedSupport[] generated;
  private static Map<Class<?>, MockFactory> factories;
  private static Map<Class<?>, TypeCheck> typeChecks;

  private Platform() {}

  /** Every class Mockatcha's annotation processor wrote for this program. */
  public static GeneratedSupport[] generated() {
    if (generated == null) {
      GeneratedIndex index = GWT.create(GeneratedIndex.class);
      generated = index.all();
      factories = new HashMap<>();
      typeChecks = new HashMap<>();
      for (GeneratedSupport support : generated) {
        if (support instanceof MockFactory factory) {
          factories.put(factory.mockedType(), factory);
        }
        if (support instanceof TypeCheck check) {
          typeChecks.put(check.type(), check);
        }
      }
    }
    return generated;
  }

  public static <T> T mock(Class<T> type) {
    return create(type, null, null, false);
  }

  public static <T> T mock(Class<T> type, String name) {
    return create(type, null, name, false);
  }

  public static <T> T spy(Class<T> type, T delegate) {
    return create(type, delegate, null, true);
  }

  public static <T> T spy(Class<T> type, T delegate, String name) {
    return create(type, delegate, name, true);
  }

  @SuppressWarnings("unchecked")
  private static <T> T create(Class<T> type, T delegate, String name, boolean spy) {
    generated();
    MockFactory factory = factories.get(type);
    if (factory == null) {
      throw new IllegalStateException(
          "GWT has no "
              + (spy ? "spy" : "mock")
              + " of "
              + type.getName()
              + ". Mockatcha's annotation processor writes one for each class literal it reads at a"
              + " mock() or spy() call: write the literal at the call, and name"
              + " io.instanto.mockatcha.gwt.processor.MockatchaProcessor in the build's"
              + " annotationProcessors.");
    }
    if (spy) {
      MockRuntime.requireDelegate(delegate);
    }
    String kind = (spy ? "Mockatcha spy of " : "Mockatcha mock of ") + type.getName();
    String description = name == null ? kind : MockRuntime.requireMockName(name, kind);
    MockState state = MockRuntime.createState(description);
    Object mock = factory.create(state, delegate);
    MockRuntime.register(mock, state);
    return (T) mock;
  }

  /**
   * Whether {@code value} is a non-null instance of {@code type}.
   *
   * <p>GWT's {@code Class} has no {@code isInstance}. A class is found on the value's superclass
   * chain; an interface or array needs the type check the processor wrote for its literal.
   */
  public static boolean isInstance(Class<?> type, Object value) {
    if (value == null) {
      return false;
    }
    generated();
    TypeCheck check = typeChecks.get(type);
    if (check != null) {
      return check.isInstance(value);
    }
    if (type.isInterface()) {
      throw new IllegalStateException(
          "GWT cannot test for "
              + type.getName()
              + " without the type check Mockatcha's annotation processor writes for a class"
              + " literal it reads: write "
              + type.getName()
              + ".class at the call");
    }
    if (type.isArray()) {
      return value.getClass() == type;
    }
    for (Class<?> current = value.getClass(); current != null; current = current.getSuperclass()) {
      if (current == type) {
        return true;
      }
    }
    return false;
  }

  /** Whether {@code value} is an instance of {@code example}'s own class. */
  public static boolean isInstanceOfClassOf(Object example, Object value) {
    return isInstance(example.getClass(), value);
  }

  /** Compiles a regular expression now and answers whether it is found anywhere in a text. */
  public static Predicate<CharSequence> finder(String regularExpression) {
    RegExp pattern = RegExp.compile(regularExpression);
    return text -> pattern.test(text.toString());
  }
}
