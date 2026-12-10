/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwt.processor;

/** The source of one generated class. */
record GeneratedFile(String packageName, String className, String source) {

  /** The class's fully qualified name. */
  String qualifiedName() {
    return packageName.isEmpty() ? className : packageName + "." + className;
  }
}
