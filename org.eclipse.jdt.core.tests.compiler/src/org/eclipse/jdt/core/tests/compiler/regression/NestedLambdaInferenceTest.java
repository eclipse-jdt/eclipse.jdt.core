/*******************************************************************************
 * Copyright (c) 2026 François Martin and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     François Martin - initial API and implementation
 *******************************************************************************/
package org.eclipse.jdt.core.tests.compiler.regression;

import junit.framework.Test;
import org.eclipse.jdt.internal.compiler.classfmt.ClassFileConstants;

public class NestedLambdaInferenceTest extends AbstractRegressionTest {
	private static final int NESTING_DEPTH = 24;

	static {
//		TESTS_NAMES = new String[] { "testLocalResult" };
	}

	public NestedLambdaInferenceTest(String name) {
		super(name);
	}

	public static Test suite() {
		return buildMinimalComplianceTestSuite(NestedLambdaInferenceTest.class, F_1_8);
	}

	// https://github.com/eclipse-jdt/eclipse.jdt.core/issues/5206
	public void testIssue5206GenericRouteChain() {
		runNestedLambdaTest("GenericRouteChain", """
			<V extends Red> V route(Red marker, Work<V> work) { return null; }
			<V extends Blue> V route(Blue marker, Work<V> work) { return null; }
			<V extends Green> V route(Green marker, Work<V> work) { return null; }
			<V extends Gold> V route(Gold marker, Work<V> work) { return null; }
			<V> V route(Object marker, Work<V> work) { return null; }

			<V extends Red> V select(Red marker, Work<V> work) { return null; }
			<V extends Blue> V select(Blue marker, Work<V> work) { return null; }
			<V extends Green> V select(Green marker, Work<V> work) { return null; }
			<V extends Gold> V select(Gold marker, Work<V> work) { return null; }
			<V> V select(Object marker, Work<V> work) { return null; }
			""");
	}

	// https://github.com/eclipse-jdt/eclipse.jdt.core/issues/5206
	public void testIssue5206ConcreteRouteChain() {
		runNestedLambdaTest("ConcreteRouteChain", """
			String route(Red marker, Work<Red> work) { return ""; }
			String route(Blue marker, Work<Blue> work) { return ""; }
			String route(Green marker, Work<Green> work) { return ""; }
			String route(Gold marker, Work<Gold> work) { return ""; }
			String route(Object marker, Work<String> work) { return ""; }

			String select(Red marker, Work<Red> work) { return ""; }
			String select(Blue marker, Work<Blue> work) { return ""; }
			String select(Green marker, Work<Green> work) { return ""; }
			String select(Gold marker, Work<Gold> work) { return ""; }
			String select(Object marker, Work<String> work) { return ""; }
			""");
	}

	// https://github.com/eclipse-jdt/eclipse.jdt.core/issues/5206
	public void testIssue5206InterleavedParameterizedLambdas() {
		this.runConformTest(new String[] {
			"InterleavedLambdas.java",
			"""
			public class InterleavedLambdas {
			    interface Producer<T> {
			        T produce();
			    }
			    interface Mapper<T, R> {
			        R map(T value);
			    }

			    static <T> T produce(Producer<T> producer) {
			        return producer.produce();
			    }
			    static <T, R> R map(T value, Mapper<T, R> mapper) {
			        return mapper.map(value);
			    }

			    public static void main(String[] args) {
			        String result = produce(() ->
			            map("left", left ->
			                produce(() ->
			                    map(7, number -> left + number)))
			            + produce(() -> "!"));
			        System.out.print(result);
			    }
			}
			"""
		},
		"left7!");
	}

