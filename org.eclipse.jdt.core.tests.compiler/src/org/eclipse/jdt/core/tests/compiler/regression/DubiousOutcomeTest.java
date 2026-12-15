/*******************************************************************************
 * Copyright (c) 2024 GK Software SE, and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Stephan Herrmann - initial API and implementation
 *******************************************************************************/
package org.eclipse.jdt.core.tests.compiler.regression;

import junit.framework.Test;
import org.eclipse.jdt.core.tests.compiler.regression.AbstractRegressionTest.JavacTestOptions.DubiousOutcome;
import org.eclipse.jdt.internal.compiler.classfmt.ClassFileConstants;

/**
 * <b>README:</b> this class captures the actual outcome of examples where we doubt if the outcome is correct,
 * (e.g., because javac behaves differently). Still the current outcome is expected in tests, in order
 * to alert us when their behavior changes due to some other fix. If such change occurs, we should decide:
 * <ol>
 * <li>if the new outcome is worse, try to improve the code change
 * <li>if the new outcome is equally dubious, just change the test expectation
 * <li>if the new outcome is good, thus removing the doubt, then move the test to a 'regular' suite class
 * </ol>
 */
@RunJavac
public class DubiousOutcomeTest extends AbstractRegressionTest {

	static {
//		TESTS_NAMES = new String[] { "testGH1591" };
//		TESTS_NUMBERS = new int[] { 40, 41, 43, 45, 63, 64 };
//		TESTS_RANGE = new int[] { 11, -1 };
	}

	public DubiousOutcomeTest(String name) {
		super(name);
	}
	public static Class<?> testClass() {
		return DubiousOutcomeTest.class;
	}
	public static Test suite() {
		return buildMinimalComplianceTestSuite(testClass(), F_1_8);
	}

	public void testHohwille_20160104() {
		// see https://github.com/m-m-m/util/issues/166#issuecomment-168652351
		/* javac:
		 	CombinedInterface.java:9: error: reference to setValue is ambiguous
					setValue(Boolean.valueOf(value));
					^
			  both method setValue(Boolean) in TypedInterface and method setValue(V) in GenericInterface match
			  where V is a type-variable:
			    V extends Object declared in interface GenericInterface
			1 error
		 */
		Runner runner = new Runner();
		runner.testFiles = new String[] {
				"CombinedInterface.java",
				"""
				interface GenericInterface<V> {
					void setValue(V value);
				}
				interface TypedInterface {
					void setValue(Boolean value);
				}
				public interface CombinedInterface extends GenericInterface<Boolean>, TypedInterface {
					default void set(boolean value) {
						setValue(Boolean.valueOf(value));
					}
				}
				"""
			};
		runner.javacTestOptions = DubiousOutcome.JavacErrorsEclipseNone;
		runner.runConformTest();
	}

