/*******************************************************************************
 * Copyright (c) 2026 IBM Corporation and others.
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
 *******************************************************************************/
package org.eclipse.jdt.core.tests.compiler.regression;

import java.util.concurrent.TimeUnit;
import junit.framework.Test;
import org.eclipse.jdt.internal.compiler.impl.CompilerOptions;

/**
 * Guards against super-linear blow-up of JLS 18 type inference.
 * <p>
 * The test compiles a single generic invocation that takes a large number of generic
 * invocations as its arguments, so that one inference context has to resolve thousands of
 * mutually dependent inference variables. It then asserts that this stays within a time
 * budget. The budget is deliberately very generous and is scaled with the speed of the
 * machine, which is derived from compiling a small variant of the very same construct.
 * </p>
 * <p>
 * Reference measurements (n=500): ~0.4s with the fix for
 * https://github.com/eclipse-jdt/eclipse.jdt.core/issues/5441, ~16s without it. Note that a
 * plain time <em>ratio</em> between two sizes is not usable here, because the constant
 * per-compilation overhead (a few tens of milliseconds) varies with the JIT state and would
 * dominate the small measurement.
 * </p>
 */
@SuppressWarnings({ "rawtypes" })
public class InferenceScalabilityTest extends AbstractRegressionTest {

	/** Number of poly-expression arguments used to calibrate the speed of the machine. */
	private static final int SMALL = 50;
	/** Number of poly-expression arguments under test - the size reported in issue 5441. */
	private static final int LARGE = 500;
	/** Budget for LARGE, relative to SMALL; only relevant on slow machines. */
	private static final long RELATIVE_BUDGET = 60;
	/** Budget for LARGE on a fast machine, in milliseconds. */
	private static final long MINIMUM_BUDGET_MS = 4000;

	static {
//		TESTS_NAMES = new String[] { "testPR5882_manyAnonymousTypes" };
	}
	public InferenceScalabilityTest(String name) {
		super(name);
	}

	public static Class testClass() {
		return InferenceScalabilityTest.class;
	}

	public static Test suite() {
		// a pure timing guard - running it once is enough, no need to repeat per compliance level
		return buildUniqueComplianceTestSuite(testClass(), CompilerOptions.getFirstSupportedJdkLevel());
	}

	/**
	 * A single generic invocation whose arguments are all generic invocations themselves,
	 * i.e. one inference context holding 2 + 2*count mutually dependent inference variables.
	 * Deliberately uses only self-declared API, so that the test is independent of the JRE it
	 * happens to run on.
	 */
	private String sourceWithNestedGenericInvocations(int count) {
		StringBuilder buf = new StringBuilder(count * 32);
		buf.append("import java.util.Map;\n");
		buf.append("public class X {\n");
		buf.append("	static class Entry<K,V> {}\n");
		buf.append("	static <K,V> Entry<K,V> entry(K k, V v) { return null; }\n");
		buf.append("	@SafeVarargs\n");
		buf.append("	static <K,V> Map<K,V> ofEntries(Entry<? extends K, ? extends V>... entries) { return null; }\n");
		buf.append("	static final Map<String,String> MAP = ofEntries(\n");
		for (int i = 0; i < count; i++) {
			buf.append("		entry(\"k").append(i).append("\", \"v").append(i).append("\")");
			buf.append(i < count - 1 ? ",\n" : "\n");
		}
		buf.append("	);\n");
		buf.append("}\n");
		return buf.toString();
	}

	private long timeCompilationMillis(int count) {
		String[] testFiles = new String[] { "X.java", sourceWithNestedGenericInvocations(count) };
		long start = System.nanoTime();
		runConformTest(testFiles);
		return (System.nanoTime() - start) / 1_000_000L;
	}

