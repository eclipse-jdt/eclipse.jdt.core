/*******************************************************************************
 * Copyright (c) 2021 IBM Corporation and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     IBM Corporation - initial API and implementation
 *     Joerg Kubitz    - refactoring
 *******************************************************************************/

package org.eclipse.jdt.internal.core.util;

import java.util.ArrayList;
import java.util.List;
import org.eclipse.jdt.internal.core.JavaElement;

/** Utility to provide deduplication by best effort. **/
public final class DeduplicationUtil {
	private DeduplicationUtil() {
	}

	private static final WeakConcurrentCache<Object> OBJECT_CACHE = new WeakConcurrentCache<>(100);
	private static final WeakConcurrentCache<String> STRING_SYMBOLS = new WeakConcurrentCache<>(500);
	private static final WeakHashSetOfCharArray charArraySymbols = new WeakHashSetOfCharArray();

	@SuppressWarnings("unchecked")
	public static <T> T internObject(T obj) {
		if (obj == null) {
			return null;
		}
		return (T) OBJECT_CACHE.get(obj);
	}

	public static char[] intern(char[] array) {
		synchronized (charArraySymbols) {
			return charArraySymbols.add(array);
		}
	}

	public static String toString(char[] array) {
		return intern(new String(array));
	}

	/*
	 * Used as a replacement for String#intern() that could prevent garbage collection of strings on some VMs.
	 */
	public static String intern(String s) {
		if (s == null) {
			return null;
		}
		return STRING_SYMBOLS.get(s);
	}

	public static String[] intern(String[] a) {
		if (a.length == 0) {
			return JavaElement.NO_STRINGS;
		}
		for (int j = 0; j < a.length; j++) {
			a[j] = intern(a[j]);
		}
		return a;
	}

	/** interns the elements and the list as whole **/
	public static List<String> intern(List<String> a) {
		if (a.size() == 0) {
			return List.of();
		}
		if (OBJECT_CACHE.getIfPresent(a) instanceof List l) {
			@SuppressWarnings("unchecked")
			List<String> existingList = l;
			return existingList;
		}

		List<String> result = new ArrayList<>(a.size());
		for (String s : a) {
			result.add(intern(s));
		}
		return internObject(List.copyOf(result));
	}
}
