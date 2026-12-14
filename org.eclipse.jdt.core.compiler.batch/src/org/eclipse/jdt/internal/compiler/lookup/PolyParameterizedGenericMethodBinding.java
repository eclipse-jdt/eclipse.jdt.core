/*******************************************************************************
 * Copyright (c) 2014, 2015 IBM Corporation and others.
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
package org.eclipse.jdt.internal.compiler.lookup;

public class PolyParameterizedGenericMethodBinding extends ParameterizedGenericMethodBinding { // confused citizen.

	public boolean hasOverloads;

	private final ParameterizedGenericMethodBinding wrappedBinding;
	public PolyParameterizedGenericMethodBinding(ParameterizedGenericMethodBinding applicableMethod) {
		super(applicableMethod.originalMethod, applicableMethod.typeArguments, applicableMethod.environment, applicableMethod.inferredWithUncheckedConversion, false,  applicableMethod.targetType);
		this.wrappedBinding = applicableMethod;
	}

	@Override
	public boolean equals(Object other) {
		if (other instanceof PolyParameterizedGenericMethodBinding) {
			PolyParameterizedGenericMethodBinding ppgmb = (PolyParameterizedGenericMethodBinding)other;
			return this.wrappedBinding.equals(ppgmb.wrappedBinding);
		}
		return false;
	}

	@Override
	public boolean isIsomorphicWith(MethodBinding that) {
		if (that instanceof PolyParameterizedGenericMethodBinding thatPpgmb) {
			if (this.wrappedBinding.isIsomorphicWith(thatPpgmb.wrappedBinding))
				return true;
			MethodBinding thisOriginal = this.wrappedBinding.original();
			MethodBinding thatOriginal = thatPpgmb.wrappedBinding.original();
			if (thisOriginal.isIsomorphicWith(thatOriginal))
				return true;
			if (thisOriginal instanceof SyntheticFactoryMethodBinding thisFactory && thatOriginal instanceof SyntheticFactoryMethodBinding thatFactory)
				return thisFactory.getConstructor().isIsomorphicWith(thatFactory.getConstructor());
		}
		return false;
	}

	@Override
	public int hashCode() {
		return this.wrappedBinding.hashCode();
	}
}
