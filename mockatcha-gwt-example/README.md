# Testing GWT code with Mockatcha

This module is a small GWT application and its tests. It shows, one step at a
time, how a GWT project tests its client code in a real browser while Mockatcha
stands in for what that code depends on: here, a server reached through
GWT-RPC.

The application greets a name. `GreetingPresenter` cleans up what was typed,
asks the server through `GreetingServiceAsync`, and shows the answer through a
`GreetingView`. `GreetingPanel` is that view drawn with GWT widgets. There is no
server: every test that needs one mocks it.

Run everything from the repository root:

```bash
./mvnw -pl mockatcha-gwt-example -am test
```

## JVM tests and browser tests

A GWT project has two kinds of test, and they sit side by side in
`src/test/java`:

- **A JVM test** is an ordinary JUnit test. It suits plain Java, such as
  [`Names`](src/main/java/io/instanto/mockatcha/gwtexample/client/Names.java),
  and runs in milliseconds.
- **A browser test** extends GWT's `GWTTestCase`. Surefire starts it like any
  other test, but GWT compiles it to JavaScript and runs each test method in the
  browser. It suits code that uses widgets, the DOM, or GWT's own APIs, and
  anything whose behaviour in the browser is the point.

The base class is the whole difference. This module names browser tests
`…GwtTest` so they are easy to tell apart, but nothing depends on the name.
Mockatcha is used in browser tests; a JVM test that needs mocks can use
Mockatcha on the JVM, as any Java project does.

## 1. Add the dependencies

The application itself needs GWT's user library. The tests add Mockatcha, GWT's
test runner, JUnit, and Selenium's Chrome and Firefox drivers, which start the
browser:

```xml
<!-- The application: GWT's widgets and RPC interfaces. -->
<dependency>
  <groupId>org.gwtproject</groupId>
  <artifactId>gwt-user</artifactId>
  <version>2.13.1</version>
  <scope>provided</scope>
</dependency>

<!-- Mockatcha, and its BDD helpers if you want them. -->
<dependency>
  <groupId>io.instanto</groupId>
  <artifactId>mockatcha-core</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <scope>test</scope>
</dependency>
<dependency>
  <groupId>io.instanto</groupId>
  <artifactId>mockatcha-bdd</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <scope>test</scope>
</dependency>

<!-- GWT's test runner, and JUnit, whose TestCase GWTTestCase extends. -->
<dependency>
  <groupId>org.gwtproject</groupId>
  <artifactId>gwt-dev</artifactId>
  <version>2.13.1</version>
  <scope>test</scope>
</dependency>
<dependency>
  <groupId>junit</groupId>
  <artifactId>junit</artifactId>
  <version>4.13.2</version>
  <scope>test</scope>
</dependency>

<!-- WebDriver, to open the tests in Chrome or Firefox. -->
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

The same `mockatcha-core` jar serves JVM, TeaVM and GWT tests. For GWT it
carries Mockatcha's Java sources, its GWT module, and an annotation processor.

## 2. Compile for GWT

A GWT test cannot create a class while it runs, so each mock must exist as Java
source before GWT compiles the test. Mockatcha's annotation processor writes one
for each class passed to `mock` or `spy` when the tests are compiled. Name it for
the test compilation, and compile for Java 17, GWT's language level:

```xml
<properties>
  <maven.compiler.release>17</maven.compiler.release>
</properties>
```

```xml
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-compiler-plugin</artifactId>
  <executions>
    <execution>
      <id>default-testCompile</id>
      <configuration>
        <annotationProcessors>
          <annotationProcessor>io.instanto.mockatcha.gwt.processor.MockatchaProcessor</annotationProcessor>
        </annotationProcessors>
      </configuration>
    </execution>
  </executions>
</plugin>
```

Java 17 matters for more than syntax. GWT's copy of the Java library follows
Java 17, and the processor writes mocks against the JDK javac compiles with. A
mock of `java.util.List` written against a later JDK would include methods GWT
does not have.

## 3. Give the tests a GWT module

The application has its module,
[`Greeting.gwt.xml`](src/main/resources/io/instanto/mockatcha/gwtexample/Greeting.gwt.xml).
The tests get one of their own,
[`GreetingTest.gwt.xml`](src/test/resources/io/instanto/mockatcha/gwtexample/GreetingTest.gwt.xml),
which adds Mockatcha to it:

```xml
<module>
  <inherits name="io.instanto.mockatcha.gwtexample.Greeting"/>
  <inherits name="io.instanto.mockatcha.Mockatcha"/>
  <inherits name="io.instanto.mockatcha.bdd.MockatchaBdd"/>
  <source path="client"/>
