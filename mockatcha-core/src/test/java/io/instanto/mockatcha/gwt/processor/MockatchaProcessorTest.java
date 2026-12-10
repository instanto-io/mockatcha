/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwt.processor;

import static io.instanto.mockatcha.Mockatcha.verify;
import static io.instanto.mockatcha.Mockatcha.when;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import io.instanto.mockatcha.Mockatcha;
import io.instanto.mockatcha.internal.MockFactory;
import io.instanto.mockatcha.internal.MockRuntime;
import io.instanto.mockatcha.internal.MockState;
import io.instanto.mockatcha.internal.TypeCheck;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.After;
import org.junit.Test;

/**
 * Compiles small programs with the processor, then loads what it wrote and uses it on the JVM
 * through Mockatcha's own API, as GWT would.
 */
public class MockatchaProcessorTest {

  @After
  public void releaseMockatchaState() {
    Mockatcha.releaseMocks();
  }

  @Test
  public void writesAMockForAnInterfaceNamedAtAMockCall() throws Exception {
    Compilation compiled =
        compile(
            "demo.Greeter",
            "package demo; public interface Greeter { String hello(String name); int count(); }",
            "demo.GreeterTest",
            "package demo;"
                + " import static io.instanto.mockatcha.Mockatcha.mock;"
                + " class GreeterTest { Greeter greeter = mock(Greeter.class); }");

    compiled.assertNoErrors();
    Object greeter = compiled.mock("demo.Greeter_MockatchaMock", null);
    Method hello = compiled.load("demo.Greeter").getMethod("hello", String.class);

    when(hello.invoke(greeter, "Ada")).thenReturn("Hello Ada");

    assertEquals("Hello Ada", hello.invoke(greeter, "Ada"));
    assertNull(hello.invoke(greeter, "Bob"));
    assertEquals(0, compiled.load("demo.Greeter").getMethod("count").invoke(greeter));
    hello.invoke(verify(greeter), "Ada");
    assertEquals("Mockatcha mock of demo.Greeter", greeter.toString());
  }

  @Test
  public void handsAnUnstubbedCallOnASpyToItsDelegate() throws Exception {
    Compilation compiled =
        compile(
            "demo.Greeter",
            "package demo; public interface Greeter { String hello(String name); }",
            "demo.Polite",
            "package demo; public class Polite implements Greeter {"
                + " public String hello(String name) { return \"Good day \" + name; } }",
            "demo.SpyTest",
            "package demo; import io.instanto.mockatcha.Mockatcha;"
                + " class SpyTest { Greeter spy = Mockatcha.spy(Greeter.class, new Polite()); }");

    compiled.assertNoErrors();
    Object delegate = compiled.load("demo.Polite").getConstructor().newInstance();
    Object spy = compiled.mock("demo.Greeter_MockatchaMock", delegate);
    Method hello = compiled.load("demo.Greeter").getMethod("hello", String.class);

    when(hello.invoke(spy, "Ada")).thenReturn("Hi Ada");

    assertEquals("Hi Ada", hello.invoke(spy, "Ada"));
    assertEquals("Good day Bob", hello.invoke(spy, "Bob"));
  }

  @Test
  public void followsAClassThroughAStaticHelper() {
    Compilation compiled =
        compile(
            "demo.Clock",
            "package demo; public interface Clock { long now(); }",
            "demo.HelperTest",
            "package demo; import static io.instanto.mockatcha.Mockatcha.mock;"
                + " class HelperTest {"
                + "   private static <T> T named(Class<T> type) { return mock(type); }"
                + "   Clock clock = named(Clock.class);"
                + " }");

    compiled.assertNoErrors();
    assertTrue(compiled.generated().contains("demo.Clock_MockatchaMock"));
  }

