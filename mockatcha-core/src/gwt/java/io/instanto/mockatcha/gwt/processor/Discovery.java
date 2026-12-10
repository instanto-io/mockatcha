/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwt.processor;

import com.sun.source.tree.ArrayTypeTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.ImportTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.PrimitiveTypeTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;

/**
 * Finds the classes a compilation names at calls that need generated code under GWT.
 *
 * <p>It reads the same calls as the TeaVM plugin: {@code Mockatcha.mock} and {@code spy}, the
 * argument matchers that test a value's type, and the BDD property matchers. A class is named
 * when a class literal is written at the call, or written at a call to a helper that hands one of
 * its parameters on, where the helper is static, private or final (or belongs to a final class),
 * so that every call to it is known.
 *
 * <p>The processor runs before javac attributes method bodies, so names are resolved from the
 * source: enclosing types, imports, the compilation unit's package and {@code java.lang}.
 */
final class Discovery {

  /** What generated code a named class needs. */
  enum Kind {
    /** A mock or spy factory. */
    MOCK,
    /** An {@code instanceof} test. */
    TYPE,
    /** A property reader. */
    READER
  }

  /** The classes one compilation names, by kind. */
  static final class Found {
    final Map<String, TypeElement> mocks = new LinkedHashMap<>();
    final Map<String, TypeMirror> typeChecks = new LinkedHashMap<>();
    final Map<String, TypeElement> readers = new LinkedHashMap<>();
  }

  private static final Map<String, Map<String, Kind>> BUILT_IN =
      Map.of(
          "io.instanto.mockatcha.Mockatcha",
          Map.of("mock", Kind.MOCK, "spy", Kind.MOCK),
          "io.instanto.mockatcha.ArgumentMatchers",
          Map.of("any", Kind.TYPE, "nullable", Kind.TYPE),
          "io.instanto.mockatcha.bdd.BddMatchers",
          Map.of("instanceOf", Kind.TYPE),
          "io.instanto.mockatcha.bdd.ObjectMatchers",
          Map.of("objectContaining", Kind.READER, "propertiesOf", Kind.READER));

  /**
   * Expectation methods whose receiver is an expression rather than a type, so they are known by
   * name alone. A class literal handed to one gets a type check.
   */
  private static final Set<String> TYPE_TESTING_EXPECTATIONS = Set.of("toBeInstanceOf", "toThrow");

  private final Trees trees;
  private final Elements elements;
  private final Types types;

  /** For each helper read so far, the parameters it hands on and what they become. */
  private final Map<ExecutableElement, Map<Integer, EnumSet<Kind>>> forwards = new HashMap<>();

  private boolean changed;
  private Found found;

  Discovery(Trees trees, Elements elements, Types types) {
    this.trees = trees;
    this.elements = elements;
    this.types = types;
  }

  /** Reads every type in a round and returns what it names. */
  Found discover(Collection<TypeElement> roots) {
    List<Unit> units = new ArrayList<>();
    for (TypeElement root : roots) {
      collect(root, units);
    }
    // Helpers that hand a class on are found first, repeating until no new one appears, so a
    // literal passed through several of them is still recognised. Only then is anything recorded
    // or reported.
    do {
      changed = false;
      for (Unit unit : units) {
        unit.scan(this);
      }
    } while (changed);
    found = new Found();
    for (Unit unit : units) {
      unit.scan(this);
    }
    return found;
  }

  private void collect(TypeElement type, List<Unit> units) {
    TreePath typePath = trees.getPath(type);
    if (typePath == null) {
      return;
    }
    CompilationUnitTree compilationUnit = typePath.getCompilationUnit();
    List<TypeElement> enclosing = enclosingTypes(type);
    for (Element member : type.getEnclosedElements()) {
      if (member instanceof TypeElement nested) {
        collect(nested, units);
      } else if (member instanceof ExecutableElement executable) {
        MethodTree tree = trees.getTree(executable);
        if (tree != null && tree.getBody() != null) {
          units.add(new Unit(compilationUnit, enclosing, executable, tree.getBody()));
        }
      }
    }
    ClassTree classTree = (ClassTree) typePath.getLeaf();
    for (Tree member : classTree.getMembers()) {
      if (member instanceof VariableTree variable && variable.getInitializer() != null) {
        units.add(new Unit(compilationUnit, enclosing, null, variable.getInitializer()));
      } else if (member instanceof BlockTree block) {
        units.add(new Unit(compilationUnit, enclosing, null, block));
      }
    }
  }