</module>
```

The tests live in the same `client` package as the code they test, so one
source path covers both. The processor writes each mock into the package of the
type it mocks, so the mocks are covered too, and Mockatcha's module finds them
when GWT compiles.

## 4. Run the tests in a browser

GWT reads source, so Surefire puts the application's sources, the tests' sources
and the processor's output on the test classpath. `gwt.args` tells GWT how to
run:

```xml
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-surefire-plugin</artifactId>
  <configuration>
    <additionalClasspathElements>
      <additionalClasspathElement>${project.basedir}/src/main/java</additionalClasspathElement>
      <additionalClasspathElement>${project.basedir}/src/test/java</additionalClasspathElement>
      <additionalClasspathElement>${project.build.directory}/generated-test-sources/test-annotations</additionalClasspathElement>
    </additionalClasspathElements>
    <useSystemClassLoader>false</useSystemClassLoader>
    <environmentVariables>
      <!-- Selenium Manager otherwise sends the Selenium project usage statistics. -->
      <SE_AVOID_STATS>true</SE_AVOID_STATS>
    </environmentVariables>
    <systemPropertyVariables>
      <gwt.args>-runStyle io.instanto.mockatcha.gwt.HeadlessBrowser:chrome -sourceLevel 17 -war ${project.build.directory}/gwt/www -workDir ${project.build.directory}/gwt/work</gwt.args>
    </systemPropertyVariables>
  </configuration>
</plugin>
```

`HeadlessBrowser` is Mockatcha's run style for GWT. It opens the tests in a
headless browser through WebDriver: `chrome`, `firefox`, or `chrome,firefox`
for both. Nothing about the machine is configured. Selenium Manager, which
comes with Selenium, finds an installed Chrome or Firefox, and the driver for it,
on Linux, macOS and Windows.

On a CI agent:

- An agent with no browser still works: Selenium Manager downloads one, with its
  driver, into `~/.cache/selenium`. Cache that directory between jobs to download
  them once.
- The first run on an agent needs network access to fetch the driver. With the
  cache in place, `SE_OFFLINE=true` keeps Selenium Manager offline.
- Selenium Manager sends anonymous usage statistics to the Selenium project
  unless `SE_AVOID_STATS` is `true`. The Surefire configuration above sets it
  for the tests, wherever they run.
- To use one particular browser installation, name it after the kind:
  `HeadlessBrowser:chrome=/opt/chromium/chrome`.
- Chrome's sandbox cannot start in an unprivileged container, as on many CI
  agents. There Chrome exits at once, and `HeadlessBrowser` starts it again with
  `--no-sandbox`, logging a warning. Where the sandbox works, it stays on.

`-runStyle HtmlUnit` runs the tests in GWT's built-in HtmlUnit instead, with no
browser at all. HtmlUnit imitates a browser on the JVM, so it is a quick check,
not the real thing.

## 5. A JVM test

[`NamesTest`](src/test/java/io/instanto/mockatcha/gwtexample/client/NamesTest.java)
tests plain Java on the JVM:

```java
public class NamesTest {

  @Test
  public void joinsTheWordsOfANameWithSingleSpaces() {
    assertEquals("Ada Lovelace", Names.clean("  Ada   Lovelace "));
  }
}
```

It is here for contrast. Everything after this runs in the browser.

## 6. A first browser test

[`FirstGreetingGwtTest`](src/test/java/io/instanto/mockatcha/gwtexample/client/FirstGreetingGwtTest.java)
mocks both of the presenter's collaborators and checks that a blank name never
reaches the server:

```java
public class FirstGreetingGwtTest extends GWTTestCase {

  @Override
  public String getModuleName() {
    return "io.instanto.mockatcha.gwtexample.GreetingTest";
  }

  public void testAsksForANameInsteadOfCallingTheServer() {
    GreetingServiceAsync service = mock(GreetingServiceAsync.class);
    GreetingView view = mock(GreetingView.class);

    new GreetingPresenter(service, view).greet("   ");

    verify(view).showError("Enter a name");
    verifyNoInteractions(service);
  }

