/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwttests;

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.tools.Diagnostic;

/**
 * Writes a GWT test case for each JUnit 4 test class, so the other modules' suites run under GWT
 * unchanged.
 *
 * <p>GWT runs JUnit 3 tests: a {@code GWTTestCase} whose {@code test} methods it compiles to
 * JavaScript. For a class {@code FooTest} this writes {@code FooTest_Gwt}, with one {@code test}
 * method per {@code @Test} method. Each makes a new {@code FooTest}, runs its {@code @Before}
 * methods (superclass first), the test, and its {@code @After} methods (subclass first), as JUnit 4
 * does.
 */
public final class GwtTestCaseProcessor extends AbstractProcessor {

  /** The GWT module every written test case compiles in. */
  static final String MODULE = "io.instanto.mockatcha.MockatchaGwtTests";

  private static final String TEST = "org.junit.Test";
  private static final String BEFORE = "org.junit.Before";
  private static final String AFTER = "org.junit.After";

  @Override
  public Set<String> getSupportedAnnotationTypes() {
    return Set.of(TEST);
  }

  @Override
  public SourceVersion getSupportedSourceVersion() {
    return SourceVersion.latestSupported();
  }

  @Override
  public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment round) {
    TypeElement test = processingEnv.getElementUtils().getTypeElement(TEST);
    if (test == null) {
      return false;
    }
    Set<TypeElement> classes = new LinkedHashSet<>();
    for (Element method : round.getElementsAnnotatedWith(test)) {
      TypeElement owner = (TypeElement) method.getEnclosingElement();
      if (!owner.getModifiers().contains(Modifier.ABSTRACT)) {
        classes.add(owner);
      }
    }
    for (TypeElement testClass : classes) {
      write(testClass);
    }
    return false;
  }

  private void write(TypeElement testClass) {
    String packageName =
        processingEnv.getElementUtils().getPackageOf(testClass).getQualifiedName().toString();
    String name = testClass.getSimpleName() + "_Gwt";
    String original = testClass.getQualifiedName().toString();
    List<ExecutableElement> befores = new ArrayList<>();
    List<ExecutableElement> afters = new ArrayList<>();
    collectLifecycle(testClass, befores, afters);

    StringBuilder source =
        new StringBuilder("package ")
            .append(packageName)
            .append(";\n\n/** Runs {@link ")
            .append(original)
            .append("} under GWT. Written by GwtTestCaseProcessor. */\n")
            .append("public class ")
            .append(name)
            .append(" extends com.google.gwt.junit.client.GWTTestCase {\n\n")
            .append("  @Override\n  public String getModuleName() {\n    return \"")
            .append(MODULE)
            .append("\";\n  }\n");
    for (ExecutableElement method : ElementFilter.methodsIn(testClass.getEnclosedElements())) {
      if (!isAnnotated(method, TEST)) {
        continue;
      }
      String methodName = method.getSimpleName().toString();
      source
          .append("\n  public void test")
          .append(Character.toUpperCase(methodName.charAt(0)))
          .append(methodName.substring(1))
          .append("() throws Throwable {\n    ")
          .append(original)
          .append(" test = new ")
          .append(original)
          .append("();\n");
      befores.forEach(
          before -> source.append("    test.").append(before.getSimpleName()).append("();\n"));
      source.append("    try {\n      test.").append(methodName).append("();\n    } finally {\n");
      afters.forEach(
          after -> source.append("      test.").append(after.getSimpleName()).append("();\n"));
      source.append("    }\n  }\n");
    }
    source.append("}\n");
    try (Writer out =
        processingEnv
            .getFiler()
            .createSourceFile(packageName + "." + name, testClass)
            .openWriter()) {
      out.write(source.toString());
    } catch (IOException failure) {
      processingEnv
          .getMessager()
          .printMessage(Diagnostic.Kind.ERROR, "Could not write " + name + ": " + failure);
    }
  }

  /**
   * Collects {@code @Before} methods superclass first and {@code @After} methods subclass first.
   */
  private void collectLifecycle(
      TypeElement type, List<ExecutableElement> befores, List<ExecutableElement> afters) {
    List<TypeElement> chain = new ArrayList<>();
    TypeElement current = type;
    while (current != null && !current.getQualifiedName().contentEquals("java.lang.Object")) {
      chain.add(current);
      TypeMirror superclass = current.getSuperclass();
      current =
          superclass.getKind() == TypeKind.DECLARED
              ? (TypeElement) ((DeclaredType) superclass).asElement()
              : null;
    }
    for (int index = chain.size() - 1; index >= 0; index--) {
      for (ExecutableElement method :
          ElementFilter.methodsIn(chain.get(index).getEnclosedElements())) {
        if (isAnnotated(method, BEFORE)) {
          befores.add(method);
        }
      }
    }
    for (TypeElement level : chain) {
      for (ExecutableElement method : ElementFilter.methodsIn(level.getEnclosedElements())) {
        if (isAnnotated(method, AFTER)) {
          afters.add(method);
        }
      }
    }
  }

  private static boolean isAnnotated(Element element, String annotation) {
    return element.getAnnotationMirrors().stream()
        .anyMatch(
            mirror ->
                ((TypeElement) mirror.getAnnotationType().asElement())
                    .getQualifiedName()
                    .contentEquals(annotation));
  }
}