  private static List<TypeElement> enclosingTypes(TypeElement type) {
    List<TypeElement> chain = new ArrayList<>();
    Element current = type;
    while (current instanceof TypeElement typeElement) {
      chain.add(typeElement);
      current = current.getEnclosingElement();
    }
    return chain;
  }

  /** One method body, field initializer or initializer block, with what names resolve against. */
  private record Unit(
      CompilationUnitTree compilationUnit,
      List<TypeElement> enclosing,
      ExecutableElement method,
      Tree body) {

    void scan(Discovery discovery) {
      new TreeScanner<Void, Void>() {
        @Override
        public Void visitMethodInvocation(MethodInvocationTree call, Void unused) {
          discovery.handle(call, Unit.this);
          return super.visitMethodInvocation(call, unused);
        }
      }.scan(body, null);
    }
  }

  private void handle(MethodInvocationTree call, Unit unit) {
    ExpressionTree select = call.getMethodSelect();
    List<ExecutableElement> candidates;
    if (select instanceof IdentifierTree identifier) {
      candidates = unqualified(identifier.getName().toString(), unit);
    } else if (select instanceof MemberSelectTree member) {
      String name = member.getIdentifier().toString();
      TypeElement owner = resolveType(member.getExpression(), unit);
      if (owner == null) {
        if (TYPE_TESTING_EXPECTATIONS.contains(name) && !call.getArguments().isEmpty()) {
          TypeMirror literal = classLiteral(call.getArguments().get(0), unit);
          if (literal != null) {
            record(Kind.TYPE, literal);
          }
        }
        return;
      }
      candidates = methodsNamed(owner, name);
    } else {
      return;
    }
    List<? extends ExpressionTree> arguments = call.getArguments();
    for (ExecutableElement candidate : candidates) {
      if (!acceptsArgumentCount(candidate, arguments.size())) {
        continue;
      }
      handedOn(candidate)
          .forEach(
              (index, kinds) -> {
                if (index < arguments.size()) {
                  handleArgument(arguments.get(index), kinds, candidate, unit);
                }
              });
    }
  }

  private static boolean acceptsArgumentCount(ExecutableElement method, int count) {
    int parameters = method.getParameters().size();
    return count == parameters || (method.isVarArgs() && count >= parameters - 1);
  }

  /** The parameters of a method that become generated code, and what each becomes. */
  private Map<Integer, EnumSet<Kind>> handedOn(ExecutableElement method) {
    TypeElement owner = (TypeElement) method.getEnclosingElement();
    Map<String, Kind> builtIn = BUILT_IN.get(owner.getQualifiedName().toString());
    if (builtIn != null) {
      Kind kind = builtIn.get(method.getSimpleName().toString());
      if (kind == null) {
        return Map.of();
      }
      Map<Integer, EnumSet<Kind>> handed = new HashMap<>();
      List<? extends VariableElement> parameters = method.getParameters();
      for (int index = 0; index < parameters.size(); index++) {
        if (Placement.isClassType(parameters.get(index).asType())) {
          handed.put(index, EnumSet.of(kind));
        }
      }
      return handed;
    }
    return forwards.getOrDefault(method, Map.of());
  }

