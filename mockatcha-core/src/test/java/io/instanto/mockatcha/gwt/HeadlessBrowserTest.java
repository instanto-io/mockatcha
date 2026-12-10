/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import io.instanto.mockatcha.gwt.HeadlessBrowser.Browser;
import io.instanto.mockatcha.gwt.HeadlessBrowser.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import org.openqa.selenium.SessionNotCreatedException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.remote.AbstractDriverOptions;

/** How HeadlessBrowser reads its argument and the options it starts browsers with. */
public class HeadlessBrowserTest {

  @Test
  public void leavesFindingTheBrowserToSeleniumWhenGivenOnlyTheKind() {
    assertEquals(List.of(new Browser(Kind.CHROME, null)), Browser.parse("chrome"));
    assertEquals(List.of(new Browser(Kind.FIREFOX, null)), Browser.parse("Firefox"));
  }

  @Test
  public void usesTheExecutableItIsGiven() {
    assertEquals(
        List.of(new Browser(Kind.CHROME, "/opt/chromium/chrome")),
        Browser.parse("chrome=/opt/chromium/chrome"));
  }

  @Test
  public void acceptsAWindowsPath() {
    assertEquals(
        List.of(new Browser(Kind.FIREFOX, "C:\\Program Files\\Mozilla Firefox\\firefox.exe")),
        Browser.parse("firefox=C:\\Program Files\\Mozilla Firefox\\firefox.exe"));
  }

  @Test
  public void runsTheTestsInEachBrowserListed() {
    assertEquals(
        List.of(new Browser(Kind.CHROME, null), new Browser(Kind.FIREFOX, null)),
        Browser.parse("chrome, firefox"));
  }

  @Test
  public void refusesAKindItDoesNotKnow() {
    IllegalArgumentException refused =
        assertThrows(IllegalArgumentException.class, () -> Browser.parse("safari"));
    assertTrue(refused.getMessage(), refused.getMessage().contains("not safari"));
  }

  @Test
  public void refusesAnEmptyArgumentOrExecutable() {
    assertThrows(IllegalArgumentException.class, () -> Browser.parse(null));
    assertThrows(IllegalArgumentException.class, () -> Browser.parse(" "));
    assertThrows(IllegalArgumentException.class, () -> Browser.parse("chrome="));
  }

  @Test
  public void startsChromeHeadless() {
    Map<?, ?> chrome =
        (Map<?, ?>) new Browser(Kind.CHROME, null).options(true).asMap().get("goog:chromeOptions");

    assertEquals(List.of("--headless=new"), chrome.get("args"));
    assertFalse(chrome.containsKey("binary"));
  }

  @Test
  public void startsChromeAgainWithoutItsSandboxWhenItCannotStart() {
    List<Object> argsTried = new ArrayList<>();
    List<SessionNotCreatedException> warnings = new ArrayList<>();

    new Browser(Kind.CHROME, null)
        .start(
            options -> {
              argsTried.add(chromeArgs(options));
              if (argsTried.size() == 1) {
                throw new SessionNotCreatedException("Chrome instance exited");
              }
              return null;
            },
            warnings::add);

    assertEquals(
        List.of(List.of("--headless=new"), List.of("--headless=new", "--no-sandbox")), argsTried);
    assertEquals(1, warnings.size());
  }

  @Test
  public void keepsChromesSandboxWhenItStarts() {
    List<Object> argsTried = new ArrayList<>();

    new Browser(Kind.CHROME, null)
        .start(
            options -> {
              argsTried.add(chromeArgs(options));
              return null;
            },
            warning -> {
              throw new AssertionError("no retry expected", warning);
            });

    assertEquals(List.of(List.of("--headless=new")), argsTried);
  }

  @Test
  public void reportsBothFailuresWhenChromeCannotStartEitherWay() {
    SessionNotCreatedException failure =
        assertThrows(
            SessionNotCreatedException.class,
            () ->
                new Browser(Kind.CHROME, null)
                    .start(
                        options -> {
                          throw new SessionNotCreatedException(String.valueOf(chromeArgs(options)));
                        },
                        warning -> {}));

    assertTrue(failure.getMessage().contains("--no-sandbox"));
    assertEquals(1, failure.getSuppressed().length);
  }

  @Test
  public void doesNotRetryFirefox() {
    List<WebDriver> started = new ArrayList<>();
    assertThrows(
        SessionNotCreatedException.class,
        () ->
            new Browser(Kind.FIREFOX, null)
                .start(
                    options -> {
                      started.add(null);
                      throw new SessionNotCreatedException("Firefox exited");
                    },
                    warning -> {}));

    assertEquals(1, started.size());
  }

  @Test
  public void startsFirefoxHeadlessFromTheExecutableNamed() {
    Map<?, ?> firefox =
        (Map<?, ?>)
            new Browser(Kind.FIREFOX, "/opt/firefox/firefox")
                .options(true)
                .asMap()
                .get("moz:firefoxOptions");

    assertEquals(List.of("-headless"), firefox.get("args"));
    assertEquals("/opt/firefox/firefox", firefox.get("binary"));
  }

  private static Object chromeArgs(AbstractDriverOptions<?> options) {
    return ((Map<?, ?>) options.asMap().get("goog:chromeOptions")).get("args");
  }
}