	public void testHohwille_20180606() {
		/* see https://github.com/m-m-m/util/issues/166#issuecomment-395133804
		  javac:
			GenericTest.java:3: error: type argument ? super B is not within bounds of type-variable B
				private final GenericTest<? super A, ? super B> parent;
				                                     ^
			  where B,A are type-variables:
			    B extends A declared in class GenericTest
			    A extends Object declared in class GenericTest
			GenericTest.java:5: error: type argument ? super B is not within bounds of type-variable B
				public GenericTest(GenericTest<? super A, ? super B> parent) {
				                                          ^
			  where B,A are type-variables:
			    B extends A declared in class GenericTest
			    A extends Object declared in class GenericTest
			2 errors
		 */
		Runner runner = new Runner();
		runner.testFiles = new String[] {
				"GenericTest.java",
				"""
				public class GenericTest<A, B extends A> {

					private final GenericTest<? super A, ? super B> parent;

					public GenericTest(GenericTest<? super A, ? super B> parent) {
						super();
						this.parent = parent;
					}
				}
				"""
			};
		runner.javacTestOptions = DubiousOutcome.JavacErrorsEclipseNone;
		runner.runConformTest();
	}
	public void testHohwille_20231104() {
		/* see https://github.com/m-m-m/util/issues/166#issuecomment-1793234294
		   and https://bugs.openjdk.org/browse/JDK-8319461
		   My reduction
		javac:
			PropertyFactoryManager.java:15: error: incompatible types: inference variable P#1 has incompatible bounds
					MyPropertyFactory factory = getRequiredFactory(propertyType, valueClass);
					                                              ^
			    equality constraints: P#2
			    upper bounds: WritableProperty<V#1>,ReadableProperty<V#1>
			  where P#1,V#1,P#2,V#2 are type-variables:
			    P#1 extends ReadableProperty<V#1> declared in method <V#1,P#1>getRequiredFactory(Class<P#1>,Class<V#1>)
			    V#1 extends Object declared in method <V#1,P#1>getRequiredFactory(Class<P#1>,Class<V#1>)
			    P#2 extends ReadableProperty<V#2> declared in method <V#2,P#2>create(Class<P#2>,Class<V#2>)
			    V#2 extends Object declared in method <V#2,P#2>create(Class<P#2>,Class<V#2>)
			PropertyFactoryManager.java:21: error: incompatible types: inference variable P#1 has incompatible bounds
					MyPropertyFactory factory = getRequiredFactory(propertyType, typeInfo.getValueClass());
					                                              ^
			    equality constraints: P#2
			    upper bounds: WritableProperty<V#1>,ReadableProperty<V#1>
			  where P#1,V#1,P#2,V#2 are type-variables:
			    P#1 extends ReadableProperty<V#1> declared in method <V#1,P#1>getRequiredFactory(Class<P#1>,Class<V#1>)
			    V#1 extends Object declared in method <V#1,P#1>getRequiredFactory(Class<P#1>,Class<V#1>)
			    P#2 extends ReadableProperty<V#2> declared in method <V#2,P#2>create(Class<P#2>,PropertyTypeInfo<V#2>)
			    V#2 extends Object declared in method <V#2,P#2>create(Class<P#2>,PropertyTypeInfo<V#2>)
			2 errors
		 */
		Runner runner = new Runner();
		runner.testFiles = new String[] {
				"PropertyFactoryManager.java",
				"""
				interface WritableObservableValue<V> { }
				interface ReadableProperty<V> { }
				interface WritableProperty<V> extends WritableObservableValue<V>, ReadableProperty<V> { }
				interface PropertyTypeInfo<V> {
					Class<V> getValueClass();
				}
				interface MyPropertyFactory<V, P extends WritableProperty<V>> {
					<P2 extends ReadableProperty<V>> P2 create(PropertyTypeInfo<V> typeInfo);
				}

				public interface PropertyFactoryManager {
					@SuppressWarnings({ "rawtypes" })
					default <V, P extends ReadableProperty<V>> MyPropertyFactory create(Class<P> propertyType, Class<V> valueClass) {
						// https://github.com/m-m-m/util/issues/166
						MyPropertyFactory factory = getRequiredFactory(propertyType, valueClass);
						return factory;
					}
					@SuppressWarnings({ "rawtypes", "unchecked" })
					default <V, P extends ReadableProperty<V>> P create(Class<P> propertyType, PropertyTypeInfo<V> typeInfo) {
						// https://github.com/m-m-m/util/issues/166
						MyPropertyFactory factory = getRequiredFactory(propertyType, typeInfo.getValueClass());
						return (P) factory.create(typeInfo);
					}

					default <V, P extends ReadableProperty<V>> MyPropertyFactory<V, ? extends P> getRequiredFactory(
							Class<P> propertyType, Class<V> valueType) {
						return null;
					}
				}
				"""
			};
		runner.javacTestOptions = DubiousOutcome.JDK8319461;
		runner.runConformTest();
	}
	public void testJDK8319461() {
		/* Hohwille's reduction of the above
			javac (the warning is irrelevant, could be easily avoided:
			JDK8319461.java:3: warning: [rawtypes] found raw type: Factory
					Factory factory = getFactory(propertyType, valueClass);
					^
			  missing type arguments for generic class Factory<V,P>
			  where V,P are type-variables:
			    V extends Object declared in interface Factory
			    P extends WritableProperty<V> declared in interface Factory
			JDK8319461.java:3: error: incompatible types: inference variable P#1 has incompatible bounds
					Factory factory = getFactory(propertyType, valueClass);
					                            ^
			    equality constraints: P#2
			    upper bounds: WritableProperty<V#1>,ReadableProperty<V#1>
			  where P#1,V#1,P#2,V#2 are type-variables:
			    P#1 extends ReadableProperty<V#1> declared in method <V#1,P#1>getFactory(Class<P#1>,Class<V#1>)
			    V#1 extends Object declared in method <V#1,P#1>getFactory(Class<P#1>,Class<V#1>)
			    P#2 extends ReadableProperty<V#2> declared in method <V#2,P#2>create(Class<P#2>,Class<V#2>,String)
			    V#2 extends Object declared in method <V#2,P#2>create(Class<P#2>,Class<V#2>,String)
			1 error
			1 warning
		 */
		Runner runner = new Runner();
		runner.testFiles = new String[] {
				"JDK8319461.java",
				"""
				public class JDK8319461 {
					public <V, P extends ReadableProperty<V>> P create(Class<P> propertyType, Class<V> valueClass, String name) {
						Factory factory = getFactory(propertyType, valueClass);
						return null;
					}
					public <V, P extends ReadableProperty<V>> Factory<V, ? extends P> getFactory(Class<P> propertyType, Class<V> valueType) {
						Factory<V, ? extends P> factory = null;
						return factory;
					}
					public interface ReadableProperty<V> { }
					public interface WritableProperty<V> extends ReadableProperty<V> { }
					public interface Factory<V, P extends WritableProperty<V>> { }
				}
				"""
			};
		runner.javacTestOptions = DubiousOutcome.JDK8319461;
		runner.runConformTest();
	}

