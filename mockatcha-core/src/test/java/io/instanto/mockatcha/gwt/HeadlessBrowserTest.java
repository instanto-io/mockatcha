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
import java.util.List;
import java.util.Map;
import org.junit.Test;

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
        (Map<?, ?>) new Browser(Kind.CHROME, null).options(false).asMap().get("goog:chromeOptions");

    assertEquals(List.of("--headless=new"), chrome.get("args"));
    assertFalse(chrome.containsKey("binary"));
  }

  @Test
  public void startsChromeWithoutItsSandboxOnlyAsRoot() {
    Map<?, ?> chrome =
        (Map<?, ?>) new Browser(Kind.CHROME, null).options(true).asMap().get("goog:chromeOptions");

    assertEquals(List.of("--headless=new", "--no-sandbox"), chrome.get("args"));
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
}
