# Testing with GWT

Mockatcha runs in GWT tests with the same API as on a JVM and through TeaVM.
`mock`, `spy`, `when`, `verify`, the argument matchers, sessions and the BDD
module call the same runtime in all three. Mockatcha needs GWT 2.13 or later.

As with TeaVM, the point is to test GWT code in the browser it ships to, with
what it depends on replaced by mocks. GWT compiles the test, the code under test
and Mockatcha to JavaScript, and the test runs in a real browser. The JVM only
compiles the test, serves the page and collects the results, as TeaVM's JUnit
runner does.

GWT, like TeaVM, compiles the whole program ahead of time and has no
reflection, so each mock must exist as source before GWT compiles the test.
Mockatcha's annotation processor writes it. It reads the test code while javac
compiles it and writes a class for each type named in a `mock` or `spy` call.

## One jar for every runtime

There is no GWT edition to add. The `mockatcha-core` and `mockatcha-bdd` jars
that JVM and TeaVM tests use also carry what GWT needs:

| Runtime | Uses from the jar |
| --- | --- |
| JVM | The compiled classes. Mocks are made when the test runs. |
| TeaVM | The compiled classes. TeaVM's plugin makes the mocks during compilation. |
| GWT | The Java sources, the GWT modules, GWT's replacements for a few classes, and the annotation processor that writes the mocks. |

GWT itself is not a dependency of either jar, so a JVM or TeaVM build pulls in
nothing for GWT. The processor is in the jar but does not register itself, so
it runs only in a build that names it.

## Add the dependencies

Add Mockatcha and GWT to the test classpath:

```xml
<dependency>
  <groupId>io.instanto</groupId>
  <artifactId>mockatcha-core</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <scope>test</scope>
</dependency>

<dependency>
  <groupId>org.gwtproject</groupId>
  <artifactId>gwt-user</artifactId>
  <version>2.13.1</version>
  <scope>test</scope>
</dependency>

<dependency>
  <groupId>org.gwtproject</groupId>
  <artifactId>gwt-dev</artifactId>
  <version>2.13.1</version>
  <scope>test</scope>
</dependency>
```

Add `mockatcha-bdd` as well for the BDD helpers, and Selenium's drivers to run
the tests in a real browser:

```xml
<dependency>
  <groupId>org.seleniumhq.selenium</groupId>
  <artifactId>selenium-chrome-driver</artifactId>
  <version>4.54.0</version>
  <scope>test</scope>
</dependency>

<dependency>
  <groupId>org.seleniumhq.selenium</groupId>
  <artifactId>selenium-firefox-driver</artifactId>
  <version>4.54.0</version>
  <scope>test</scope>
</dependency>
```

The [GWT example](../mockatcha-gwt-example/README.md) builds a small application
and its tests from these, one step at a time.

## Run the processor

Name the processor for the test compilation, and compile for Java 17:

```xml
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-compiler-plugin</artifactId>
  <executions>
    <execution>
      <id>default-testCompile</id>
      <configuration>
        <release>17</release>
        <annotationProcessors>
          <annotationProcessor>io.instanto.mockatcha.gwt.processor.MockatchaProcessor</annotationProcessor>
        </annotationProcessors>
      </configuration>
    </execution>
  </executions>
</plugin>
```

Java 17 is GWT's language level, and its library emulation follows that
release. The processor sees the JDK that javac compiles against. Against a later
JDK, a mock of a JDK type such as `List` would include methods that GWT does not
have, such as `getFirst()`. The processor warns when that could happen.

Naming one processor turns off discovery, so list any other processors the
build needs as well.

## Inherit the modules

The GWT module for the tests inherits Mockatcha's module:

```xml
<module>
  <inherits name="io.instanto.mockatcha.Mockatcha"/>
  <!-- For the BDD helpers: -->
  <inherits name="io.instanto.mockatcha.bdd.MockatchaBdd"/>
  <source path="client"/>
</module>
```

Mockatcha's module finds every class the processor wrote when GWT compiles, so
nothing else needs to be listed. The processor writes each class in the
package of the type it mocks. A JDK type is the exception, and its class goes
under `io.instanto.mockatcha.generated`, which the module already includes. The
mocked types' packages must be among the module's source paths, as they are for
any code GWT compiles.

GWT reads source, so the tests' sources and the processor's output both have
to be on the test classpath:

```xml
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-surefire-plugin</artifactId>
  <configuration>
    <additionalClasspathElements>
      <additionalClasspathElement>${project.basedir}/src/test/java</additionalClasspathElement>
      <additionalClasspathElement>${project.build.directory}/generated-test-sources/test-annotations</additionalClasspathElement>
    </additionalClasspathElements>
    <useSystemClassLoader>false</useSystemClassLoader>
    <systemPropertyVariables>
      <gwt.args>-runStyle io.instanto.mockatcha.gwt.HeadlessBrowser:chrome -sourceLevel 17</gwt.args>
    </systemPropertyVariables>
  </configuration>
</plugin>
```