  @Override
  protected void gwtTearDown() {
    Mockatcha.releaseMocks();
  }
}
```

A GWT test is JUnit 3 style: methods named `test…`, no annotations.
`getModuleName` names the module from step 3. `mock`, `verify` and
`verifyNoInteractions` are the same calls as on the JVM or in TeaVM.
`releaseMocks` clears what the test made, so the next test starts clean; the
next step does that for you.

## 7. Answer the server

The presenter calls the server and waits for a callback.
[`GreetingPresenterGwtTest`](src/test/java/io/instanto/mockatcha/gwtexample/client/GreetingPresenterGwtTest.java)
answers through that callback with `doAnswer`, then checks the order of what the
view was told:

```java
public void testShowsTheGreetingTheServerSends() {
  doAnswer(
          invocation -> {
            @SuppressWarnings("unchecked")
            AsyncCallback<String> callback = (AsyncCallback<String>) invocation.argument(1);
            callback.onSuccess("Hello, Ada");
            return null;
          })
      .when(service)
      .greet(eq("Ada"), any());

  presenter.greet(" Ada ");

  InOrder inOrder = inOrder(view);
  inOrder.verify(view).setBusy(true);
  inOrder.verify(view).setBusy(false);
  inOrder.verify(view).showGreeting("Hello, Ada");
}
```

This class extends `StrictGwtTestCase` rather than `GWTTestCase`. It gives each
test a strict Mockatcha session: a call that narrowly misses its stub fails at
once, and the test fails if a stub went unused or a stubbing or verification
was left unfinished. Its mocks are released afterwards. Make the mocks in
`gwtSetUp`, after calling `super.gwtSetUp()`, so they belong to that session.

## 8. Answer later

Answering at once hides what happens while the server is busy. The second test
captures the callback instead, looks at the view while the call is in flight,
and then fails the call:

```java
public void testStaysBusyUntilTheServerAnswers() {
  ArgumentCaptor<AsyncCallback<String>> reply = ArgumentCaptor.captor();

  presenter.greet("Ada");

  verify(service).greet(eq("Ada"), reply.capture());
  verify(view).setBusy(true);
  verify(view, never()).setBusy(false);

  reply.getValue().onFailure(new IllegalStateException("the server is down"));

  verify(view).setBusy(false);
  verify(view).showError("Could not greet Ada: the server is down");
}
```

Answers like these get written over and over, so the remaining tests use
[`ServerReplies`](src/test/java/io/instanto/mockatcha/gwtexample/client/ServerReplies.java),
which turns "reply with this greeting" or "fail with this" into an `Answer`.

## 9. Real widgets, mocked server

[`GreetingPanelGwtTest`](src/test/java/io/instanto/mockatcha/gwtexample/client/GreetingPanelGwtTest.java)
puts the real `GreetingPanel` on the page and mocks only the server. The view is
a spy of the panel: it draws for real and still records what it was asked:

```java
@Override
protected void gwtSetUp() throws Exception {
  super.gwtSetUp();
  panel = new GreetingPanel();
  RootPanel.get().add(panel);
  service = mock(GreetingServiceAsync.class);
  view = spy(GreetingView.class, panel);
}

public void testShowsTheGreetingOnThePage() {
  doAnswer(ServerReplies.greeting("Hello, Ada")).when(service).greet(eq("Ada"), any());

  new GreetingPresenter(service, view).greet("Ada");

  assertEquals("Hello, Ada", panel.greetingText());
  assertEquals("false", panel.getElement().getAttribute("aria-busy"));
  assertNull(panel.errorText());
  verify(view).showGreeting("Hello, Ada");
}
```

The assertions read the browser's DOM, which is what makes this a browser test
rather than one that could have run on the JVM.

## 10. Scenarios

[`GreetingScenarioGwtTest`](src/test/java/io/instanto/mockatcha/gwtexample/client/GreetingScenarioGwtTest.java)
says the same things as Given-When-Then scenarios with `mockatcha-bdd`:

```java
scenario("Greeting someone")
    .given(
        "the server greets Ada",
        () -> doAnswer(ServerReplies.greeting("Hello, Ada")).when(service).greet(eq("Ada"), any()))
    .when("Ada's name is typed with spaces around it", () -> presenter.greet("  Ada "))
    .then(
        "the greeting is shown",
        ignored -> expect(view, "showGreeting").toHaveBeenCalledWith("Hello, Ada"))
    .and(
        "the view is busy only while the server answers",
        () -> expect(view, "setBusy").toHaveBeenCalledTimes(2));
```

A failing step names itself in the test's failure.

## What is different under GWT

Almost nothing in the tests. The differences are at the edges:

- Pass a class literal to `mock` and `spy`, as every test here does. The
  processor writes a mock for each literal it sees. A helper method of your own
  may pass its `Class` parameter on if the helper is static, private or final.
  Any other `Class` value is a compile error that names the line.
- `any(Type.class)` and the other matchers that test a value's type need the
  class literal too, for an interface or an array type.
- Regular expressions in matchers follow JavaScript's rules, not
  `java.util.regex`.
- `MockatchaRule` and `StrictTest` are JUnit 4 classes; under GWT,
  `StrictGwtTestCase` does their job.

[Testing with GWT](../docs/gwt.md) covers these rules in full, and how the
processor and the GWT module work.
