/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwt.processor;

import java.util.ArrayDeque;
import java.util.Deque;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;

/**
 * Where generated code for a type goes, what it is called, and what it may reach from there.
 *
 * <p>Generated code sits in the package of the type it serves, so it can reach that package's
 * types and members, and so it is on the same GWT source path as the type. Types in the JDK's own
 * packages, which javac will not let a program add to, are served from a package under {@value
 * #FOREIGN_ROOT}, which the Mockatcha GWT module puts on its source path.
 */
final class Placement {

  /** The package under which code for the JDK's own types is generated. */
  static final String FOREIGN_ROOT = "io.instanto.mockatcha.generated";

  private final Elements elements;
  private final Types types;

  Placement(Elements elements, Types types) {
    this.elements = elements;
    this.types = types;
  }

  /** The package generated code for {@code type} is written to. */
  String packageFor(TypeElement type) {
    String own = packageOf(type);
    if (own.isEmpty()) {
      return FOREIGN_ROOT;
    }
    if (isForeign(own)) {
      return FOREIGN_ROOT + "." + own;
    }
    return own;
  }

  /** The package an element is declared in. */
  String packageOf(Element element) {
    return elements.getPackageOf(element).getQualifiedName().toString();
  }

  private static boolean isForeign(String packageName) {
    return packageName.equals("java")
        || packageName.startsWith("java.")
        || packageName.equals("javax")
        || packageName.startsWith("javax.")
        || packageName.startsWith("jdk.");
  }

  /** A type's simple names from the outermost enclosing type inwards, joined with underscores. */
  String flatName(TypeElement type) {
    Deque<String> names = new ArrayDeque<>();
    Element current = type;
    while (current instanceof TypeElement typeElement) {
      names.addFirst(typeElement.getSimpleName().toString());
      current = current.getEnclosingElement();
    }
    return String.join("_", names);
  }

  /** The name {@code Class.getName()} gives a type at run time, such as {@code a.Outer$Inner}. */
  String runtimeName(TypeMirror type) {
    TypeMirror erased = types.erasure(type);
    switch (erased.getKind()) {
      case ARRAY:
        return "[" + descriptor(((ArrayType) erased).getComponentType());
      case DECLARED:
        return elements.getBinaryName((TypeElement) ((DeclaredType) erased).asElement()).toString();
      default:
        return erased.toString();
    }
  }

  private String descriptor(TypeMirror type) {
    TypeMirror erased = types.erasure(type);
    switch (erased.getKind()) {
      case BOOLEAN:
        return "Z";
      case BYTE:
        return "B";
      case SHORT:
        return "S";
      case CHAR:
        return "C";
      case INT:
        return "I";
      case LONG:
        return "J";
      case FLOAT:
        return "F";
      case DOUBLE:
        return "D";
      case ARRAY:
        return "[" + descriptor(((ArrayType) erased).getComponentType());
      default:
        return "L" + runtimeName(erased) + ";";
    }
  }

  /** Whether code in {@code packageName} may name {@code type}. */
  boolean isVisibleFrom(TypeElement type, String packageName) {
    Element current = type;
    while (current instanceof TypeElement typeElement) {
      Visibility visibility = Visibility.of(typeElement);
      if (visibility.isPrivate()) {
        return false;
      }
      if (!visibility.isPublic() && !packageOf(typeElement).equals(packageName)) {
        return false;
      }
      current = current.getEnclosingElement();
    }
    return true;
  }

  /** Whether code in {@code packageName} may call or read {@code member} on its declaring type. */
  boolean isReachableFrom(Element member, String packageName) {
    Visibility visibility = Visibility.of(member);
    if (visibility.isPublic()) {
      return true;
    }
    if (visibility.isPrivate()) {
      return false;
    }
    // Protected and package-private members are reachable from their own package only, as the
    // generated code does not extend the type that declares them.
    return packageOf(member).equals(packageName);
  }

  /** Whether a type mirror is {@code java.lang.Class}, with or without type arguments. */
  static boolean isClassType(TypeMirror type) {
    if (type.getKind() != TypeKind.DECLARED) {
      return false;
    }
    Element element = ((DeclaredType) type).asElement();
    return element.getKind() == ElementKind.CLASS
        && ((TypeElement) element).getQualifiedName().contentEquals("java.lang.Class");
  }

  /** The visibility modifiers of an element, read once. */
  private record Visibility(boolean isPublic, boolean isPrivate) {
    static Visibility of(Element element) {
      return new Visibility(
          element.getModifiers().contains(Modifier.PUBLIC),
          element.getModifiers().contains(Modifier.PRIVATE));
    }
  }
}