  private void handleArgument(
      ExpressionTree argument, Set<Kind> kinds, ExecutableElement target, Unit unit) {
    ExpressionTree expression = argument;
    while (expression instanceof ParenthesizedTree parenthesized) {
      expression = parenthesized.getExpression();
    }
    TypeMirror literal = classLiteral(expression, unit);
    if (literal != null) {
      for (Kind kind : kinds) {
        record(kind, literal);
      }
      return;
    }
    if (expression instanceof IdentifierTree identifier && unit.method() != null) {
      int parameter = classParameterNamed(unit.method(), identifier.getName().toString());
      if (parameter >= 0 && mapsBackToCallers(unit.method())) {
        Map<Integer, EnumSet<Kind>> handed =
            forwards.computeIfAbsent(unit.method(), ignored -> new HashMap<>());
        EnumSet<Kind> known = handed.computeIfAbsent(parameter, ignored -> EnumSet.noneOf(Kind.class));
        if (known.addAll(kinds)) {
          changed = true;
        }
        return;
      }
    }
    report(expression, kinds, target, unit);
  }

  private static int classParameterNamed(ExecutableElement method, String name) {
    List<? extends VariableElement> parameters = method.getParameters();
    for (int index = 0; index < parameters.size(); index++) {
      VariableElement parameter = parameters.get(index);
      if (parameter.getSimpleName().contentEquals(name)
          && Placement.isClassType(parameter.asType())) {
        return index;
      }
    }
    return -1;
  }

  /** Whether every call to a method names it, so the processor can see its callers' arguments. */
  private static boolean mapsBackToCallers(ExecutableElement method) {
    Set<Modifier> modifiers = method.getModifiers();
    return method.getKind() == ElementKind.METHOD
        && (modifiers.contains(Modifier.STATIC)
            || modifiers.contains(Modifier.PRIVATE)
            || modifiers.contains(Modifier.FINAL)
            || method.getEnclosingElement().getModifiers().contains(Modifier.FINAL));
  }

  private void report(ExpressionTree argument, Set<Kind> kinds, ExecutableElement target, Unit unit) {
    if (found == null) {
      return;
    }
    // A type test on a class needs no generated code under GWT, so an argument that is not a
    // literal is only wrong for mocks and property readers.
    String what;
    if (kinds.contains(Kind.MOCK)) {
      what = "creates a mock";
    } else if (kinds.contains(Kind.READER)) {
      what = "reads properties";
    } else {
      return;
    }
    String name = target.getEnclosingElement().getSimpleName() + "." + target.getSimpleName();
    trees.printMessage(
        Diagnostic.Kind.ERROR,
        name
            + " "
            + what
            + " under GWT, so the class it is given must be a class literal, or a parameter of a"
            + " static, private or final method whose callers pass one",
        argument,
        unit.compilationUnit());
  }

  private void record(Kind kind, TypeMirror type) {
    if (found == null) {
      return;
    }
    switch (kind) {
      case MOCK:
        if (type.getKind() == TypeKind.DECLARED) {
          TypeElement element = (TypeElement) types.asElement(type);
          found.mocks.putIfAbsent(element.getQualifiedName().toString(), element);
        }
        break;
      case TYPE:
        if (type.getKind() == TypeKind.DECLARED || type.getKind() == TypeKind.ARRAY) {
          found.typeChecks.putIfAbsent(type.toString(), type);
        }
        break;
      case READER:
        if (type.getKind() == TypeKind.DECLARED) {
          TypeElement element = (TypeElement) types.asElement(type);
          found.readers.putIfAbsent(element.getQualifiedName().toString(), element);
        }
        break;
    }
  }

  /** The methods an unqualified call could reach: the enclosing types', then static imports. */
  private List<ExecutableElement> unqualified(String name, Unit unit) {
    for (TypeElement type : unit.enclosing()) {
      List<ExecutableElement> methods = methodsNamed(type, name);
      if (!methods.isEmpty()) {
        return methods;
      }
    }
    List<ExecutableElement> single = new ArrayList<>();
    List<ExecutableElement> onDemand = new ArrayList<>();
    for (ImportTree importTree : unit.compilationUnit().getImports()) {
      if (!importTree.isStatic()
          || !(importTree.getQualifiedIdentifier() instanceof MemberSelectTree imported)) {
        continue;
      }
      String member = imported.getIdentifier().toString();
      if (!member.equals(name) && !member.equals("*")) {
        continue;
      }
      TypeElement owner = elements.getTypeElement(imported.getExpression().toString());
      if (owner == null) {
        continue;
      }
      for (ExecutableElement method : methodsNamed(owner, name)) {
        if (method.getModifiers().contains(Modifier.STATIC)) {
          (member.equals("*") ? onDemand : single).add(method);
        }
      }
    }
    return single.isEmpty() ? onDemand : single;
  }

