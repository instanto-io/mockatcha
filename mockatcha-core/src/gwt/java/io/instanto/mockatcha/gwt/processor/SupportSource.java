/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwt.processor;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;

/** Writes type checks and BDD property readers, for platforms whose classes cannot make them. */
final class SupportSource {

  static final String TYPE_CHECK_SUFFIX = "_MockatchaType";
  static final String READER_SUFFIX = "_MockatchaProperties";

  /** The BDD module's interface for generated readers; absent when the BDD module is not used. */
  static final String READER_SUPPORT = "io.instanto.mockatcha.bdd.internal.PropertyReaderSupport";

  private static final String TYPE_CHECK = "io.instanto.mockatcha.internal.TypeCheck";
  private static final String UNKNOWN = "io.instanto.mockatcha.bdd.PropertyMatching.UNKNOWN";
  private static final Set<String> OBJECT_ACCESSORS =
      Set.of("toString", "hashCode", "getClass", "clone");

  private final Elements elements;
  private final Types types;
  private final Placement placement;

  SupportSource(Elements elements, Types types, Placement placement) {
    this.elements = elements;
    this.types = types;
    this.placement = placement;
  }

  /** Writes an {@code instanceof} test for a class, interface or array type, or returns null. */
  GeneratedFile typeCheck(TypeMirror type) {
    TypeMirror erased = types.erasure(type);
    TypeMirror innermost = erased;
    StringBuilder suffix = new StringBuilder();
    while (innermost.getKind() == TypeKind.ARRAY) {
      innermost = ((ArrayType) innermost).getComponentType();
      suffix.append("_Array");
    }
    String packageName;
    String baseName;
    if (innermost.getKind() == TypeKind.DECLARED) {
      TypeElement element = (TypeElement) ((DeclaredType) innermost).asElement();
      packageName = placement.packageFor(element);
      if (!placement.isVisibleFrom(element, packageName)) {
        return null;
      }
      baseName = placement.flatName(element);
    } else if (innermost.getKind().isPrimitive()) {
      packageName = Placement.FOREIGN_ROOT;
      baseName = innermost.toString();
    } else {
      return null;
    }
    String className = baseName + suffix + TYPE_CHECK_SUFFIX;
    String name = erased.toString();
    String source =
        header(packageName, "An instanceof test for {@code " + name + "}")
            + "public final class "
            + className
            + " implements "
            + TYPE_CHECK
            + " {\n\n"
            + "  @Override\n  public Class<?> type() {\n    return "
            + name
            + ".class;\n  }\n\n"
            + "  @Override\n  public boolean isInstance(Object value) {\n    return value instanceof "
            + name
            + ";\n  }\n}\n";
    return new GeneratedFile(packageName, className, source);
  }

  /**
   * Writes a property reader for a type, following the TeaVM build's rules: a property is a
   * visible, non-static, no-argument accessor that returns a value ({@code hours()}, {@code
   * getHours()} or {@code isActive()}), or a visible field, an accessor winning over a field of the
   * same name. Returns null when generated code could not name the type.
   */
  GeneratedFile propertyReader(TypeElement type) {
    String packageName = placement.packageFor(type);
    if (!placement.isVisibleFrom(type, packageName)) {
      return null;
    }
    String className = placement.flatName(type) + READER_SUFFIX;
    String name = type.getQualifiedName().toString();
    String runtimeName = placement.runtimeName(type.asType());
    Map<String, Element> properties = readableProperties(type, packageName);

    String rejection = null;
    if (type.getKind() == ElementKind.INTERFACE || type.getKind() == ElementKind.ANNOTATION_TYPE) {
      rejection =
          "objectContaining needs a class with readable properties, but "
              + runtimeName
              + " is not one";
    } else if (properties.isEmpty()) {
      rejection =
          "objectContaining found no readable property on "
              + runtimeName
              + ". A property is a visible no-argument accessor or field.";
    }

    StringBuilder source =
        new StringBuilder(header(packageName, "Reads the properties of {@code " + name + "}"))
            .append("public final class ")
            .append(className)
            .append(" implements ")
            .append(READER_SUPPORT)
            .append(" {\n\n")
            .append("  @Override\n  public Class<?> type() {\n    return ")
            .append(name)
            .append(".class;\n  }\n\n")
            .append("  @Override\n  public String rejection() {\n    return ")
            .append(rejection == null ? "null" : "\"" + MockSource.escape(rejection) + "\"")
            .append(";\n  }\n\n")
            .append("  @Override\n  public boolean canRead(Object target) {\n    return ")
            .append(rejection == null ? "target instanceof " + name : "false")
            .append(";\n  }\n\n")
            .append("  @Override\n  public String[] names() {\n    return new String[] {");
    if (rejection == null) {
      source.append(String.join(", ", properties.keySet().stream().map(key -> "\"" + key + "\"").toList()));
    }
    source.append("};\n  }\n\n  @Override\n  public Object read(Object target, String property) {\n");
    if (rejection == null) {
      source.append("    ").append(name).append(" mockatchaTarget = (").append(name).append(") target;\n");
      properties.forEach(
          (property, member) ->
              source
                  .append("    if (\"")
                  .append(property)
                  .append("\".equals(property)) {\n      return mockatchaTarget.")
                  .append(member.getSimpleName())
                  .append(member.getKind() == ElementKind.METHOD ? "()" : "")
                  .append(";\n    }\n"));
    }
    source.append("    return ").append(UNKNOWN).append(";\n  }\n}\n");
    return new GeneratedFile(packageName, className, source.toString());
  }

  private Map<String, Element> readableProperties(TypeElement type, String packageName) {
    Map<String, Element> properties = new LinkedHashMap<>();
    for (ExecutableElement method : ElementFilter.methodsIn(elements.getAllMembers(type))) {
      if (!method.getParameters().isEmpty()
          || method.getReturnType().getKind() == TypeKind.VOID
          || !isReadable(method, packageName)
          || OBJECT_ACCESSORS.contains(method.getSimpleName().toString())) {
        continue;
      }
      properties.putIfAbsent(propertyName(method.getSimpleName().toString()), method);
    }
    for (VariableElement field : ElementFilter.fieldsIn(elements.getAllMembers(type))) {
      if (isReadable(field, packageName)) {
        properties.putIfAbsent(field.getSimpleName().toString(), field);
      }
    }
    return properties;
  }

  private boolean isReadable(Element member, String packageName) {
    Set<Modifier> modifiers = member.getModifiers();
    return !modifiers.contains(Modifier.STATIC)
        && (modifiers.contains(Modifier.PUBLIC) || modifiers.contains(Modifier.PROTECTED))
        && placement.isReachableFrom(member, packageName);
  }

  private static String propertyName(String methodName) {
    if (methodName.startsWith("get") && methodName.length() > 3) {
      return decapitalise(methodName.substring(3));
    }
    if (methodName.startsWith("is") && methodName.length() > 2) {
      return decapitalise(methodName.substring(2));
    }
    return methodName;
  }

  private static String decapitalise(String name) {
    return Character.toLowerCase(name.charAt(0)) + name.substring(1);
  }

  private static String header(String packageName, String summary) {
    String packageLine = packageName.isEmpty() ? "" : "package " + packageName + ";\n\n";
    return packageLine
        + "/** "
        + summary
        + ". Written by Mockatcha's annotation processor; do not edit. */\n"
        + "@SuppressWarnings(\"all\")\n";
  }
}