	// https://github.com/eclipse-jdt/eclipse.jdt.core/pull/5882
	public void testNestedLambdaInOverloadedMethod() {
		this.runConformTest(new String[] {
			"X.java",
			"""
			import java.util.function.Function;
			import java.util.function.Supplier;
			public class X {
			    static <R> R get(Supplier<R> s) { return s.get(); }
			    static <R> R pick(Function<Integer, R> f, Integer tag) { return f.apply(42); }
			    static <R> R pick(Function<String, R> f, int tag) { return f.apply("ok"); }
			    public static void main(String[] args) {
			        String value = pick(x -> get(() -> x), 1);
			        System.out.print(value);
			    }
			}
			"""
		},
		"ok");
	}

	public void testNestedLambdaInLocalGenericMethodAcrossOverloads() {
		this.runConformTest(new String[] {
			"X.java",
			"""
			import java.util.function.Function;
			import java.util.function.Supplier;
			public class X {
			    static <R> R get(Supplier<R> s) { return s.get(); }
			    static <R> R pick(Function<String, R> f, Integer tag) { return f.apply("wrong"); }
			    static <R> R pick(Function<String, R> f, int tag) { return f.apply("ok"); }
			    public static void main(String[] args) {
			        String value = pick(x -> {
			            class Local {
			                <T> T id(T t) { return get(() -> t); }
			            }
			            return new Local().id(x);
			        }, 1);
			        System.out.print(value);
			    }
			}
			"""
		},
		"ok");
	}

	// https://github.com/eclipse-jdt/eclipse.jdt.core/pull/5882
	public void testNestedLambdaInOverloadedConstructor() {
		this.runConformTest(new String[] {
			"X.java",
			"""
			import java.util.function.Function;
			import java.util.function.Supplier;
			public class X {
			    final Object value;
			    <R> X(Function<Integer, R> f, Integer tag) { this.value = f.apply(42); }
			    <R> X(Function<String, R> f, int tag) { this.value = f.apply("ok"); }
			    static <R> R get(Supplier<R> s) { return s.get(); }
			    public static void main(String[] args) {
			        System.out.print(new X(x -> get(() -> x), 1).value);
			    }
			}
			"""
		},
		"ok");
	}

	public void testNestedLambdaInOverloadedDiamondConstructor() {
		this.runConformTest(new String[] {
			"X.java",
			"""
			import java.util.function.Function;
			import java.util.function.Supplier;
			public class X {
			    static class Box<R> {
			        final R value;
			        Box(Function<Integer, R> f, Integer tag) { this.value = f.apply(42); }
			        Box(Function<String, R> f, int tag) { this.value = f.apply("ok"); }
			    }
			    static <R> R get(Supplier<R> s) { return s.get(); }
			    public static void main(String[] args) {
			        Box<String> box = new Box<>(x -> get(() -> x), 1);
			        System.out.print(box.value);
			    }
			}
			"""
		},
		"ok");
	}

	public void testNestedLambdaAcrossStaticImports() {
		this.runConformTest(new String[] {
			"p/X.java",
			"""
			package p;
			import static p.A.pick;
			import static p.B.pick;
			import java.util.function.Function;
			import java.util.function.Supplier;
			public class X {
			    static <R> R get(Supplier<R> s) { return s.get(); }
			    public static void main(String[] args) {
			        String value = pick(x -> get(() -> x), 1);
			        System.out.print(value);
			    }
			}
			class A {
			    static <R> R pick(Function<Integer, R> f, Integer tag) { return f.apply(42); }
			}
			class B {
			    static <R> R pick(Function<String, R> f, int tag) { return f.apply("ok"); }
			}
			"""
		},
		"ok");
	}

	public void testNestedLambdaAcrossInheritedOverloads() {
		this.runConformTest(new String[] {
			"X.java",
			"""
			import java.util.function.Function;
			import java.util.function.Supplier;
			public class X implements A, B {
			    static <R> R get(Supplier<R> s) { return s.get(); }
			    public static void main(String[] args) {
			        String value = new X().pick(x -> get(() -> x), 1);
			        System.out.print(value);
			    }
			}
			interface A {
			    default <R> R pick(Function<Integer, R> f, Integer tag) { return f.apply(42); }
			}
			interface B {
			    default <R> R pick(Function<String, R> f, int tag) { return f.apply("ok"); }
			}
			"""
		},
		"ok");
	}

