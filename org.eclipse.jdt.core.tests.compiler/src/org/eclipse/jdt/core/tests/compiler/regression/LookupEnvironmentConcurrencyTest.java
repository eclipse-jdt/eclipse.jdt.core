/*******************************************************************************
 * Copyright (c) 2026 Andrey Loskutov (loskutov@gmx.de) and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.jdt.core.tests.compiler.regression;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import org.eclipse.jdt.core.tests.util.AbstractCompilerTest;
import org.eclipse.jdt.internal.compiler.CompilationResult;
import org.eclipse.jdt.internal.compiler.ast.CompilationUnitDeclaration;
import org.eclipse.jdt.internal.compiler.ast.TypeDeclaration;
import org.eclipse.jdt.internal.compiler.batch.CompilationUnit;
import org.eclipse.jdt.internal.compiler.env.AccessRestriction;
import org.eclipse.jdt.internal.compiler.env.IBinaryType;
import org.eclipse.jdt.internal.compiler.env.ICompilationUnit;
import org.eclipse.jdt.internal.compiler.env.INameEnvironment;
import org.eclipse.jdt.internal.compiler.env.ISourceType;
import org.eclipse.jdt.internal.compiler.env.NameEnvironmentAnswer;
import org.eclipse.jdt.internal.compiler.impl.CompilerOptions;
import org.eclipse.jdt.internal.compiler.impl.ITypeRequestor;
import org.eclipse.jdt.internal.compiler.lookup.ClassScope;
import org.eclipse.jdt.internal.compiler.lookup.CompilationUnitScope;
import org.eclipse.jdt.internal.compiler.lookup.LookupEnvironment;
import org.eclipse.jdt.internal.compiler.lookup.PackageBinding;
import org.eclipse.jdt.internal.compiler.lookup.SourceTypeBinding;

/**
 * Regression tests for concurrent use of a single {@link LookupEnvironment}, as it happens e.g. when
 * bindings of several DOM ASTs sharing the same environment are resolved from different threads.
 */
public class LookupEnvironmentConcurrencyTest extends AbstractCompilerTest {

	private static final char[][] LOOKED_UP_TYPE = new char[][] { "Missing".toCharArray() };
	private static final int THREAD_COUNT = 8;
	private static final int ITERATIONS = 2000;
	private static final long TIMEOUT_SECONDS = 60;

	public LookupEnvironmentConcurrencyTest(String name) {
		super(name);
	}

	/**
	 * The "resolving super type" state set up by one thread must not be visible to another thread.
	 */
	public void testSuperTypeLookupStateIsThreadConfined() throws Exception {
		LookupEnvironment environment = new LookupEnvironment(new TypeRequestor(), new CompilerOptions(), null, new NameEnvironment());
		SourceTypeBinding typeA = createSourceType(environment, "A");
		SourceTypeBinding typeB = createSourceType(environment, "B");

		boolean previousA = environment.enterSuperTypeLookup(typeA);
		assertFalse("Unexpected initial state", previousA);
		try {
			boolean[] previousB = new boolean[1];
			Throwable[] error = new Throwable[1];
			Thread other = new Thread(() -> {
				try {
					previousB[0] = environment.enterSuperTypeLookup(typeB);
					environment.exitSuperTypeLookup(previousB[0]);
				} catch (Throwable t) {
					error[0] = t;
				}
			}, "LookupEnvironmentConcurrencyTest-other");
			other.start();
			other.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
			assertFalse("Thread did not terminate", other.isAlive());
			if (error[0] != null)
				throw new AssertionError("Unexpected error in other thread", error[0]);
			assertFalse("Other thread must not observe super type lookup of this thread", previousB[0]);

			// state of this thread must not have been changed by the other thread:
			boolean nested = environment.enterSuperTypeLookup(typeA);
			environment.exitSuperTypeLookup(nested);
			assertTrue("Super type lookup state of this thread was lost", nested);
		} finally {
			environment.exitSuperTypeLookup(previousA);
		}
	}

