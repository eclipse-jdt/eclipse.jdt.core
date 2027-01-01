/*******************************************************************************
 * Copyright (c) 2027 Jeen Broekstra and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Jeen Broekstra - initial API and implementation
 *******************************************************************************/
package org.eclipse.jdt.internal.compiler.lookup;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.eclipse.jdt.internal.compiler.ast.Expression;
import org.eclipse.jdt.internal.compiler.ast.Invocation;

/**
 * Not in JLS, see https://github.com/eclipse-jdt/eclipse.jdt.core/issues/5763
 * <p>
 * Inference may fail for an invocation like {@code two(i, one(s))}, where {@code one} is generic and returns a type
 * with wildcards, although {@code var v = one(s); two(i, v);} is accepted. Javac accepts both.
 * If no method is applicable, the lookup is repeated with each such argument treated like the variable {@code v}:
 * it is inferred without regard to the outer invocation, and contributes its captured type.
 * </p>
 * <p>
 * This is a fallback only, hence it does not affect which method is selected where the regular lookup succeeds.
 * </p>
 * One instance exists per compilation unit.
 */
class StandaloneInvocations {

	/** Are we in the fallback, or completing the inference of an invocation that needed it? */
	private boolean active;
	/** Did the current regular lookup see a nested invocation which the fallback would treat differently? */
	private boolean applicable;

	/** Invocations for which only the fallback found a method. */
	private final Set<InvocationSite> outerInvocations = Collections.newSetFromMap(new IdentityHashMap<>());
	/** Nested invocations with the method resulting from standalone inference. */
	private final Map<Invocation, MethodBinding> methods = new IdentityHashMap<>();
	/** Captured types of nested invocations. Each invocation is captured only once, as captures are never the same. */
	private final Map<Invocation, TypeBinding> capturedTypes = new IdentityHashMap<>();

	/** Perform the given lookup, and repeat it using the fallback if no method is applicable. */
	MethodBinding lookup(InvocationSite site, Supplier<MethodBinding> lookup) {
		boolean wasActive = this.active;
		boolean wasApplicable = this.applicable;
		try {
			this.active = false;
			this.applicable = false;
			MethodBinding method = lookup.get();
			if (!this.applicable || !isInferenceFailure(method))
				return method;
			this.active = true;
			MethodBinding fallback = lookup.get();
			if (fallback == null || !fallback.isValidBinding())
				return method; // report the original problem
			this.outerInvocations.add(site);
			return fallback;
		} finally {
			this.active = wasActive;
			this.applicable = wasApplicable;
		}
	}

	private static boolean isInferenceFailure(MethodBinding method) {
		if (method == null)
			return true;
		int problemId = method.problemId();
		return problemId == ProblemReasons.NotFound || problemId == ProblemReasons.InvocationTypeInferenceFailure;
	}

	/** Perform the given inference for an invocation, using the fallback if that was needed to find its method. */
	MethodBinding infer(InvocationSite site, Supplier<MethodBinding> inference) {
		boolean wasActive = this.active;
		this.active |= this.outerInvocations.contains(site);
		try {
			return inference.get();
		} finally {
			this.active = wasActive;
		}
	}

	boolean isActive() {
		return this.active;
	}

	void markApplicable() {
		this.applicable = true;
	}

	/**
	 * Infer a nested invocation without regard to the outer invocation.
	 * @param previousMethod result of inferring the nested invocation when it was resolved
	 */
	MethodBinding inferMethod(Invocation invocation, MethodBinding previousMethod, TypeBinding[] argumentTypes,
			Scope scope) {
		MethodBinding method = this.methods.get(invocation);
		if (method == null) {
			TypeBinding[] types = argumentTypes.clone();
			for (int i = 0; i < types.length; i++) {
				if (types[i] == null) // functional expressions are not resolved yet
					types[i] = new PolyTypeBinding(invocation.arguments()[i]);
			}
			method = ParameterizedGenericMethodBinding.computeCompatibleMethod18(
					previousMethod.shallowOriginal(), types, scope, invocation);
			if (method == null || !method.isValidBinding())
				method = previousMethod;
			this.methods.put(invocation, method);
		}
		return method;
	}

	TypeBinding capturedType(Invocation invocation, MethodBinding method, Scope scope) {
		return this.capturedTypes.computeIfAbsent(invocation, i -> {
			Expression expression = (Expression) i;
			return method.returnType.capture(scope, expression.sourceStart, expression.sourceEnd);
		});
	}
}
