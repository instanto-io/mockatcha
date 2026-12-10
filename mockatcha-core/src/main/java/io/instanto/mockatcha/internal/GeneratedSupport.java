/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.mockatcha.internal;

/**
 * Code Mockatcha's annotation processor writes for a test, found by the platform that uses it.
 *
 * <p>GWT has no class-path scanning, so its rebind step lists every implementation in a program and
 * hands them to {@link Platform} through {@link GeneratedIndex}. Tests never name these types.
 */
public interface GeneratedSupport {}
