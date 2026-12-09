/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwt.processor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.NestingKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.IntersectionType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;

/**
 * Writes the factory that makes mocks and spies of one type, for platforms that cannot make them
 * at run time.
 *
 * <p>The mock it writes behaves as the subclass the TeaVM build generates. Each method records the
 * call through {@code MockRuntime.dispatchSpy}, hands an unstubbed call on a spy to its delegate,
 * and otherwise returns the arranged answer. While a mocked class's constructor runs, before the
 * mock's own fields are set, a method keeps its real behaviour.
 */
final class MockSource {

  static final String SUFFIX = "_MockatchaMock";

  private static final String RUNTIME = "io.instanto.mockatcha.internal.MockRuntime";
  private static final String STATE = "io.instanto.mockatcha.internal.MockState";
  private static final String FACTORY = "io.instanto.mockatcha.internal.MockFactory";

  /** Answered by the mock itself or never overridden, as in the TeaVM build. */
  private static final Set<String> OBJECT_METHODS =
      Set.of(
          "equals(java.lang.Object)",
          "hashCode()",
          "toString()",
          "clone()",
          "finalize()",
          "getClass()",
          "notify()",
          "notifyAll()",
          "wait()",
          "wait(long)",
          "wait(long,int)");

  private final Elements elements;
  private final Types types;
  private final Placement placement;

  MockSource(Elements elements, Types types, Placement placement) {
    this.elements = elements;
    this.types = types;
    this.placement = placement;
  }

  /**
   * Writes the factory for a type, or returns null when generated code could not name the type,
   * in which case the platform reports that no mock of it exists.
   */
  GeneratedFile write(TypeElement type) {
    String packageName = placement.packageFor(type);
    if (!placement.isVisibleFrom(type, packageName)) {
      return null;
    }
    String className = placement.flatName(type) + SUFFIX;
    String mocked = type.getQualifiedName().toString();
    List<Method> methods = new ArrayList<>();
    String rejection = rejectionReason(type, packageName, methods);

    StringBuilder source = new StringBuilder();
    if (!packageName.isEmpty()) {
      source.append("package ").append(packageName).append(";\n\n");
    }
    source
        .append("/** Mocks and spies of {@code ")
        .append(mocked)
        .append("}. Written by Mockatcha's annotation processor; do not edit. */\n")
        .append("@SuppressWarnings(\"all\")\n")
        .append("public final class ")
        .append(className)
        .append(" implements ")
        .append(FACTORY)
        .append(" {\n\n")
        .append("  @Override\n  public Class<?> mockedType() {\n    return ")
        .append(mocked)
        .append(".class;\n  }\n\n")
        .append("  @Override\n  public Object create(")
        .append(STATE)
        .append(" state, Object delegate) {\n");
    if (rejection != null) {
      source
          .append("    ")
          .append(RUNTIME)
          .append(".refuseMock(\"Mockatcha cannot mock this type: ")
          .append(escape(rejection))
          .append("\");\n    return null;\n  }\n}\n");
      return new GeneratedFile(packageName, className, source.toString());
    }

    List<? extends TypeMirror> constructorFailures = constructorFailures(type);
    String construct = "new Mock(state, (" + mocked + ") delegate)";
    if (constructorFailures.isEmpty()) {
      source.append("    return ").append(construct).append(";\n");
    } else {
      source
          .append("    try {\n      return ")
          .append(construct)
          .append(";\n    } catch (java.lang.Exception mockatchaFailure) {\n      return ")
          .append(RUNTIME)
          .append(".<Object, RuntimeException>sneakyThrow(mockatchaFailure);\n    }\n");
    }
    source.append("  }\n\n");
    writeMock(source, type, packageName, methods, constructorFailures);
    source.append("}\n");
    return new GeneratedFile(packageName, className, source.toString());
  }

