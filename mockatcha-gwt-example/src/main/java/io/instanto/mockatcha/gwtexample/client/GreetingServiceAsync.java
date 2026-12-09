/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwtexample.client;

import com.google.gwt.user.client.rpc.AsyncCallback;

/**
 * The client side of the server's greeting service, in the shape GWT-RPC gives it. The tests
 * replace it with a mock, so they need no server.
 */
public interface GreetingServiceAsync {

  /** Asks the server to greet {@code name}; the answer arrives later through {@code callback}. */
  void greet(String name, AsyncCallback<String> callback);
}