  @Test
  public void reportsAClassThatIsNotALiteral() {
    Compilation compiled =
        compile(
            "demo.Clock",
            "package demo; public interface Clock { long now(); }",
            "demo.VariableTest",
            "package demo; import static io.instanto.mockatcha.Mockatcha.mock;"
                + " class VariableTest {"
                + "   Clock make() { Class<Clock> type = Clock.class; return mock(type); }"
                + " }");

    assertEquals(1, compiled.errors().size());
    assertTrue(
        compiled.errors().get(0),
        compiled.errors().get(0).contains("Mockatcha.mock creates a mock under GWT"));
  }

  @Test
  public void reportsAHelperWhoseCallersCannotAllBeKnown() {
    Compilation compiled =
        compile(
            "demo.Clock",
            "package demo; public interface Clock { long now(); }",
            "demo.VirtualHelperTest",
            "package demo; import static io.instanto.mockatcha.Mockatcha.mock;"
                + " class VirtualHelperTest {"
                + "   <T> T named(Class<T> type) { return mock(type); }"
                + " }");

    assertEquals(1, compiled.errors().size());
    assertTrue(compiled.errors().get(0), compiled.errors().get(0).contains("class literal"));
  }

  @Test
  public void refusesAFinalClassWhenTheMockIsMade() throws Exception {
    Compilation compiled =
        compile(
            "demo.Money",
            "package demo; public final class Money { public int cents() { return 1; } }",
            "demo.FinalTest",
            "package demo; import static io.instanto.mockatcha.Mockatcha.mock;"
                + " class FinalTest { Money money = mock(Money.class); }");

    compiled.assertNoErrors();
    UnsupportedOperationException refused =
        assertThrows(
            UnsupportedOperationException.class,
            () -> compiled.mock("demo.Money_MockatchaMock", null));
    assertEquals(
        "Mockatcha cannot mock this type: demo.Money is final and cannot be subclassed",
        refused.getMessage());
  }

  @Test
  public void keepsRealBehaviourWhileAMockedClassIsConstructed() throws Exception {
    Compilation compiled =
        compile(
            "demo.Report",
            "package demo; public abstract class Report<T> {"
                + "  final String title;"
                + "  protected Report() { title = heading() + \"/\" + footer(); }"
                + "  protected String heading() { return \"real\"; }"
                + "  protected abstract String footer();"
                + "  public abstract <R extends Comparable<R>> R best(java.util.List<R> items);"
                + "  public abstract T first(T... items) throws java.io.IOException;"
                + "}",
            "demo.ReportTest",
            "package demo; import static io.instanto.mockatcha.Mockatcha.mock;"
                + " class ReportTest { Report<String> report = mock(Report.class); }");

    compiled.assertNoErrors();
    Object report = compiled.mock("demo.Report_MockatchaMock", null);

    Class<?> type = compiled.load("demo.Report");
    java.lang.reflect.Field title = type.getDeclaredField("title");
    title.setAccessible(true);
    assertEquals("real/null", title.get(report));
    Method heading = type.getDeclaredMethod("heading");
    heading.setAccessible(true);
    assertNull(heading.invoke(report));
  }

  @Test
  public void writesCodeForJdkTypesUnderMockatchasOwnPackage() throws Exception {
    Compilation compiled =
        compile(
            "demo.JdkTest",
            "package demo; import static io.instanto.mockatcha.Mockatcha.mock;"
                + " import static io.instanto.mockatcha.ArgumentMatchers.any;"
                + " class JdkTest {"
                + "   java.util.List<String> names = mock(java.util.List.class);"
                + "   Runnable task = any(Runnable.class);"
                + " }");

    compiled.assertNoErrors();
    assertTrue(
        compiled.generated().toString(),
        compiled
            .generated()
            .contains("io.instanto.mockatcha.generated.java.util.List_MockatchaMock"));
    TypeCheck runnable =
        (TypeCheck)
            compiled
                .load("io.instanto.mockatcha.generated.java.lang.Runnable_MockatchaType")
                .getConstructor()
                .newInstance();
    assertEquals(Runnable.class, runnable.type());
    assertTrue(runnable.isInstance((Runnable) () -> {}));
    assertFalse(runnable.isInstance("not a task"));
  }

