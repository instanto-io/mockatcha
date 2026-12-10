/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwt;

import com.google.gwt.core.ext.TreeLogger;
import com.google.gwt.core.ext.UnableToCompleteException;
import com.google.gwt.junit.JUnitShell;
import com.google.gwt.junit.RunStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import org.openqa.selenium.SessionNotCreatedException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.remote.AbstractDriverOptions;

/**
 * Runs GWT tests in a real browser, headless, through WebDriver.
 *
 * <p>Name it as GWT's run style, with the browser to use:
 *
 * <pre>{@code
 * -runStyle io.instanto.mockatcha.gwt.HeadlessBrowser:chrome
 * -runStyle io.instanto.mockatcha.gwt.HeadlessBrowser:firefox
 * -runStyle io.instanto.mockatcha.gwt.HeadlessBrowser:chrome,firefox
 * }</pre>
 *
 * <p>Selenium Manager, part of Selenium, finds the browser and the driver for it. It uses a browser
 * already installed, and on a machine without one, such as a fresh CI agent, it downloads one into
 * its cache. Nothing needs configuring. To use one particular installation instead, name its
 * executable after the kind: {@code chrome=/opt/chromium/chrome}. Chrome covers other Chromium
 * browsers given that way.
 *
 * <p>Chrome starts with its sandbox on. Where the sandbox cannot start, as in an unprivileged
 * container on many CI agents, Chrome exits at once; it is then started again with {@code
 * --no-sandbox}, and a warning says so.
 *
 * <p>Each browser is a new headless session with an empty profile, closed when the run ends.
 * Separate browsers with commas to run the tests in each. This needs Selenium's Chrome and Firefox
 * drivers, {@code org.seleniumhq.selenium:selenium-chrome-driver} and {@code
 * selenium-firefox-driver}, on the test classpath.
 *
 * <p>This class runs on the JVM, in GWT's test shell; it is not part of the GWT module.
 */
public final class HeadlessBrowser extends RunStyle {

  /** A kind of browser: how to start it headless, and how to point it at one executable. */
  enum Kind {
    CHROME("chrome") {
      @Override
      AbstractDriverOptions<?> options(String binary, boolean sandboxed) {
        ChromeOptions options = new ChromeOptions().addArguments("--headless=new");
        if (!sandboxed) {
          options.addArguments("--no-sandbox");
        }
        if (binary != null) {
          options.setBinary(binary);
        }
        return options;
      }

      @Override
      WebDriver start(AbstractDriverOptions<?> options) {
        return new ChromeDriver((ChromeOptions) options);
      }

      @Override
      boolean canRunWithoutSandbox() {
        return true;
      }
    },
    FIREFOX("firefox") {
      @Override
      AbstractDriverOptions<?> options(String binary, boolean sandboxed) {
        FirefoxOptions options = new FirefoxOptions().addArguments("-headless");
        if (binary != null) {
          options.setBinary(binary);
        }
        return options;
      }

      @Override
      WebDriver start(AbstractDriverOptions<?> options) {
        return new FirefoxDriver((FirefoxOptions) options);
      }
    };

    private final String id;

    Kind(String id) {
      this.id = id;
    }

    abstract AbstractDriverOptions<?> options(String binary, boolean sandboxed);

    abstract WebDriver start(AbstractDriverOptions<?> options);

    /** Whether the browser can be started again with its sandbox off when it cannot start. */
    boolean canRunWithoutSandbox() {
      return false;
    }

    static Kind named(String id) {
      for (Kind kind : values()) {
        if (kind.id.equals(id.toLowerCase(Locale.ROOT))) {
          return kind;
        }
      }
      throw new IllegalArgumentException(
          "HeadlessBrowser knows chrome and firefox, not "
              + id
              + ": write chrome=<executable> for another Chromium browser");
    }
  }

  /** One browser named in the run style's argument; a null binary leaves it to Selenium. */
  record Browser(Kind kind, String binary) {

