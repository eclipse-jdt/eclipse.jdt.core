/*******************************************************************************
 * Copyright (c) 2026 Hannes Wellmann and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * AI Disclosure: This file was largely AI-generated. The AI-generated
 * portions are made available under CC0-1.0 and not subject to the
 * project's licence. The human contributor has reviewed and verified
 * that the code is correct.
 *
 * SPDX-License-Identifier: EPL-2.0 and CC0-1.0
 * Assisted-by: OpenAI GPT-6.1 Terra through Github Copilot
 *******************************************************************************/
package org.eclipse.jdt.core.tests.compiler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import junit.framework.Test;
import junit.framework.TestSuite;
import org.eclipse.jdt.core.tests.junit.extension.TestCase;
import org.eclipse.jdt.internal.core.util.WeakConcurrentCache;

public class WeakConcurrentCacheTest extends TestCase {

	public WeakConcurrentCacheTest(String name) {
		super(name);
	}

	public static Test suite() {
		TestSuite suite = new TestSuite(WeakConcurrentCacheTest.class.getPackageName());
		suite.addTest(new TestSuite(WeakConcurrentCacheTest.class));
		return suite;
	}

	public void testGetReturnsCanonicalEqualObject() {
		WeakConcurrentCache<String> cache = new WeakConcurrentCache<>(4);
		String first = "Aa";
		String equal = new String("Aa");
		String hashCollision = "BB";
		assertEquals(first.hashCode(), hashCollision.hashCode()); // Prerequisite for this case

		assertSame(first, cache.get(first));
		assertSame(first, cache.get(equal));
		assertSame(hashCollision, cache.get(hashCollision));
		assertSame(hashCollision, cache.get(new String("BB")));
		assertSame(first, cache.getIfPresent(new String("Aa")));
		assertSame(hashCollision, cache.getIfPresent(new String("BB")));
		assertNotSame(first, hashCollision);
	}

	public void testGetIfPresentDoesNotInsert() {
		WeakConcurrentCache<String> cache = new WeakConcurrentCache<>(4);
		String missing = "missing";
		assertNull(cache.getIfPresent(missing));
		assertSame(missing, cache.get(missing));

		String canonical = "present";
		cache.get(canonical);
		assertSame(canonical, cache.getIfPresent(new String(canonical)));
		assertNull(cache.getIfPresent("still missing"));
	}

	public void testLookupWithManyHashCollisions() {
		WeakConcurrentCache<String> cache = new WeakConcurrentCache<>(64);
		List<String> retained = new ArrayList<>();
		for (int i = 0; i < 32; i++) {
			StringBuilder builder = new StringBuilder();
			for (int bit = 0; bit < 5; bit++) {
				builder.append((i & (1 << bit)) == 0 ? "Aa" : "BB");
			}
			String value = builder.toString();
			if (!retained.isEmpty()) {
				assertEquals(retained.get(0).hashCode(), value.hashCode());
			}
			assertSame(value, cache.get(value));
			retained.add(value);
		}
		for (String value : retained) {
			String equalValue = new String(value);
			assertSame(value, cache.get(equalValue));
			assertSame(value, cache.getIfPresent(equalValue));
		}
	}

	public void testConcurrentGetWithHighContention() throws Exception {
		assertConcurrentCanonicalization(Collections.nCopies(8, List.of("shared")), 1_000, 4);
	}

	public void testConcurrentGetWithHashCollisions() throws Exception {
		String first = "Aa";
		String collision = "BB";
		assertEquals(first.hashCode(), collision.hashCode());
		assertConcurrentCanonicalization(Collections.nCopies(8, List.of(first, collision)), 500, 4);
	}

	public void testConcurrentGetWithMixedContention() throws Exception {
		int threadCount = 8;
		List<List<String>> keysByThread = new ArrayList<>(threadCount);
		List<String> sharedKeys = List.of("hot-0", "hot-1", "hot-2", "hot-3");
		for (int thread = 0; thread < threadCount; thread++) {
			List<String> keys = new ArrayList<>(sharedKeys);
			for (int key = 0; key < 4; key++) {
				keys.add("thread-" + thread + "-key-" + key);
			}
			keysByThread.add(keys);
		}
		assertConcurrentCanonicalization(keysByThread, 100, 8);
	}

	public void testConcurrentGetWithDisjointKeysAndResizing() throws Exception {
		int threadCount = 8;
		List<List<String>> keysByThread = new ArrayList<>(threadCount);
		for (int thread = 0; thread < threadCount; thread++) {
			List<String> keys = new ArrayList<>();
			for (int key = 0; key < 64; key++) {
				keys.add("thread-" + thread + "-key-" + key);
			}
			keysByThread.add(keys);
		}
		assertConcurrentCanonicalization(keysByThread, 20, 1);
	}

	private void assertConcurrentCanonicalization(List<List<String>> keysByThread, int iterations, int expectedSize)
			throws Exception {
		int threadCount = keysByThread.size();
		WeakConcurrentCache<String> cache = new WeakConcurrentCache<>(expectedSize);
		CountDownLatch start = new CountDownLatch(1);

		try (ExecutorService executor = Executors.newFixedThreadPool(threadCount);) {
			List<Future<Map<String, String>>> results = new ArrayList<>(threadCount);
			for (List<String> keys : keysByThread) {
				results.add(executor.submit(() -> {
					Map<String, String> canonicalByKey = new HashMap<>();
					start.await();
					for (int iteration = 0; iteration < iterations; iteration++) {
						for (String key : keys) {
							String canonical = cache.get(new String(key));
							String previous = canonicalByKey.putIfAbsent(key, canonical);
							if (previous != null && previous != canonical) {
								throw new AssertionError("Cache returned different instances for " + key);
							}
						}
					}
					return canonicalByKey;
				}));
			}
			start.countDown();

			Map<String, String> canonicalByKey = new HashMap<>();
			for (Future<Map<String, String>> result : results) {
				for (Map.Entry<String, String> entry : result.get().entrySet()) {
					String previous = canonicalByKey.putIfAbsent(entry.getKey(), entry.getValue());
					if (previous != null) {
						assertSame("Different canonical instance for " + entry.getKey(), previous, entry.getValue());
					}
				}
			}
		}
	}
}
