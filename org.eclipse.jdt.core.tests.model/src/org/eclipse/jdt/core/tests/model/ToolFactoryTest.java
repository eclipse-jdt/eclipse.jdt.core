/*******************************************************************************
 * Copyright (c) 2026 Andrey Loskutov <loskutov@gmx.de>.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Andrey Loskutov <loskutov@gmx.de> - initial API and implementation
 *******************************************************************************/
package org.eclipse.jdt.core.tests.model;

import java.util.Hashtable;
import junit.framework.Test;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.ToolFactory;
import org.eclipse.jdt.core.compiler.IScanner;
import org.eclipse.jdt.core.compiler.ITerminalSymbols;
import org.eclipse.jdt.core.compiler.InvalidInputException;

public class ToolFactoryTest extends AbstractJavaModelTests {

	public ToolFactoryTest(String name) {
		super(name);
	}

	public static Test suite() {
		return buildModelTestSuite(ToolFactoryTest.class);
	}

	/**
	 * Tests if the scanner created without explicit compliance options, can process Java 25 sources
	 * if the workspace default compliance is set to Java 25.
	 * See https://github.com/eclipse-jdt/eclipse.jdt.ui/issues/3398.
	 */
	public void testCreateScanner() throws InvalidInputException {
		String s =
				"public class X {\n" +
				"    String s = \"\"\"\n" +
				"        \\s\n" + // "\s" confuses scanner if using 1.8 as source but 25 as compiler compliance
				"    \"\"\";\n" +
				"}";
		Hashtable<String, String> oldOptions = JavaCore.getOptions();
		Hashtable<String, String> options = new Hashtable<>(oldOptions);
		options.put(JavaCore.COMPILER_COMPLIANCE, JavaCore.VERSION_25);
		// first set wrong version to see https://github.com/eclipse-jdt/eclipse.jdt.ui/issues/3398 problem
		options.put(JavaCore.COMPILER_SOURCE, JavaCore.VERSION_1_8);
		JavaCore.setOptions(options);
		try {
			IScanner scanner = ToolFactory.createScanner(true, false, false, false);
			scanner.setSource(s.toCharArray());
			try {
				do {
					// nothing
				} while (scanner.getNextToken() != ITerminalSymbols.TokenNameEOF);
				fail("Source should not be accepted");
			} catch (InvalidInputException e) {
				// expected: with Java 8 source we can't scan "\s" inside text blocks.
				// Actually we shouldn't accept """ either :-(.
			}
			// Now set expected (matching) version so default source and compiler compliance are in sync
			options.put(JavaCore.COMPILER_SOURCE, JavaCore.VERSION_25);
			JavaCore.setOptions(options);
			scanner= ToolFactory.createScanner(true, false, false, false);
			scanner.setSource(s.toCharArray());
			do {
				// nothing
			} while (scanner.getNextToken() != ITerminalSymbols.TokenNameEOF);
		} finally {
			JavaCore.setOptions(oldOptions);
		}
	}
}