  private List<ExecutableElement> methodsNamed(TypeElement type, String name) {
    List<ExecutableElement> methods = new ArrayList<>();
    for (ExecutableElement method : ElementFilter.methodsIn(elements.getAllMembers(type))) {
      if (method.getSimpleName().contentEquals(name)) {
        methods.add(method);
      }
    }
    return methods;
  }

  /** The type a class literal names, or null when the expression is not one. */
  private TypeMirror classLiteral(ExpressionTree expression, Unit unit) {
    if (!(expression instanceof MemberSelectTree member)
        || !member.getIdentifier().contentEquals("class")) {
      return null;
    }
    return typeOf(member.getExpression(), unit);
  }

  private TypeMirror typeOf(Tree tree, Unit unit) {
    if (tree instanceof PrimitiveTypeTree primitive) {
      TypeKind kind = primitive.getPrimitiveTypeKind();
      return kind.isPrimitive() ? types.getPrimitiveType(kind) : null;
    }
    if (tree instanceof ArrayTypeTree array) {
      TypeMirror component = typeOf(array.getType(), unit);
      return component == null ? null : types.getArrayType(component);
    }
    if (tree instanceof ExpressionTree expression) {
      TypeElement element = resolveType(expression, unit);
      return element == null ? null : types.erasure(element.asType());
    }
    return null;
  }

  /** Resolves a type name as javac would in the compilation unit, or returns null. */
  private TypeElement resolveType(ExpressionTree name, Unit unit) {
    if (name instanceof IdentifierTree identifier) {
      return resolveSimpleName(identifier.getName().toString(), unit);
    }
    if (name instanceof MemberSelectTree member) {
      TypeElement outer = resolveType(member.getExpression(), unit);
      if (outer != null) {
        return memberType(outer, member.getIdentifier().toString());
      }
      return elements.getTypeElement(member.toString());
    }
    return null;
  }

  private TypeElement resolveSimpleName(String name, Unit unit) {
    for (TypeElement type : unit.enclosing()) {
      if (type.getSimpleName().contentEquals(name)) {
        return type;
      }
      TypeElement member = memberType(type, name);
      if (member != null) {
        return member;
      }
    }
    List<String> onDemand = new ArrayList<>();
    for (ImportTree importTree : unit.compilationUnit().getImports()) {
      if (importTree.isStatic()
          || !(importTree.getQualifiedIdentifier() instanceof MemberSelectTree imported)) {
        continue;
      }
      String member = imported.getIdentifier().toString();
      if (member.equals(name)) {
        TypeElement single = elements.getTypeElement(imported.toString());
        if (single != null) {
          return single;
        }
      } else if (member.equals("*")) {
        onDemand.add(imported.getExpression().toString());
      }
    }
    ExpressionTree packageName = unit.compilationUnit().getPackageName();
    String samePackage = packageName == null ? name : packageName + "." + name;
    TypeElement inPackage = elements.getTypeElement(samePackage);
    if (inPackage != null) {
      return inPackage;
    }
    for (String prefix : onDemand) {
      TypeElement imported = elements.getTypeElement(prefix + "." + name);
      if (imported != null) {
        return imported;
      }
    }
    return elements.getTypeElement("java.lang." + name);
  }

  private TypeElement memberType(TypeElement type, String name) {
    for (TypeElement member : ElementFilter.typesIn(elements.getAllMembers(type))) {
      if (member.getSimpleName().contentEquals(name)) {
        return member;
      }
    }
    return null;
  }
}
