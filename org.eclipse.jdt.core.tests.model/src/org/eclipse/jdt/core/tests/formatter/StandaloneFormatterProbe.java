/*******************************************************************************
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 *******************************************************************************/
package org.eclipse.jdt.core.tests.formatter;

import java.util.HashMap;
import java.util.Map;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.ToolFactory;
import org.eclipse.jdt.core.dom.*;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.formatter.CodeFormatter;
import org.eclipse.jdt.core.formatter.DefaultCodeFormatterConstants;
import org.eclipse.jface.text.Document;
import org.eclipse.text.edits.MultiTextEdit;
import org.eclipse.text.edits.ReplaceEdit;
import org.eclipse.text.edits.TextEdit;

/** Entry point for the formatter test's isolated JVM. */
public class StandaloneFormatterProbe {
	public static void main(String[] args) throws Exception {
		requireAbsent("org.eclipse.core.resources.ResourcesPlugin");
		requireAbsent("org.eclipse.core.runtime.Platform");
		Map<String, String> options = new HashMap<>(DefaultCodeFormatterConstants.getEclipseDefaultSettings());
		options.put(DefaultCodeFormatterConstants.FORMATTER_STANDALONE, DefaultCodeFormatterConstants.TRUE);
		// A saved formatter selection must not trigger the extension registry.
		options.put(JavaCore.JAVA_FORMATTER, "org.eclipse.jdt.core.defaultJavaFormatter");
		options.put(JavaCore.COMPILER_SOURCE, JavaCore.VERSION_25);
		options.put(JavaCore.COMPILER_COMPLIANCE, JavaCore.VERSION_25);
		options.put(DefaultCodeFormatterConstants.FORMATTER_COMMENT_FORMAT_SOURCE, DefaultCodeFormatterConstants.TRUE);
		String source = "class A { int len(String text) { return text.length(); } }";
		ASTParser parser = ASTParser.newStandaloneParser(AST.getJLSLatest());
		parser.setSource(source.toCharArray());
		parser.setUnitName("A.java");
		parser.setEnvironment(null, null, null, true);
		parser.setResolveBindings(true);
		parser.setCompilerOptions(options);
		CompilationUnit unit = (CompilationUnit) parser.createAST(null);
		TypeDeclaration type = (TypeDeclaration) unit.types().get(0);
		IMethodBinding binding = type.getMethods()[0].resolveBinding();
		if (binding == null || !"java.lang.String".equals(binding.getParameterTypes()[0].getQualifiedName())) {
			throw new AssertionError("Missing String binding");
		}
		if (args.length == 0) {
			requireAbsent("org.osgi.framework.BundleActivator");
			format(options, CodeFormatter.K_COMPILATION_UNIT, "class A{int a;}", "class A {\n\tint a;\n}");
			format(options, CodeFormatter.K_MODULE_INFO, "module m{requires java.base;}", "module m {\n\trequires java.base;\n}");
			format(options, CodeFormatter.K_COMPILATION_UNIT | CodeFormatter.F_INCLUDE_COMMENTS,
					"/**\n * <pre>\n * int x=1;\n * </pre>\n */\nclass A {}",
					"/**\n * <pre>\n * int x = 1;\n * </pre>\n */\nclass A {\n}");
			format(options, CodeFormatter.K_COMPILATION_UNIT | CodeFormatter.F_INCLUDE_COMMENTS,
					"/**\n * {@snippet :\n * int y=2;\n * }\n */\nclass A {}",
					"/**\n * {@snippet :\n * int y = 2;\n * }\n */\nclass A {\n}");
			options.put(JavaCore.JAVA_FORMATTER, "unavailable.formatter");
			format(options, CodeFormatter.K_COMPILATION_UNIT, "class A{int a;}", "class A {\n\tint a;\n}");
		} else {
			// Until Eclipse Text can run without OSGi, its tracing activator
			// requires the OSGi API. No workspace or runtime bundle is present.
			ASTRewrite rewrite = ASTRewrite.create(unit.getAST());
			MethodDeclaration method = unit.getAST().newMethodDeclaration();
			method.setName(unit.getAST().newSimpleName("added"));
			method.setReturnType2(unit.getAST().newPrimitiveType(PrimitiveType.VOID));
			method.setBody(unit.getAST().newBlock());
			rewrite.getListRewrite(type, TypeDeclaration.BODY_DECLARATIONS_PROPERTY).insertLast(method, null);
			Document document = new Document(source);
			rewrite.rewriteAST(document, options).apply(document);
			if (!document.get().contains("void added()")) {
				throw new AssertionError(document.get());
			}
		}
	}

	private static void requireAbsent(String name) throws Exception {
		try {
			Class.forName(name, false, StandaloneFormatterProbe.class.getClassLoader());
			throw new AssertionError("Unexpected class on standalone classpath: " + name);
		} catch (ClassNotFoundException expected) {
			// Expected.
		}
	}

	private static void format(Map<String, String> options, int kind, String source, String expected) {
		TextEdit edit = ToolFactory.createCodeFormatter(options).format(kind, source, 0, source.length(), 0, "\n");
		if (edit == null) {
			throw new AssertionError("No formatting edits: " + source);
		}
		// Avoid Document: the currently published Eclipse Text activates OSGi when editing it.
		StringBuilder formatted = new StringBuilder(source);
		applyFormattingEdits(edit, formatted);
		if (!expected.contentEquals(formatted)) {
			throw new AssertionError("Expected:\n" + expected + "\nActual:\n" + formatted);
		}
	}

	private static void applyFormattingEdits(TextEdit edit, StringBuilder source) {
		if (edit instanceof MultiTextEdit) {
			TextEdit[] children = edit.getChildren();
			for (int i = children.length - 1; i >= 0; i--) {
				applyFormattingEdits(children[i], source);
			}
		} else if (edit instanceof ReplaceEdit replace) {
			source.replace(replace.getOffset(), replace.getExclusiveEnd(), replace.getText());
		} else {
			throw new AssertionError("Unexpected formatting edit: " + edit);
		}
	}
}