  private void writeMock(
      StringBuilder source,
      TypeElement type,
      String packageName,
      List<Method> methods,
      List<? extends TypeMirror> constructorFailures) {
    boolean isInterface = type.getKind() == ElementKind.INTERFACE;
    String typeParameters = typeParameters(type.getTypeParameters());
    String self = selfType(type);
    source
        .append("  static final class Mock")
        .append(typeParameters)
        .append(isInterface ? " implements " : " extends ")
        .append(self)
        .append(" {\n\n")
        .append("    private final ")
        .append(STATE)
        .append(" mockatchaState;\n")
        .append("    private final ")
        .append(self)
        .append(" mockatchaDelegate;\n\n")
        .append("    Mock(")
        .append(STATE)
        .append(" state, ")
        .append(self)
        .append(" delegate)")
        .append(throwsClause(constructorFailures))
        .append(" {\n      this.mockatchaState = state;\n      this.mockatchaDelegate = delegate;\n")
        .append("    }\n");
    for (Method method : methods) {
      writeMethod(source, method, isInterface, packageName);
    }
    writeObjectMethods(source, type);
    source.append("  }\n");
  }

  private void writeMethod(
      StringBuilder source, Method method, boolean isInterface, String packageName) {
    ExecutableElement element = method.element;
    ExecutableType signature = method.signature;
    String name = element.getSimpleName().toString();
    TypeMirror returnType = signature.getReturnType();
    boolean returnsVoid = returnType.getKind() == TypeKind.VOID;
    List<String> parameters = new ArrayList<>();
    StringJoiner declared = new StringJoiner(", ");
    List<? extends TypeMirror> parameterTypes = signature.getParameterTypes();
    for (int index = 0; index < parameterTypes.size(); index++) {
      String parameter = "p" + index;
      parameters.add(parameter);
      TypeMirror parameterType = parameterTypes.get(index);
      if (element.isVarArgs() && index == parameterTypes.size() - 1) {
        declared.add(((ArrayType) parameterType).getComponentType() + "... " + parameter);
      } else {
        declared.add(parameterType + " " + parameter);
      }
    }
    String arguments = String.join(", ", parameters);
    String identity = identity(element);

    source
        .append("\n    @Override\n    public ")
        .append(methodTypeParameters(signature.getTypeVariables()))
        .append(returnType)
        .append(' ')
        .append(name)
        .append('(')
        .append(declared)
        .append(')')
        .append(throwsClause(method.thrown))
        .append(" {\n");
    if (!isInterface) {
      // The superclass constructor runs before this class's fields are set; a method it calls
      // keeps its real behaviour, and an abstract one answers an empty value.
      source.append("      if (mockatchaState == null) {\n");
      if (method.hasSuperImplementation) {
        String superCall = "super." + name + "(" + arguments + ")";
        source.append(
            returnsVoid
                ? "        " + superCall + ";\n        return;\n"
                : "        return " + superCall + ";\n");
      } else {
        source.append(returnsVoid ? "        return;\n" : "        return " + emptyValue(returnType) + ";\n");
      }
      source.append("      }\n");
    }
    source
        .append("      Object[] mockatchaArguments = ")
        .append(parameters.isEmpty() ? RUNTIME + ".NO_ARGUMENTS" : "new Object[] {" + arguments + "}")
        .append(";\n      Object mockatchaResult = ")
        .append(RUNTIME)
        .append(".dispatchSpy(mockatchaState, \"")
        .append(identity)
        .append("\", mockatchaArguments);\n      if (")
        .append(RUNTIME)
        .append(".callsReal(mockatchaState, \"")
        .append(identity)
        .append("\", mockatchaArguments, mockatchaResult, mockatchaDelegate)) {\n");
    if (placement.isReachableFrom(element, packageName)
        || element.getModifiers().contains(Modifier.PUBLIC)) {
      String realCall = "mockatchaDelegate." + name + "(" + arguments + ")";
      source.append(
          returnsVoid
              ? "        " + realCall + ";\n        return;\n"
              : "        return " + realCall + ";\n");
    } else {
      source
          .append("        throw new UnsupportedOperationException(\"A GWT spy cannot call ")
          .append(escape(name))
          .append(" on its delegate, because the method is protected in another package\");\n");
    }
    source.append("      }\n");
    if (!returnsVoid) {
      source.append("      return ").append(answer(returnType)).append(";\n");
    }
    source.append("    }\n");
  }

