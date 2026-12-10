/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwt.processor;

import com.sun.source.util.Trees;
import java.io.IOException;
import java.io.Writer;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;
import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.FilerException;
import javax.annotation.processing.ProcessingEnvironment;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.ElementFilter;
import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;

/**
 * Writes the code GWT needs to run Mockatcha: a mock factory for each class a test mocks or spies
 * on, an {@code instanceof} test for each type a matcher tests for, and a property reader for each
 * class a BDD property matcher reads.
 *
 * <p>The JVM makes mocks while a test runs and TeaVM makes them while it compiles a test. GWT can
 * do neither, so this processor writes them while javac compiles the test, and GWT finds them
 * through {@code Mockatcha.gwt.xml}. It is not registered as a service, so javac runs it only when a
 * build names it:
 *
 * <pre>{@code
 * <annotationProcessors>
 *   <annotationProcessor>io.instanto.mockatcha.gwt.processor.MockatchaProcessor</annotationProcessor>
 * </annotationProcessors>
 * }</pre>
 *
 * <p>It reads method bodies through javac's tree API, so it needs javac.
 */
public final class MockatchaProcessor extends AbstractProcessor {

  private final Set<String> written = new HashSet<>();
  private final Set<String> warnedJdkTypes = new HashSet<>();
  private Trees trees;
  private Placement placement;

  @Override
  public Set<String> getSupportedAnnotationTypes() {
    return Set.of("*");
  }

  @Override
  public SourceVersion getSupportedSourceVersion() {
    return SourceVersion.latestSupported();
  }

  @Override
  public synchronized void init(ProcessingEnvironment environment) {
    super.init(environment);
    try {
      trees = Trees.instance(environment);
    } catch (IllegalArgumentException notJavac) {
      environment
          .getMessager()
          .printMessage(
              Diagnostic.Kind.WARNING,
              "Mockatcha's annotation processor reads method bodies through javac's tree API,"
                  + " which this compiler does not offer, so it generates nothing");
    }
    placement = new Placement(environment.getElementUtils(), environment.getTypeUtils());
  }

  @Override
  public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment round) {
    if (trees == null) {
      return false;
    }
    Set<TypeElement> roots = ElementFilter.typesIn(round.getRootElements());
    if (roots.isEmpty()) {
      return false;
    }
    Discovery.Found found =
        new Discovery(trees, processingEnv.getElementUtils(), processingEnv.getTypeUtils())
            .discover(roots);
    MockSource mocks =
        new MockSource(processingEnv.getElementUtils(), processingEnv.getTypeUtils(), placement);
    SupportSource support =
        new SupportSource(processingEnv.getElementUtils(), processingEnv.getTypeUtils(), placement);

    found.mocks.values().forEach(this::warnAboutNewerJdk);
    found.mocks.values().forEach(type -> write(type, mocks::write));
    found.typeChecks.values().forEach(type -> write(null, ignored -> support.typeCheck(type)));
    if (processingEnv.getElementUtils().getTypeElement(SupportSource.READER_SUPPORT) != null) {
      found.readers.values().forEach(type -> write(type, support::propertyReader));
    }
    return false;
  }

  private void write(TypeElement type, Function<TypeElement, GeneratedFile> writer) {
    GeneratedFile file = writer.apply(type);
    if (file == null || !written.add(file.qualifiedName())) {
      return;
    }
    Element[] origins = type == null ? new Element[0] : new Element[] {type};
    try {
      JavaFileObject output =
          processingEnv.getFiler().createSourceFile(file.qualifiedName(), origins);
      try (Writer out = output.openWriter()) {
        out.write(file.source());
      }
    } catch (FilerException alreadyWritten) {
      // Another round or processor wrote it already; the first one stands.
    } catch (IOException failure) {
      processingEnv
          .getMessager()
          .printMessage(
              Diagnostic.Kind.ERROR,
              "Mockatcha could not write " + file.qualifiedName() + ": " + failure.getMessage());
    }
  }

  /**
   * Warns when a JDK type is mocked against a newer JDK than GWT emulates. javac shows the
   * processor the JDK it compiles against, so the mock would override methods (such as List's
   * getFirst) that GWT's emulation does not have.
   */
  private void warnAboutNewerJdk(TypeElement type) {
    String name = type.getQualifiedName().toString();
    if (name.startsWith("java.")
        && processingEnv.getSourceVersion().compareTo(SourceVersion.RELEASE_17) > 0
        && warnedJdkTypes.add(name)) {
      processingEnv
          .getMessager()
          .printMessage(
              Diagnostic.Kind.WARNING,
              "Mockatcha mocks "
                  + name
                  + " for GWT from Java "
                  + processingEnv.getSourceVersion().name().substring("RELEASE_".length())
                  + "'s JDK, which has methods GWT does not emulate. Compile code for GWT with"
                  + " --release 17.");
    }
  }
}