	// https://github.com/eclipse-jdt/eclipse.jdt.core/issues/5441
	// inference must not degrade super-linearly with the number of poly arguments
	public void testIssue5441_manyNestedGenericInvocations() {
		if (RUN_JAVAC || RUN_JAVAC_OPT_IN)
			return; // comparing against javac would dominate and distort the measurement

		for (int i = 0; i < 2; i++)
			timeCompilationMillis(SMALL); // warm up JIT, JCL name environment and output directory

		long small = Long.MAX_VALUE;
		for (int i = 0; i < 3; i++)
			small = Math.min(small, timeCompilationMillis(SMALL));
		long budget = Math.max(MINIMUM_BUDGET_MS, RELATIVE_BUDGET * small);

		long large = timeCompilationMillis(LARGE);
		if (large > budget) // the machine may just have been busy, give it one more chance
			large = Math.min(large, timeCompilationMillis(LARGE));

		String measurement = "compiling " + SMALL + " nested generic invocations took " + small
				+ "ms, compiling " + LARGE + " took " + large + "ms, budget was " + budget + "ms";
		System.out.println(testClass().getSimpleName() + ": " + measurement);
		assertTrue("Type inference does not scale: " + measurement, large <= budget);
	}

	public void testIssue5627_nestedCompletableFutureThenCompose() {
		if (RUN_JAVAC || RUN_JAVAC_OPT_IN)
			return;

		String source = """
			import java.util.*;
			import java.util.concurrent.*;
			import java.util.stream.*;

			public class X {
			  record Result(Object v0, Object v1, Object v2, Object v3, Object v4, Object v5, Object v6, Object v7, Object v8, Object v9, Object v10, Object v11) {}

			  static <T> CompletableFuture<T> future(T value) { return CompletableFuture.completedFuture(value); }

			  CompletionStage<Result> build() {
			    final CompletableFuture<List<String>> s0 = future(List.of());
			    final CompletionStage<Map<Long, Set<String>>> s1 = future(Map.of());
			    final CompletableFuture<Optional<Long>> s2 = future(Optional.empty());
			    final CompletionStage<Set<Long>> s3 = future(Set.of());
			    final CompletableFuture<List<String>> s4 = future(List.of());
			    final CompletionStage<Map<Long, Set<String>>> s5 = future(Map.of());
			    final CompletableFuture<Optional<Long>> s6 = future(Optional.empty());
			    final CompletionStage<Set<Long>> s7 = future(Set.of());
			    final CompletableFuture<List<String>> s8 = future(List.of());
			    final CompletionStage<Map<Long, Set<String>>> s9 = future(Map.of());
			    final CompletableFuture<Optional<Long>> s10 = future(Optional.empty());
			    final CompletionStage<Set<Long>> s11 = future(Set.of());
			    return s0.thenCompose(v0 -> s1.thenCompose(v1 -> s2.thenCompose(v2 -> s3.thenCompose(v3 -> s4.thenCompose(v4 -> s5.thenCompose(v5 -> s6.thenCompose(v6 -> s7.thenCompose(v7 -> s8.thenCompose(v8 -> s9.thenCompose(v9 -> s10.thenCompose(v10 -> s11.thenApply(v11 -> {
			        final List<Object> all = Stream.of(v0, v1, v2, v3, v4, v5, v6, v7, v8, v9, v10, v11).map(Object::toString).collect(Collectors.toList());
			        return new Result(v0, v1, v2, v3, v4, v5, v6, v7, v8, v9, v10, v11);
			      }))))))))))));
			  }
			}
			""";

		java.util.Map<String, String> options = getCompilerOptions();
		options.put(CompilerOptions.OPTION_Compliance, CompilerOptions.VERSION_17);
		options.put(CompilerOptions.OPTION_Source, CompilerOptions.VERSION_17);
		options.put(CompilerOptions.OPTION_TargetPlatform, CompilerOptions.VERSION_17);

		final long budgetNanos = TimeUnit.SECONDS.toNanos(20);
		final long start = System.nanoTime();
		long elapsedNanos;
		String measurement;
		try {
			runConformTest(new String[] { "X.java", source }, options);
		} finally {
			elapsedNanos = System.nanoTime() - start;
			measurement = "issue 5627: 12 nested CompletionStage lambdas, elapsed="
					+ TimeUnit.NANOSECONDS.toMillis(elapsedNanos)
					+ "ms, budget="
					+ TimeUnit.NANOSECONDS.toMillis(budgetNanos)
					+ "ms, withinBudget=" + (elapsedNanos <= budgetNanos);
			System.out.println(testClass().getSimpleName() + ": " + measurement);
		}
		assertTrue("Type inference exceeded the " + TimeUnit.NANOSECONDS.toSeconds(budgetNanos)
			+ "-second budget: " + measurement, elapsedNanos <= budgetNanos);
	}

