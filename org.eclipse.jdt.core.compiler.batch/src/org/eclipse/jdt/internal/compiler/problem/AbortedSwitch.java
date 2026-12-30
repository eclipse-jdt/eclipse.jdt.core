/*******************************************************************************
* Copyright (c) 2026 Advantest Europe GmbH and others.
*
* This program and the accompanying materials
* are made available under the terms of the Eclipse Public License 2.0
* which accompanies this distribution, and is available at
* https://www.eclipse.org/legal/epl-2.0/
*
* SPDX-License-Identifier: EPL-2.0
*
* Contributors:
*     Srikanth Sankaran - initial implementation
*******************************************************************************/
package org.eclipse.jdt.internal.compiler.problem;

import org.eclipse.jdt.internal.compiler.ast.SwitchExpression;

public class AbortedSwitch extends AbortCompilation {

	private static final long serialVersionUID = -1480267398969840003L; // backward compatible

	public SwitchExpression expression;

	public AbortedSwitch(SwitchExpression expression) {
		this.expression = expression;
	}
}