  private void writeObjectMethods(StringBuilder source, TypeElement type) {
    Set<String> finalMethods = new java.util.HashSet<>();
    for (ExecutableElement method : ElementFilter.methodsIn(elements.getAllMembers(type))) {
      if (method.getModifiers().contains(Modifier.FINAL)) {
        finalMethods.add(signatureKey(method, (ExecutableType) method.asType()));
      }
    }
    if (!finalMethods.contains("equals(java.lang.Object)")) {
      source
          .append("\n    @Override\n    public boolean equals(Object other) {\n      return ")
          .append(RUNTIME)
          .append(".sameInstance(this, other);\n    }\n");
    }
    if (!finalMethods.contains("hashCode()")) {
      source
          .append("\n    @Override\n    public int hashCode() {\n      return ")
          .append(RUNTIME)
          .append(".identityHashCode(this);\n    }\n");
    }
    if (!finalMethods.contains("toString()")) {
      source
          .append("\n    @Override\n    public String toString() {\n      return ")
          .append(RUNTIME)
          .append(".describe(mockatchaState);\n    }\n");
    }
  }

  /**
   * Explains why a type cannot be mocked, in the TeaVM build's words, or returns null and fills
   * {@code methods} with what the mock overrides.
   */
  private String rejectionReason(TypeElement type, String packageName, List<Method> methods) {
    String name = placement.runtimeName(type.asType());
    switch (type.getKind()) {
      case ANNOTATION_TYPE:
        return name + " is an annotation type";
      case ENUM:
        return name + " is an enum";
      case RECORD:
        return name + " is a record, and records are final";
      default:
        break;
    }
    Set<Modifier> modifiers = type.getModifiers();
    if (modifiers.contains(Modifier.SEALED)) {
      return name + " is sealed, so only the types it permits may extend it";
    }
    if (type.getKind() == ElementKind.CLASS) {
      if (modifiers.contains(Modifier.FINAL)) {
        return name + " is final and cannot be subclassed";
      }
      ExecutableElement constructor = noArgumentConstructor(type);
      boolean inner =
          type.getNestingKind() == NestingKind.MEMBER && !modifiers.contains(Modifier.STATIC);
      if (constructor == null || inner) {
        return name
            + " has no no-argument constructor, and Mockatcha cannot allocate an object without"
            + " running one";
      }
      if (constructor.getModifiers().contains(Modifier.PRIVATE)) {
        return name + " has a private no-argument constructor";
      }
      if (!placement.isReachableFrom(constructor, packageName)
          && !constructor.getModifiers().contains(Modifier.PROTECTED)) {
        return name + " has a no-argument constructor that generated code cannot reach";
      }
    }
    for (Method method : overridableMethods(type, packageName)) {
      if (method == null) {
        return name + " has an abstract method that generated code cannot reach";
      }
      methods.add(method);
    }
    return null;
  }

  private static ExecutableElement noArgumentConstructor(TypeElement type) {
    for (ExecutableElement constructor : ElementFilter.constructorsIn(type.getEnclosedElements())) {
      if (constructor.getParameters().isEmpty()) {
        return constructor;
      }
    }
    return null;
  }

  private List<? extends TypeMirror> constructorFailures(TypeElement type) {
    if (type.getKind() != ElementKind.CLASS) {
      return List.of();
    }
    ExecutableElement constructor = noArgumentConstructor(type);
    return constructor == null ? List.of() : checked(constructor.getThrownTypes());
  }

  private List<TypeMirror> checked(List<? extends TypeMirror> thrown) {
    TypeMirror runtime = elements.getTypeElement("java.lang.RuntimeException").asType();
    TypeMirror error = elements.getTypeElement("java.lang.Error").asType();
    List<TypeMirror> checked = new ArrayList<>();
    for (TypeMirror type : thrown) {
      if (!types.isSubtype(type, runtime) && !types.isSubtype(type, error)) {
        checked.add(type);
      }
    }
    return checked;
  }

  /** One method the mock overrides, with its signature as a member of the mocked type. */
  private static final class Method {
    final ExecutableElement element;
    final ExecutableType signature;
    final List<TypeMirror> thrown;
    final boolean hasSuperImplementation;

    Method(
        ExecutableElement element,
        ExecutableType signature,
        List<TypeMirror> thrown,
        boolean hasSuperImplementation) {
      this.element = element;
      this.signature = signature;
      this.thrown = thrown;
      this.hasSuperImplementation = hasSuperImplementation;
    }
  }