	public void testPR5882_manyAnonymousTypes() {
		if (RUN_JAVAC || RUN_JAVAC_OPT_IN)
			return;

		String source = """
			import java.util.function.Supplier;

			public class X {
			    static class Marker {}
			    static String pick(Marker m, Supplier<Marker> s) { throw new AssertionError(); }
			    static String pick(Object m, Supplier<String> s) { return s.get(); }

			    public static void main(String[] args) {
			        System.out.print(
			            pick(new Marker() {}, () ->
			              pick(new Marker() {}, () ->
			                pick(new Marker() {}, () ->
			                  pick(new Marker() {}, () ->
			                    pick(new Marker() {}, () ->
			                      pick(new Marker() {}, () ->
			                        pick(new Marker() {}, () ->
			                          pick(new Marker() {}, () ->
			                            pick(new Marker() {}, () ->
			                              pick(new Marker() {}, () -> "ok")))))))))));
			    }
			}
			""";

		java.util.Map<String, String> options = getCompilerOptions();
		options.put(CompilerOptions.OPTION_Compliance, CompilerOptions.VERSION_17);
		options.put(CompilerOptions.OPTION_Source, CompilerOptions.VERSION_17);
		options.put(CompilerOptions.OPTION_TargetPlatform, CompilerOptions.VERSION_17);

		final long budgetNanos = java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
		final long start = System.nanoTime();
		long elapsedNanos;
		String measurement;
		try {
			runConformTest(new String[] { "X.java", source }, options);
		} finally {
			elapsedNanos = System.nanoTime() - start;
			measurement = "PR 5882: 10 nested lambdas with anonymous type in call to overloaded method, elapsed="
					+ java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(elapsedNanos)
					+ "ms, budget="
					+ java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(budgetNanos)
					+ "ms, withinBudget=" + (elapsedNanos <= budgetNanos);
			System.out.println(testClass().getSimpleName() + ": " + measurement);
		}
		assertTrue("Type inference exceeded the 10-second budget: " + measurement,
				elapsedNanos <= budgetNanos);
	}
  
  	public void testIssue_JDK8221301 () {
		if (RUN_JAVAC || RUN_JAVAC_OPT_IN)
			return;

		String source = """
			public class X {

			  static class Pair<A, B> {
			    static <A, B> Pair<A, B> of(A a, B b) {
			      throw new RuntimeException();
			    }
			  }

			  static class List<T> {
			    static <T> List<T> of(T... tx) {
			      throw new RuntimeException();
			    }
			  }

			  static final List<Pair<String, String>> PAIRS = List.of(
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"),
			      Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"), Pair.of("a", "b"));
			}
			""";

		java.util.Map<String, String> options = getCompilerOptions();
		options.put(CompilerOptions.OPTION_Compliance, CompilerOptions.VERSION_27);
		options.put(CompilerOptions.OPTION_Source, CompilerOptions.VERSION_27);
		options.put(CompilerOptions.OPTION_TargetPlatform, CompilerOptions.VERSION_27);

		final long budgetNanos = java.util.concurrent.TimeUnit.SECONDS.toNanos(7);
		final long start = System.nanoTime();
		long elapsedNanos;
		String measurement;
		try {
			runConformTest(new String[] { "X.java", source }, options);
		} finally {
			elapsedNanos = System.nanoTime() - start;
			measurement = "issue JDK8221301: 400 nested Pair.of(\"a\", \"b\") invocations, elapsed="
					+ java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(elapsedNanos)
					+ "ms, budget="
					+ java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(budgetNanos)
					+ "ms, withinBudget=" + (elapsedNanos <= budgetNanos);
			System.out.println(testClass().getSimpleName() + ": " + measurement);
		}
		assertTrue("Type inference exceeded the 7-second budget: " + measurement,
				elapsedNanos <= budgetNanos);
	}