## Choose the browser

`HeadlessBrowser` is Mockatcha's run style for GWT. It opens the tests in a
headless browser through WebDriver:

```text
-runStyle io.instanto.mockatcha.gwt.HeadlessBrowser:chrome
-runStyle io.instanto.mockatcha.gwt.HeadlessBrowser:firefox
-runStyle io.instanto.mockatcha.gwt.HeadlessBrowser:chrome,firefox
```

Nothing about the machine is configured. Selenium Manager, part of Selenium,
finds an installed Chrome or Firefox and the driver it needs, on Linux, macOS
and Windows. On a machine with no browser, such as a fresh CI agent, it
downloads one into `~/.cache/selenium`; cache that directory between CI jobs.
`SE_OFFLINE=true` keeps it from using the network once the cache is filled, and
`SE_AVOID_STATS=true` stops the anonymous usage statistics it otherwise sends to
the Selenium project. To use one particular installation, name it after the
kind: `HeadlessBrowser:chrome=/opt/chromium/chrome`. Chrome's sandbox cannot start in an
unprivileged container, as on many CI agents, and Chrome then exits at once;
`HeadlessBrowser` starts it again with `--no-sandbox` and logs a warning. Where
the sandbox works, it stays on.

`-runStyle HtmlUnit` runs the tests in GWT's built-in HtmlUnit, with no browser
to install. HtmlUnit is a JVM imitation of a browser, so it is a quick check,
not a substitute for the real one.

## Write a test

A GWT test is a `GWTTestCase`, and that is what tells it apart from a JVM
test. Surefire starts both kinds, but GWT compiles each `GWTTestCase` to
JavaScript and runs its test methods in the browser. Any other test class runs
on the JVM, so plain Java code can keep fast JVM tests beside the browser tests.

Extend `StrictGwtTestCase` to give each test a
strict Mockatcha session, as `MockatchaRule` does for JUnit 4:

```java
import static io.instanto.mockatcha.Mockatcha.mock;
import static io.instanto.mockatcha.Mockatcha.verify;
import static io.instanto.mockatcha.Mockatcha.when;

import io.instanto.mockatcha.gwt.StrictGwtTestCase;

public class GreetingComponentTest extends StrictGwtTestCase {

    @Override
    public String getModuleName() {
        return "com.example.GreetingTests";
    }

    public void testShowsTheGreetingFromTheService() {
        GreetingService greetings = mock(GreetingService.class);
        when(greetings.hello("Ada")).thenReturn("Hello Ada");

        String shown = new GreetingComponent(greetings).greet("Ada");

        assertEquals("Hello Ada", shown);
        verify(greetings).hello("Ada");
    }
}
```

In strict mode, a call that narrowly misses its stub fails at once. After each
test, `StrictGwtTestCase` fails the test if a stub went unused or a stubbing or
verification was left unfinished, then releases the test's mocks. A test case that extends `GWTTestCase`
directly can open a `MockatchaSession` itself instead. `MockatchaRule` and
`StrictTest` are JUnit 4 classes and are not part of the GWT module.

## Rules under GWT

The rules for mocks are TeaVM's, but javac enforces them, so a broken one fails
the build and names the line:

- Pass a class literal to `mock` and `spy`, such as `mock(GreetingService.class)`.
  A helper of your own may pass its class parameter on if it is static, private
  or final. The processor follows it back to the literal its caller passes. Any
  other class value is a compile error.
- A type that cannot be mocked, such as a final class, compiles. Its `mock`
  call throws when it runs and names the rule the type broke, as on a JVM.
- A class mock calls the class's no-argument constructor. While it runs, the
  class's own methods behave as they really do. Static, private and final
  methods always keep their real behaviour.

GWT also has no `Class.isInstance`, which some matchers need:

- `any(Type.class)`, `nullable(Type.class)`, `instanceOf(Type.class)`,
  `toBeInstanceOf(Type.class)` and `toThrow(Type.class)` work for any type
  written as a class literal. The processor writes a check for each one.
- Given a `Class` variable instead, a class still works. GWT walks the value's
  superclasses for it. An interface or an array type does not, and the matcher
  throws and says to write the literal.
- `objectContaining` and `propertiesOf` from the BDD module read an object's
  getters, record components or public fields. They need the class literal
  too, and the processor writes a reader for that type.
- `find` and `toMatch` with a regular expression use GWT's `RegExp`, which
  follows JavaScript's syntax rather than `java.util.regex`. `toMatch(Pattern)`
  is not available.

Mockatcha's own core, BDD and example suites run under GWT in the
`mockatcha-gwt-tests` module, unchanged from the TeaVM tests.

Continue with [stubbing](stubbing.md).

[Documentation index](README.md) · [Project README](../README.md)