	public void testNestedLambdaInLocalGenericMethod() {
		this.runConformTest(new String[] {
			"X.java",
			"""
			import java.util.function.Function;
			import java.util.function.Supplier;
			public class X {
			    static <R> R get(Supplier<R> s) { return s.get(); }
			    static <R> R pick(Function<String, R> f) { return f.apply("ok"); }
			    public static void main(String[] args) {
			        String value = pick(x -> {
			            class Local {
			                <T> T id(T t) { return get(() -> t); }
			            }
			            return new Local().id(x);
			        });
			        System.out.print(value);
			    }
			}
			"""
		},
		"ok");
	}

	public void testNestedLambdaReturningLocalClass() {
		this.runConformTest(new String[] {
			"X.java",
			"""
			import java.util.function.Function;
			import java.util.function.Supplier;
			public class X {
			    static <R> R get(Supplier<R> s) { return s.get(); }
			    static <R> R pick(Function<String, R> f) { return f.apply("ok"); }
			    public static void main(String[] args) {
			        String value = pick(x -> {
			            class Local { String value() { return x; } }
			            return get(() -> new Local()).value();
			        });
			        System.out.print(value);
			    }
			}
			"""
		},
		"ok");
	}

	public void testLocalResult() {
		if (this.complianceLevel < ClassFileConstants.JDK10)
			return; // uses 'var' typed local
		runConformTest(new String[] {
			"LocalResult.java",
			"""
			import java.util.function.Function;
			import java.util.function.Supplier;

			public class LocalResult {
			    static <T> T get(Supplier<T> s) { return s.get(); }
			    static <T> T map(Function<String, T> f) { return f.apply("ok"); }
			    static <T> T pick(Supplier<T> s, int tag) { return s.get(); }
			    static <T> T pick(Supplier<T> s, Integer tag) { throw new AssertionError(); }

			    public static void main(String[] args) {
			        String result = pick(() -> {
			            var first = map(x -> {
			                class Local { String text() { return x; } }
			                return new Local();
			            });
			            return get(() -> first).text();
			        }, 1);
			        System.out.print(result);
			    }
			}
			"""
			},
			"ok");
	}

	public void testNestedLambdaReturnsAnonymousListElement() {
		if (this.complianceLevel < ClassFileConstants.JDK10)
			return;
		runConformTest(new String[] {
			"X.java",
			"""
			import java.util.List;
			import java.util.function.Function;
			import java.util.function.Supplier;

			public class X {
			    static <T> T get(Supplier<T> s) { return s.get(); }
			    static <T> T map(Function<String, T> f) { return f.apply("ok"); }

			    public static void main(String[] args) {
			        String result = map(x -> {
			            var items = List.of(new Object() {
			                String text() { return x; }
			            });
			            return get(() -> items.get(0)).text();
			        });
			        System.out.print(result);
			    }
			}
			"""
		}, "ok");
	}

	private void runNestedLambdaTest(String className, String overloads) {
		this.runConformTest(new String[] {
			className + ".java",
			"""
			class %s {
			    interface Work<V> {
			        V perform();
			    }
			    static final Work<String> TERMINAL = null;

			    void test() {
			        %s;
			    }
			    static class Red { }
			    static class Blue { }
			    static class Green { }
			    static class Gold { }
			%s
			}
			""".formatted(className, createNestedInvocation(), overloads.indent(4).stripTrailing())
		});
	}

	private static String createNestedInvocation() {
		String invocation = "route(null, TERMINAL)";
		for (int level = 1; level < NESTING_DEPTH; level++) {
			String selector = level % 2 == 0 ? "route" : "select";
			invocation = selector + "(null, () -> " + invocation + ")";
		}
		return invocation;
	}
}