	public void testIssue_JDK8152289  () {
		if (RUN_JAVAC || RUN_JAVAC_OPT_IN)
			return;

		String source = """
			public class X {
				static class Point<T extends Comparable<T>> {
					Point(T label) { }
				}

				static class Graph<T extends Comparable<T>> {
					@SafeVarargs
					public Graph(Point<T>... vertices) { }
				}

			    //100 points
			    Graph<Integer> GEO = new Graph<>(
			            new Point<>(1),
			            new Point<>(2),
			            new Point<>(3),
			            new Point<>(4),
			            new Point<>(5),
			            new Point<>(6),
			            new Point<>(7),
			            new Point<>(8),
			            new Point<>(9),
			            new Point<>(10),
			            new Point<>(11),
			            new Point<>(12),
			            new Point<>(13),
			            new Point<>(14),
			            new Point<>(15),
			            new Point<>(16),
			            new Point<>(17),
			            new Point<>(18),
			            new Point<>(19),
			            new Point<>(20),
			            new Point<>(21),
			            new Point<>(22),
			            new Point<>(23),
			            new Point<>(24),
			            new Point<>(25),
			            new Point<>(26),
			            new Point<>(27),
			            new Point<>(28),
			            new Point<>(29),
			            new Point<>(30),
			            new Point<>(31),
			            new Point<>(32),
			            new Point<>(33),
			            new Point<>(34),
			            new Point<>(35),
			            new Point<>(36),
			            new Point<>(37),
			            new Point<>(38),
			            new Point<>(39),
			            new Point<>(40),
			            new Point<>(41),
			            new Point<>(42),
			            new Point<>(43),
			            new Point<>(44),
			            new Point<>(45),
			            new Point<>(46),
			            new Point<>(47),
			            new Point<>(48),
			            new Point<>(49),
			            new Point<>(50),
			            new Point<>(51),
			            new Point<>(52),
			            new Point<>(53),
			            new Point<>(54),
			            new Point<>(55),
			            new Point<>(56),
			            new Point<>(57),
			            new Point<>(58),
			            new Point<>(59),
			            new Point<>(60),
			            new Point<>(61),
			            new Point<>(62),
			            new Point<>(63),
			            new Point<>(64),
			            new Point<>(65),
			            new Point<>(66),
			            new Point<>(67),
			            new Point<>(68),
			            new Point<>(69),
			            new Point<>(70),
			            new Point<>(71),
			            new Point<>(72),
			            new Point<>(73),
			            new Point<>(74),
			            new Point<>(75),
			            new Point<>(76),
			            new Point<>(77),
			            new Point<>(78),
			            new Point<>(79),
			            new Point<>(80),
			            new Point<>(81),
			            new Point<>(82),
			            new Point<>(83),
			            new Point<>(84),
			            new Point<>(85),
			            new Point<>(86),
			            new Point<>(87),
			            new Point<>(88),
			            new Point<>(89),
			            new Point<>(90),
			            new Point<>(91),
			            new Point<>(92),
			            new Point<>(93),
			            new Point<>(94),
			            new Point<>(95),
			            new Point<>(96),
			            new Point<>(97),
			            new Point<>(98),
			            new Point<>(99),
			            new Point<>(100)
			    );
			}
			""";

		java.util.Map<String, String> options = getCompilerOptions();
		options.put(CompilerOptions.OPTION_Compliance, CompilerOptions.VERSION_27);
		options.put(CompilerOptions.OPTION_Source, CompilerOptions.VERSION_27);
		options.put(CompilerOptions.OPTION_TargetPlatform, CompilerOptions.VERSION_27);

		final long budgetNanos = java.util.concurrent.TimeUnit.SECONDS.toNanos(7);
		final long start = System.nanoTime();
		long elapsedNanos;
		String measurement;
		try {
			runConformTest(new String[] { "X.java", source }, options);
		} finally {
			elapsedNanos = System.nanoTime() - start;
			measurement = "issue JDK8221301: 100 nested new Point<>() invocations, elapsed="
					+ java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(elapsedNanos)
					+ "ms, budget="
					+ java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(budgetNanos)
					+ "ms, withinBudget=" + (elapsedNanos <= budgetNanos);
			System.out.println(testClass().getSimpleName() + ": " + measurement);
		}
		assertTrue("Type inference exceeded the 7-second budget: " + measurement,
				elapsedNanos <= budgetNanos);
	}