  /**
   * The instance methods a mock overrides: every non-final, non-private one generated code can
   * reach. A null entry is an abstract method it cannot reach, which makes the type unmockable.
   */
  private List<Method> overridableMethods(TypeElement type, String packageName) {
    DeclaredType self = (DeclaredType) type.asType();
    Map<String, List<ExecutableElement>> bySignature = new LinkedHashMap<>();
    for (ExecutableElement method : ElementFilter.methodsIn(elements.getAllMembers(type))) {
      if (method.getModifiers().contains(Modifier.STATIC)) {
        continue;
      }
      ExecutableType signature = (ExecutableType) types.asMemberOf(self, method);
      bySignature.computeIfAbsent(signatureKey(method, signature), key -> new ArrayList<>()).add(method);
    }
    List<Method> methods = new ArrayList<>();
    for (Map.Entry<String, List<ExecutableElement>> entry : bySignature.entrySet()) {
      if (OBJECT_METHODS.contains(entry.getKey())) {
        continue;
      }
      List<ExecutableElement> group = entry.getValue();
      if (group.stream().anyMatch(method -> method.getModifiers().contains(Modifier.FINAL))
          || group.stream().anyMatch(method -> method.getModifiers().contains(Modifier.PRIVATE))) {
        continue;
      }
      ExecutableElement chosen = mostSpecific(self, group);
      boolean reachable =
          chosen.getModifiers().contains(Modifier.PUBLIC)
              || chosen.getModifiers().contains(Modifier.PROTECTED)
              || placement.packageOf(chosen).equals(packageName);
      if (!reachable) {
        if (chosen.getModifiers().contains(Modifier.ABSTRACT)) {
          methods.add(null);
        }
        continue;
      }
      ExecutableType signature = (ExecutableType) types.asMemberOf(self, chosen);
      methods.add(
          new Method(
              chosen,
              signature,
              allowedFailures(self, chosen, group),
              hasSuperImplementation(type, chosen)));
    }
    return methods;
  }

  private String signatureKey(ExecutableElement method, ExecutableType signature) {
    StringJoiner parameters = new StringJoiner(",", method.getSimpleName() + "(", ")");
    for (TypeMirror parameter : signature.getParameterTypes()) {
      parameters.add(types.erasure(parameter).toString());
    }
    return parameters.toString();
  }

  /** The member whose return type every other member's return type accepts. */
  private ExecutableElement mostSpecific(DeclaredType self, List<ExecutableElement> group) {
    if (group.size() == 1) {
      return group.get(0);
    }
    for (ExecutableElement candidate : group) {
      TypeMirror returns = ((ExecutableType) types.asMemberOf(self, candidate)).getReturnType();
      boolean narrowest = true;
      for (ExecutableElement other : group) {
        TypeMirror otherReturns = ((ExecutableType) types.asMemberOf(self, other)).getReturnType();
        if (!types.isAssignable(types.erasure(returns), types.erasure(otherReturns))) {
          narrowest = false;
          break;
        }
      }
      if (narrowest) {
        return candidate;
      }
    }
    return group.get(0);
  }

  /** The checked exceptions an override may declare: those every overridden method allows. */
  private List<TypeMirror> allowedFailures(
      DeclaredType self, ExecutableElement chosen, List<ExecutableElement> group) {
    List<TypeMirror> allowed = new ArrayList<>();
    for (TypeMirror failure : ((ExecutableType) types.asMemberOf(self, chosen)).getThrownTypes()) {
      boolean everywhere = true;
      for (ExecutableElement other : group) {
        boolean covered = false;
        for (TypeMirror otherFailure :
            ((ExecutableType) types.asMemberOf(self, other)).getThrownTypes()) {
          if (types.isSubtype(failure, otherFailure)) {
            covered = true;
            break;
          }
        }
        if (!covered && !checked(List.of(failure)).isEmpty()) {
          everywhere = false;
          break;
        }
      }
      if (everywhere) {
        allowed.add(failure);
      }
    }
    return allowed;
  }

  /**
   * Whether {@code super.m(...)} reaches an implementation: the nearest class declaring the method
   * implements it, or no class declares it and an interface supplies a default.
   */
  private boolean hasSuperImplementation(TypeElement type, ExecutableElement method) {
    if (type.getKind() == ElementKind.INTERFACE) {
      return false;
    }
    TypeElement current = type;
    while (current != null) {
      for (ExecutableElement declared : ElementFilter.methodsIn(current.getEnclosedElements())) {
        if (declared.getSimpleName().equals(method.getSimpleName())
            && (declared.equals(method) || elements.overrides(method, declared, type)
                || elements.overrides(declared, method, type))) {
          return !declared.getModifiers().contains(Modifier.ABSTRACT);
        }
      }
      TypeMirror superclass = current.getSuperclass();
      current =
          superclass.getKind() == TypeKind.DECLARED
              ? (TypeElement) ((DeclaredType) superclass).asElement()
              : null;
    }
    return method.isDefault();
  }