	/**
	 * Many threads concurrently connecting type hierarchies and performing nested type lookups
	 * (which stash and restore the hierarchy connection state) must neither fail nor interfere with each other.
	 */
	public void testConcurrentNestedLookups() throws Exception {
		TypeRequestor requestor = new TypeRequestor();
		LookupEnvironment environment = new LookupEnvironment(requestor, new CompilerOptions(), null, new NameEnvironment());
		requestor.environment = environment;

		Queue<Throwable> errors = new ConcurrentLinkedQueue<>();
		CyclicBarrier startBarrier = new CyclicBarrier(THREAD_COUNT);
		Thread[] threads = new Thread[THREAD_COUNT];
		for (int i = 0; i < THREAD_COUNT; i++) {
			SourceTypeBinding type = createSourceType(environment, "T" + i);
			threads[i] = new Thread(() -> {
				try {
					requestor.currentType.set(type);
					startBarrier.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
					for (int n = 0; n < ITERATIONS && errors.isEmpty(); n++) {
						boolean previous = environment.enterSuperTypeLookup(type);
						try {
							if (previous)
								throw new AssertionError("Observed foreign super type lookup state before connecting " + type.debugName()); //$NON-NLS-1$
							// nested lookup stashes & restores the hierarchy connection state, see TypeRequestor.accept(..):
							environment.askForType(LOOKED_UP_TYPE, environment.UnNamedModule);
							boolean nested = environment.enterSuperTypeLookup(type);
							environment.exitSuperTypeLookup(nested);
							if (!nested)
								throw new AssertionError("Super type lookup state not restored after nested lookup for " + type.debugName()); //$NON-NLS-1$
						} finally {
							environment.exitSuperTypeLookup(previous);
						}
					}
				} catch (Throwable t) {
					errors.add(t);
				}
			}, "LookupEnvironmentConcurrencyTest-" + i); //$NON-NLS-1$
		}
		for (Thread thread : threads)
			thread.start();
		for (Thread thread : threads) {
			thread.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
			assertFalse("Thread did not terminate: " + thread.getName(), thread.isAlive()); //$NON-NLS-1$
		}
		if (!errors.isEmpty()) {
			AssertionError failure = new AssertionError(errors.size() + " thread(s) failed, first failure: " + errors.peek()); //$NON-NLS-1$
			failure.initCause(errors.peek());
			throw failure;
		}
	}

	private static SourceTypeBinding createSourceType(LookupEnvironment environment, String name) {
		CompilationResult result = new CompilationResult((name + ".java").toCharArray(), 0, 1, 0); //$NON-NLS-1$
		CompilationUnitDeclaration unit = new CompilationUnitDeclaration(null, result, 0);
		TypeDeclaration declaration = new TypeDeclaration(result);
		declaration.name = name.toCharArray();
		ClassScope scope = new ClassScope(new CompilationUnitScope(unit, environment), declaration);
		return new SourceTypeBinding(new char[][] { declaration.name }, environment.defaultPackage, scope);
	}

	/** Answers a compilation unit for any requested type, causing {@link LookupEnvironment} to perform a nested lookup. */
	private static class NameEnvironment implements INameEnvironment {
		@Override
		public NameEnvironmentAnswer findType(char[][] compoundTypeName) {
			ICompilationUnit unit = new CompilationUnit("class Missing {}".toCharArray(), "Missing.java", null); //$NON-NLS-1$ //$NON-NLS-2$
			return new NameEnvironmentAnswer(unit, null);
		}
		@Override
		public NameEnvironmentAnswer findType(char[] typeName, char[][] packageName) {
			return null;
		}
		@Override
		public boolean isPackage(char[][] parentPackageName, char[] packageName) {
			return false;
		}
		@Override
		public void cleanup() {
			// nothing
		}
	}

	/**
	 * Invoked by {@link LookupEnvironment} while the hierarchy connection state is stashed;
	 * verifies that the current thread sees a clean state, unaffected by other threads.
	 */
	private static class TypeRequestor implements ITypeRequestor {
		LookupEnvironment environment;
		final ThreadLocal<SourceTypeBinding> currentType = new ThreadLocal<>();

		@Override
		public void accept(ICompilationUnit unit, AccessRestriction accessRestriction) {
			SourceTypeBinding type = this.currentType.get();
			if (this.environment == null || type == null)
				return;
			boolean previous = this.environment.enterSuperTypeLookup(type);
			this.environment.exitSuperTypeLookup(previous);
			if (previous)
				throw new AssertionError("Nested lookup observed foreign super type lookup state for " + type.debugName()); //$NON-NLS-1$
		}
		@Override
		public void accept(IBinaryType binaryType, PackageBinding packageBinding, AccessRestriction accessRestriction) {
			// not used
		}
		@Override
		public void accept(ISourceType[] sourceType, PackageBinding packageBinding, AccessRestriction accessRestriction) {
			// not used
		}
	}
}