	// https://github.com/eclipse-jdt/eclipse.jdt.core/issues/5921
	// passing the result of a non-generic method whose return type is one of many mutually
	// F-bounded type variables to a generic method must not walk every path of the bound graph
	public void testIssue5921_mutuallyFBoundedReturnType() {
		if (RUN_JAVAC || RUN_JAVAC_OPT_IN)
			return;

		final int n = 13; // ~84s without the fix (exponential in n), well under a second with it
		StringBuilder params = new StringBuilder();
		StringBuilder args = new StringBuilder();
		for (int i = 0; i < n; i++) {
			params.append(i == 0 ? "" : ", ").append('T').append(i);
			args.append(i == 0 ? "" : ", ").append('C').append(i);
		}
		StringBuilder source = new StringBuilder();
		source.append("public class X {\n");
		for (int i = 0; i < n; i++) {
			source.append("	interface I").append(i).append('<').append(params).append("> {}\n");
			source.append("	static class C").append(i).append(" implements I").append(i).append('<').append(args).append("> {}\n");
		}
		source.append("	interface Service<");
		for (int i = 0; i < n; i++)
			source.append(i == 0 ? "" : ", ").append('T').append(i).append(" extends I").append(i).append('<').append(params).append('>');
		source.append("> {\n");
		source.append("		T").append(n - 1).append(" findOne();\n");
		source.append("	}\n");
		source.append("	static <E> void check(E e) {}\n");
		source.append("	void test(Service<").append(args).append("> service) {\n");
		source.append("		check(service.findOne());\n");
		source.append("	}\n");
		source.append("}\n");

		final long budgetNanos = TimeUnit.SECONDS.toNanos(15);
		final long start = System.nanoTime();
		long elapsedNanos;
		String measurement;
		try {
			runConformTest(new String[] { "X.java", source.toString() });
		} finally {
			elapsedNanos = System.nanoTime() - start;
			measurement = "issue 5921: non-generic method returning one of " + n + " mutually F-bounded type variables, elapsed="
					+ TimeUnit.NANOSECONDS.toMillis(elapsedNanos)
					+ "ms, budget="
					+ TimeUnit.NANOSECONDS.toMillis(budgetNanos)
					+ "ms, withinBudget=" + (elapsedNanos <= budgetNanos);
			System.out.println(testClass().getSimpleName() + ": " + measurement);
		}
		assertTrue("Type inference exceeded the " + TimeUnit.NANOSECONDS.toSeconds(budgetNanos)
			+ "-second budget: " + measurement, elapsedNanos <= budgetNanos);
	}
}