  /** The runtime's name for a method, such as {@code total(java.lang.String,int)}. */
  private String identity(ExecutableElement method) {
    StringJoiner identity = new StringJoiner(",", method.getSimpleName() + "(", ")");
    method.getParameters().forEach(parameter -> identity.add(placement.runtimeName(parameter.asType())));
    return identity.toString();
  }

  private String answer(TypeMirror returnType) {
    switch (returnType.getKind()) {
      case BOOLEAN:
        return RUNTIME + ".toBoolean(mockatchaResult)";
      case BYTE:
        return RUNTIME + ".toByte(mockatchaResult)";
      case SHORT:
        return RUNTIME + ".toShort(mockatchaResult)";
      case CHAR:
        return RUNTIME + ".toChar(mockatchaResult)";
      case INT:
        return RUNTIME + ".toInt(mockatchaResult)";
      case LONG:
        return RUNTIME + ".toLong(mockatchaResult)";
      case FLOAT:
        return RUNTIME + ".toFloat(mockatchaResult)";
      case DOUBLE:
        return RUNTIME + ".toDouble(mockatchaResult)";
      default:
        return "(" + returnType + ") " + RUNTIME + ".toObject(mockatchaResult)";
    }
  }

  private static String emptyValue(TypeMirror type) {
    switch (type.getKind()) {
      case BOOLEAN:
        return "false";
      case BYTE:
        return "(byte) 0";
      case SHORT:
        return "(short) 0";
      case CHAR:
        return "'\\0'";
      case INT:
        return "0";
      case LONG:
        return "0L";
      case FLOAT:
        return "0F";
      case DOUBLE:
        return "0D";
      default:
        return "null";
    }
  }

  private static String selfType(TypeElement type) {
    StringBuilder self = new StringBuilder(type.getQualifiedName());
    List<? extends TypeParameterElement> parameters = type.getTypeParameters();
    if (!parameters.isEmpty()) {
      StringJoiner arguments = new StringJoiner(", ", "<", ">");
      parameters.forEach(parameter -> arguments.add(parameter.getSimpleName()));
      self.append(arguments);
    }
    return self.toString();
  }

  private static String typeParameters(List<? extends TypeParameterElement> parameters) {
    if (parameters.isEmpty()) {
      return "";
    }
    StringJoiner declared = new StringJoiner(", ", "<", ">");
    for (TypeParameterElement parameter : parameters) {
      declared.add(parameter.getSimpleName() + bounds(parameter.getBounds()));
    }
    return declared.toString();
  }

  private static String methodTypeParameters(List<? extends TypeVariable> variables) {
    if (variables.isEmpty()) {
      return "";
    }
    StringJoiner declared = new StringJoiner(", ", "<", "> ");
    for (TypeVariable variable : variables) {
      TypeMirror upper = variable.getUpperBound();
      List<? extends TypeMirror> bounds =
          upper.getKind() == TypeKind.INTERSECTION
              ? ((IntersectionType) upper).getBounds()
              : List.of(upper);
      declared.add(variable.asElement().getSimpleName() + bounds(bounds));
    }
    return declared.toString();
  }

  private static String bounds(List<? extends TypeMirror> bounds) {
    if (bounds.isEmpty()
        || (bounds.size() == 1 && bounds.get(0).toString().equals("java.lang.Object"))) {
      return "";
    }
    StringJoiner joined = new StringJoiner(" & ", " extends ", "");
    bounds.forEach(bound -> joined.add(bound.toString()));
    return joined.toString();
  }

  private static String throwsClause(List<? extends TypeMirror> thrown) {
    if (thrown.isEmpty()) {
      return "";
    }
    StringJoiner clause = new StringJoiner(", ", " throws ", "");
    thrown.forEach(type -> clause.add(type.toString()));
    return clause.toString();
  }

  static String escape(String text) {
    return text.replace("\\", "\\\\").replace("\"", "\\\"");
  }
}
