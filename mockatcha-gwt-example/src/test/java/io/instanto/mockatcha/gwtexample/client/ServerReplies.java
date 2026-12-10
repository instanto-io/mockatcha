/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.gwtexample.client;

import com.google.gwt.user.client.rpc.AsyncCallback;
import io.instanto.mockatcha.Answer;
import io.instanto.mockatcha.Invocation;

/** Answers for a mocked GWT-RPC call: they reply through the callback it was given. */
final class ServerReplies {

  private ServerReplies() {}

  static Answer<Void> greeting(String greeting) {
    return invocation -> {
      callback(invocation).onSuccess(greeting);
      return null;
    };
  }

  static Answer<Void> failure(Throwable failure) {
    return invocation -> {
      callback(invocation).onFailure(failure);
      return null;
    };
  }

  /** The callback, which GWT-RPC passes last. */
  @SuppressWarnings("unchecked")
  private static AsyncCallback<String> callback(Invocation invocation) {
    return (AsyncCallback<String>) invocation.argument(invocation.argumentCount() - 1);
  }
}