	public void testGH4226() {
		Runner runner = new Runner();
		runner.testFiles = new String[] {
			"NumberGenerator.java",
			"""
			interface Culprit {}

			class EntityInfo<E extends NumberGenerator<?> & Culprit> {}

			class NumberGenerator<N extends Number> implements NumberSupplier<N> {

				@Override
				public N getNumber() {
					return null;
				}
			}

			interface NumberSupplier<N extends Number>  {

				N getNumber();
			}
			"""
		};
		runner.javacTestOptions = DubiousOutcome.JDK8364144;
		runner.runConformTest();
	}
	public void testGH4263() {
		Runner runner = new Runner();
		runner.testFiles = new String[] {
				"X.java",
				"""
				class AClass<T> {
					AClass(T t) {}
				}
				interface I<T> {}
				class Concrete<T> implements I<T> {}
				public class X {
					public static void main(String args[]) {
						foo(new AClass<I<? super Integer>>(new Concrete<java.io.Serializable>()));
					}
					static <T extends I<? super String>> String foo(AClass<? super T> ac) {
						return "foo";
					}
				}
				"""
			};
		runner.javacTestOptions = DubiousOutcome.JavacErrorsEclipseNone;
		runner.runConformTest();
	}
	public void testGH5368() {
		// javac is to be fixed via https://bugs.openjdk.org/browse/JDK-8386318
		// ecj shows the same result, likely for different reasons, though.
		runConformTest(new String[] {
			"Pair.java",
			"""
			public class Pair<A,B>{
				A left;
				B right;
				static <X,Y> Pair<X,Y> change(Pair<X,Y> a){ return a;}

				static <A> Pair<A,?> left(Pair<A,Integer> p){return p;}

				public static void main(String[] args){
					Pair<Object,Integer> p1 = new Pair<Object,Integer>();
					p1.left = "1";
					p1.right = 2;
					Pair<Object,Object> p = change(left(p1));
					p.right = p.left;
					try {
						System.out.println(p1.right + p1.right);
					} catch (ClassCastException cce) {
						System.out.print("CCE");
					}
				}
			}
			"""
		},
		"CCE");
	}
	public void testJDK8384096() {
		if (this.complianceLevel < ClassFileConstants.JDK16)
			return; // uses instanceof pattern
		runConformTest(new String[] {
			"InnerOwnerUnsoundSmall.java",
			"""
			 interface A<X> {}

			  public class InnerOwnerUnsoundSmall {
			      static class O<T> {
			          T t;

			          O(T t) {
			              this.t = t;
			          }

			          class N<U> implements A<U> {
			              T get() {
			                  return t;
			              }
			          }

			          T test(A<T> a) {
			              if (a instanceof N<?> n) {
			                  return n.get();
			              }
			              return null;
			          }
			      }

			      public static void main(String[] args) {
			          O<String> os = new O<>("not an Integer");
			          O<Integer> oi = new O<>(1);

			          A<Integer> a = os.new N<Integer>();
			          try {
			              Integer i = oi.test(a);
			          } catch (ClassCastException dubious) {
			              System.out.print("dubious");
			          }
			      }
			  }
			"""
			},
			"dubious");
	}
	public void testGH5583() {
		Runner runner = new Runner();
		runner.testFiles = new String[] {
				"X.java",
				"""
				import java.util.*;
				public class X {
					@SafeVarargs static <T> T[] pair(T... a) { return a; }
					static <E> List<E> list(E[] e) { return new ArrayList<>(Arrays.asList(e)); }
					public static void main(String[] args) {
						List<? super Integer> numbers = new ArrayList<Number>();
						List<? super Integer> objects = new ArrayList<Object>();
						List<? super Integer>[] direct = pair(numbers, objects);
						List<List<? super Integer>> nested = list(pair(numbers, objects));
						direct[0].add(1);
						nested.get(1).add(2);
						System.out.println(nested);
					}
				}
				"""
			};
		runner.expectedOutputString = "[[1], [2]]";
		runner.javacTestOptions = DubiousOutcome.JavacErrorsEclipseNone;
		runner.runConformTest();
	}
}