    /** Parses {@code kind[=executable]}, separated by commas. */
    static List<Browser> parse(String args) {
      if (args == null || args.isBlank()) {
        throw new IllegalArgumentException(
            "HeadlessBrowser needs a browser: chrome, firefox, or kind=executable");
      }
      List<Browser> browsers = new ArrayList<>();
      for (String entry : args.split(",")) {
        String named = entry.trim();
        int equals = named.indexOf('=');
        if (equals < 0) {
          browsers.add(new Browser(Kind.named(named), null));
          continue;
        }
        Kind kind = Kind.named(named.substring(0, equals).trim());
        String binary = named.substring(equals + 1).trim();
        if (binary.isEmpty()) {
          throw new IllegalArgumentException("No executable given after " + kind.id + "=");
        }
        browsers.add(new Browser(kind, binary));
      }
      return browsers;
    }

    AbstractDriverOptions<?> options(boolean sandboxed) {
      return kind.options(binary, sandboxed);
    }

    /**
     * Starts the browser with its sandbox on and, if that session cannot be created, starts it
     * once more without the sandbox, after telling {@code warn}. A second failure carries the
     * first.
     */
    WebDriver start(
        Function<AbstractDriverOptions<?>, WebDriver> starter,
        Consumer<SessionNotCreatedException> warn) {
      try {
        return starter.apply(options(true));
      } catch (SessionNotCreatedException sandboxed) {
        if (!kind.canRunWithoutSandbox()) {
          throw sandboxed;
        }
        warn.accept(sandboxed);
        try {
          return starter.apply(options(false));
        } catch (WebDriverException unsandboxed) {
          unsandboxed.addSuppressed(sandboxed);
          throw unsandboxed;
        }
      }
    }

    @Override
    public String toString() {
      return binary == null ? kind.id : kind.id + "=" + binary;
    }
  }

  private List<Browser> browsers = List.of();
  private final List<WebDriver> drivers = new ArrayList<>();

  /** Called by GWT's test shell for {@code -runStyle}. */
  public HeadlessBrowser(JUnitShell shell) {
    super(shell);
  }

  @Override
  public synchronized int initialize(String args) {
    try {
      browsers = Browser.parse(args);
    } catch (IllegalArgumentException wrong) {
      getLogger().log(TreeLogger.ERROR, wrong.getMessage());
      return -1;
    }
    Runtime.getRuntime().addShutdownHook(new Thread(this::close, "mockatcha-gwt-browser"));
    return browsers.size();
  }

  @Override
  public synchronized void launchModule(String moduleName) throws UnableToCompleteException {
    String url = shell.getModuleUrl(moduleName);
    for (Browser browser : browsers) {
      WebDriver driver;
      try {
        driver =
            browser.start(
                browser.kind()::start,
                sandboxed ->
                    getLogger()
                        .log(
                            TreeLogger.WARN,
                            browser
                                + " could not start with its sandbox, as in an unprivileged"
                                + " container; starting it again with --no-sandbox"));
      } catch (WebDriverException failure) {
        getLogger().log(TreeLogger.ERROR, "Could not start " + browser, failure);
        throw new UnableToCompleteException();
      }
      drivers.add(driver);
      try {
        driver.get(url);
      } catch (WebDriverException failure) {
        getLogger().log(TreeLogger.ERROR, browser + " could not open " + url, failure);
        throw new UnableToCompleteException();
      }
    }
  }

  /** Reports a browser whose session has gone, such as one that crashed. */
  @Override
  public synchronized String[] getInterruptedHosts() {
    List<String> gone = new ArrayList<>();
    for (int index = 0; index < drivers.size(); index++) {
      try {
        drivers.get(index).getWindowHandle();
      } catch (WebDriverException lost) {
        gone.add(browsers.get(index).toString());
      }
    }
    return gone.isEmpty() ? null : gone.toArray(new String[0]);
  }

  private synchronized void close() {
    for (WebDriver driver : drivers) {
      try {
        driver.quit();
      } catch (WebDriverException alreadyGone) {
        // Nothing left to close.
      }
    }
    drivers.clear();
  }
}