  @Test
  public void leavesAProgramWithoutMockatchaCallsAlone() {
    Compilation compiled =
        compile("demo.Plain", "package demo; class Plain { Object value = String.class; }");

    compiled.assertNoErrors();
    assertTrue(compiled.generated().isEmpty());
  }

  private static Compilation compile(String... namesAndSources) {
    try {
      return new Compilation(namesAndSources);
    } catch (IOException failure) {
      throw new IllegalStateException(failure);
    }
  }

  /** One javac run with the processor, written to a temporary directory. */
  private static final class Compilation {
    private final Path root;
    private final List<Diagnostic<? extends JavaFileObject>> diagnostics;
    private final URLClassLoader loader;

    Compilation(String... namesAndSources) throws IOException {
      root = Files.createTempDirectory("mockatcha-processor");
      Path sources = Files.createDirectories(root.resolve("sources"));
      Path classes = Files.createDirectories(root.resolve("classes"));
      List<JavaFileObject> units = new ArrayList<>();
      for (int index = 0; index < namesAndSources.length; index += 2) {
        units.add(source(namesAndSources[index], namesAndSources[index + 1]));
      }
      JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
      DiagnosticCollector<JavaFileObject> collector = new DiagnosticCollector<>();
      try (StandardJavaFileManager files =
          compiler.getStandardFileManager(collector, Locale.ROOT, null)) {
        String classPath =
            Path.of(Mockatcha.class.getProtectionDomain().getCodeSource().getLocation().getPath())
                .toString();
        JavaCompiler.CompilationTask task =
            compiler.getTask(
                null,
                files,
                collector,
                List.of(
                    "-classpath", classPath, "-s", sources.toString(), "-d", classes.toString()),
                null,
                units);
        task.setProcessors(List.of(new MockatchaProcessor()));
        task.call();
      }
      diagnostics = collector.getDiagnostics();
      loader =
          new URLClassLoader(
              new URL[] {classes.toUri().toURL()}, MockatchaProcessorTest.class.getClassLoader());
    }

    private static JavaFileObject source(String name, String text) {
      URI uri = URI.create("string:///" + name.replace('.', '/') + ".java");
      return new SimpleJavaFileObject(uri, JavaFileObject.Kind.SOURCE) {
        @Override
        public CharSequence getCharContent(boolean ignoreEncodingErrors) {
          return text;
        }
      };
    }

    List<String> errors() {
      return diagnostics.stream()
          .filter(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR)
          .map(diagnostic -> diagnostic.getMessage(Locale.ROOT))
          .collect(Collectors.toList());
    }

    void assertNoErrors() {
      assertEquals(List.of(), errors());
    }

    /** The qualified names of the classes the processor wrote. */
    List<String> generated() {
      Path sources = root.resolve("sources");
      try (Stream<Path> files = Files.walk(sources)) {
        return files
            .filter(file -> file.toString().endsWith(".java"))
            .map(file -> sources.relativize(file).toString())
            .map(file -> file.substring(0, file.length() - ".java".length()))
            .map(file -> file.replace(File.separatorChar, '.'))
            .sorted()
            .collect(Collectors.toList());
      } catch (IOException failure) {
        throw new IllegalStateException(failure);
      }
    }

    Class<?> load(String name) throws ClassNotFoundException {
      return loader.loadClass(name);
    }

    /** Makes a mock through a generated factory, as GWT's Platform does. */
    Object mock(String factory, Object delegate) throws Exception {
      MockFactory mocks = (MockFactory) load(factory).getConstructor().newInstance();
      MockState state =
          MockRuntime.createState("Mockatcha mock of " + mocks.mockedType().getName());
      Object mock = mocks.create(state, delegate);
      MockRuntime.register(mock, state);
      return mock;
    }
  }
}
